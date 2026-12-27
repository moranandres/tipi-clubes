import { caso, type Caso } from "../../apoyo/caso.ts";
import { correosDeAdministradores, crearCuenta, solo } from "../../apoyo/datos.ts";
import {
  asuntoDeVerificacion,
  generarRespaldo,
  rutaDelRespaldo,
  sinPruebasRecientes,
  sinTrabajoEnCurso,
  totalDeRespaldos,
} from "../../apoyo/respaldos.ts";

const ASUNTO_DE_PRUEBA = "TIPI 3.0: correo de prueba";

caso("CU-028-EE-4-PP-2", async (e) => {
  const respaldo = await generarRespaldo(e);
  const { id } = respaldo;
  e.alTerminar("Generar otra copia, para que la última sea correcta", async () => {
    await generarRespaldo(e);
  });
  const administradores = await correosDeAdministradores(e);
  await e.contenedores.dentroDe("backend", `printf x >> ${rutaDelRespaldo(respaldo)}`);
  e.anotarHecho(`Se agregó un byte al archivo ${respaldo.nombreArchivo} dentro del ensayo.`);
  const desde = new Date();

  await e.paso(1, "marina", "POST", "/api/respaldos/{id}/verificacion", { ruta: { id } });
  await sinTrabajoEnCurso(e);

  const { datos } = await e.paso(2, "marina", "GET", "/api/respaldos/{id}", { ruta: { id } });
  e.igual("estado y verificación", [datos.estado, datos.verificacion], ["COMPLETADO", "FALLIDA"]);
  e.comprobar("motivo en verificacionMensaje", Boolean(datos.verificacionMensaje), "presente", datos.verificacionMensaje);

  await e.pasoManual(3, async () => {
    for (const direccion of administradores) {
      await e.variante(direccion, async () => {
        const correos = await e.buzon.esperar(direccion, asuntoDeVerificacion(respaldo), desde);
        e.igual("correos", correos.length, 1);
        e.contiene("texto del correo", correos[0]?.texto, `N.º ${id}`, "no use esa copia para restaurar");
      });
    }
  });
});

caso("CU-028-EE-4-PP-3", async (e) => {
  const sinArchivo = await generarRespaldo(e);
  e.alTerminar("Generar otra copia", async () => {
    await generarRespaldo(e);
  });
  await e.contenedores.dentroDe("backend", `rm ${rutaDelRespaldo(sinArchivo)}`);
  e.anotarHecho(`Se borró el archivo ${sinArchivo.nombreArchivo} dentro del ensayo.`);
  const nombre = `tipi-respaldo-20260102-${e.corrida.padStart(6, "0")}.tipibak`;
  const fallido = Number(
    solo(
      await e.sql(
        `INSERT INTO respaldos (nombre_archivo, origen, estado, fin, huella_clave, mensaje_error) VALUES ('${nombre}', 'PROGRAMADO', 'FALLIDO', now(), repeat('0', 16), 'Registro de ensayo') RETURNING id`,
      ),
      "un respaldo Fallido",
    ),
  );

  const delFallido = await e.paso(1, "marina", "POST", "/api/respaldos/{id}/verificacion", { ruta: { id: fallido } });
  e.mensaje(delFallido, `Solo se verifican respaldos COMPLETADO; el respaldo ${fallido} está FALLIDO.`);

  const delBorrado = await e.paso(2, "marina", "POST", "/api/respaldos/{id}/verificacion", { ruta: { id: sinArchivo.id } });
  e.mensaje(delBorrado, `El archivo ${sinArchivo.nombreArchivo} no está en el directorio de respaldos de este servidor.`);

  for (const { valor, entidadId } of [
    { valor: "Fallido", entidadId: fallido },
    { valor: "Sin archivo", entidadId: sinArchivo.id },
  ]) {
    await e.variante(valor, async () => {
      const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
        consulta: { accion: "RESPALDO_VERIFICACION_SOLICITADA", entidadId },
      });
      e.igual("registros RESPALDO_VERIFICACION_SOLICITADA", auditoria.datos.totalElementos, 0);
    });
  }
});

async function respaldoRechazado(e: Caso, variables: Record<string, string>, mensaje: string): Promise<void> {
  await sinTrabajoEnCurso(e);
  const total = await totalDeRespaldos(e);
  e.alTerminar("Reiniciar el backend sin el archivo adicional", () => e.contenedores.restablecer());
  await e.contenedores.arrancarCon(variables);

  const rechazado = await e.paso(1, "marina", "POST", "/api/respaldos", {});
  e.mensaje(rechazado, mensaje);

  const { datos } = await e.paso(2, "marina", "GET", "/api/respaldos", {});
  e.igual("total de respaldos", datos.totalElementos, total);
}

caso(
  "CU-028-EE-5-PP-1",
  (e) =>
    respaldoRechazado(
      e,
      { RESPALDO_HABILITADO: "false" },
      "Los respaldos están deshabilitados en este servidor (RESPALDO_HABILITADO=false).",
    ),
  12,
);

caso(
  "CU-028-EE-5-PP-2",
  (e) =>
    respaldoRechazado(
      e,
      { RESPALDO_CLAVE: "", SPRING_PROFILES_ACTIVE: "ensayo" },
      "No se puede generar el respaldo: RESPALDO_CLAVE no está definida.",
    ),
  12,
);

caso("CU-028-EE-6-PP-2", async (e) => {
  const cuenta = { ...(await crearCuenta(e, "marina", e.usuario("mferrer.cp028-6-2"))), papel: "otra" as const };
  e.alTerminar("Desactivar la cuenta propia", async () => {
    await e.previo("marina", "PATCH", "/api/usuarios/{id}/estado", { ruta: { id: cuenta.id }, cuerpo: { activo: false } });
  });
  const desde = new Date();

  for (const paso of [1, 2, 3]) {
    const { datos } = await e.paso(paso, cuenta, "POST", "/api/correo/prueba", {});
    e.igual("estado", datos.estado, "ENVIADO");
  }
  const cuarto = await e.paso(4, cuenta, "POST", "/api/correo/prueba", {});
  e.mensaje(cuarto, "Ya envió 3 correos de prueba en los últimos 10 minutos; espere unos minutos antes de enviar otro.");

  await e.pasoManual(5, async () => {
    const correos = await e.buzon.esperar(cuenta.email, ASUNTO_DE_PRUEBA, desde, 3);
    e.igual("correos en el buzón de pruebas", correos.length, 3);
  });
});

caso(
  "CU-028-EE-6-PP-3",
  async (e) => {
    await sinPruebasRecientes(e, "marina");
    e.alTerminar("Iniciar otra vez el servidor del buzón de pruebas", () => e.contenedores.restablecer());
    await e.contenedores.detener("correo");
    const desde = new Date();

    const prueba = await e.paso(1, "marina", "POST", "/api/correo/prueba", {});
    const inicio = "No se pudo enviar el correo de prueba.";
    e.empieza("mensaje", prueba.problema.detail, inicio);
    const error = (prueba.problema.detail ?? "").slice(inicio.length).trim();
    e.comprobar("error de conexión en el mensaje", error !== "", "presente", prueba.problema.detail);

    const { datos } = await e.paso(2, "marina", "GET", "/api/correo/avisos", { consulta: { pagina: 0, tamano: 20 } });
    const primero = datos.contenido?.[0];
    e.igual("tipo y estado del primero", [primero?.tipo, primero?.estado], ["PRUEBA", "FALLIDO"]);
    e.igual("persona que lo pidió", primero?.solicitadoPor, e.usuarioDe("marina"));
    e.igual("error del aviso", primero?.mensajeError, error);
    e.comprobar("fecha del aviso", Date.parse(primero?.fecha ?? "") >= desde.getTime() - 2_000, `desde ${desde.toISOString()}`, primero?.fecha);
  },
  25,
);
