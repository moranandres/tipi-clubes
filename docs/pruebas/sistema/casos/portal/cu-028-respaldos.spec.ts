import { caso, type Caso } from "../../apoyo/caso.ts";
import { correosDeAdministradores } from "../../apoyo/datos.ts";
import {
  asuntoDeFallo,
  ERROR_DE_PG_DUMP,
  generarRespaldo,
  PG_DUMP_QUE_NO_EXISTE,
  sinPruebasRecientes,
  sinTrabajoEnCurso,
  totalDeRespaldos,
  ultimoRespaldo,
} from "../../apoyo/respaldos.ts";
import type { Ventana } from "../../apoyo/portal/ventana.ts";

const RUTA = "/portal/respaldos";
const EN_CURSO = /^Hay un respaldo en curso desde el /;
const AVISO_DE_EN_CURSO = "Respaldo en curso. La página se actualizará sola hasta que termine.";
const HUELLA = /^[0-9a-f]{64}$/;
const PLAZO_DEL_RESPALDO = 90_000;

async function respaldarDesdeLaPagina(v: Ventana): Promise<void> {
  await v.pulsar(v.boton("Respaldar ahora"));
  await v.pulsar(v.boton("Sí, respaldar"));
}

async function numeroDelNuevo(e: Caso, anterior: number | undefined): Promise<number> {
  const nuevo = await ultimoRespaldo(e);
  if (nuevo?.id === undefined || nuevo.id === anterior) {
    throw new Error("El portal no inició un respaldo nuevo.");
  }
  return nuevo.id;
}

caso("CU-028-EE-1-PP-1", async (e) => {
  await sinTrabajoEnCurso(e);
  const anterior = (await ultimoRespaldo(e))?.id;

  await e.enPantalla(1, "marina", async (v) => {
    await v.abrirDelMenu("Respaldos");
    const enCurso = v.aparece(v.contenido.getByText(EN_CURSO).or(v.contenido.getByText(AVISO_DE_EN_CURSO, { exact: true })));
    await e.laApiResponde("POST", "/api/respaldos", () => respaldarDesdeLaPagina(v));
    e.igual("respaldo en curso visible en la página", await enCurso, true);
  });

  await e.enPantalla(2, "marina", async (v) => {
    const cargada = await v.pagina.evaluate(() => performance.timeOrigin);
    await v.contenido
      .getByRole("heading", { name: "Los respaldos están al día", exact: true })
      .waitFor({ timeout: PLAZO_DEL_RESPALDO })
      .catch(() => undefined);
    await v.contenido.getByText(EN_CURSO).waitFor({ state: "hidden", timeout: PLAZO_DEL_RESPALDO });
    await v.muestra("estado de los respaldos", v.contenido.getByRole("heading", { name: "Los respaldos están al día", exact: true }));
    e.igual("la página se actualizó sola", await v.pagina.evaluate(() => performance.timeOrigin), cargada);
  });

  const { datos } = await e.paso(3, "marina", "GET", "/api/respaldos", {});
  const primero = datos.contenido?.[0];
  e.comprobar("respaldo nuevo", primero?.id !== undefined && primero.id !== anterior, "distinto del anterior", primero?.id);
  e.igual("origen y solicitante", [primero?.origen, primero?.solicitadoPor], ["MANUAL", e.usuarioDe("marina")]);
  e.igual("estado y verificación", [primero?.estado, primero?.verificacion], ["COMPLETADO", "CORRECTA"]);
  e.comprobar("tamaño", (primero?.tamanoBytes ?? 0) > 0, "mayor que 0", primero?.tamanoBytes);
  e.comprobar("huella SHA-256", HUELLA.test(primero?.sha256 ?? ""), "64 dígitos hexadecimales", primero?.sha256);

  for (const accion of ["RESPALDO_SOLICITADO", "RESPALDO_COMPLETADO"]) {
    await e.variante(accion, async () => {
      const auditoria = await e.paso(4, "marina", "GET", "/api/auditoria", { consulta: { accion, entidadId: primero?.id ?? 0 } });
      e.igual(`registros ${accion}`, auditoria.datos.contenido?.map((registro) => registro.accion), [accion]);
    });
  }
});

caso(
  "CU-028-EE-1-PP-2",
  async (e) => {
    await sinTrabajoEnCurso(e);
    const anterior = (await ultimoRespaldo(e))?.id;
    const administradores = await correosDeAdministradores(e);
    e.alTerminar("Reiniciar el backend sin el archivo adicional", () => e.contenedores.restablecer());
    await e.contenedores.arrancarCon({ RESPALDO_PG_DUMP: PG_DUMP_QUE_NO_EXISTE });
    const desde = new Date();

    await e.enPantalla(1, "marina", async (v) => {
      await v.abrirDelMenu("Respaldos");
      await e.laApiResponde("POST", "/api/respaldos", () => respaldarDesdeLaPagina(v));
    });

    await sinTrabajoEnCurso(e);
    const { datos } = await e.paso(2, "marina", "GET", "/api/respaldos", {});
    const fallido = datos.contenido?.[0];
    e.comprobar("respaldo nuevo", fallido?.id !== undefined && fallido.id !== anterior, "distinto del anterior", fallido?.id);
    e.igual("estado y error", [fallido?.estado, fallido?.mensajeError], ["FALLIDO", ERROR_DE_PG_DUMP]);

    await e.pasoManual(3, async () => {
      for (const direccion of administradores) {
        await e.variante(direccion, async () => {
          const correos = await e.buzon.esperar(direccion, asuntoDeFallo(fallido ?? {}), desde);
          e.igual("correos", correos.length, 1);
          e.contiene("texto del correo", correos[0]?.texto, `N.º ${fallido?.id}`, ERROR_DE_PG_DUMP);
        });
      }
    });
  },
  12,
);

caso(
  "CU-028-EE-2-PP-1",
  async (e) => {
    await sinTrabajoEnCurso(e);
    const total = (await totalDeRespaldos(e)) ?? 0;
    const anterior = (await ultimoRespaldo(e))?.id;
    const primera = await e.ventana("marina");
    await primera.ir(RUTA);
    const segunda = await primera.nuevaPestana(RUTA);
    await primera.pagina.bringToFront();

    const bloqueo = await e.contenedores.bloquearTabla("competencias", 180);
    e.alTerminar("Soltar la tabla y esperar el respaldo", async () => {
      await bloqueo.soltar();
      await sinTrabajoEnCurso(e);
    });
    await respaldarDesdeLaPagina(primera);
    await primera.muestra("primer respaldo en curso", primera.contenido.getByText(EN_CURSO));
    const id = await numeroDelNuevo(e, anterior);

    await e.enPantalla(1, "marina", async () => {
      await segunda.pagina.bringToFront();
      await respaldarDesdeLaPagina(segunda);
      await segunda.aviso("Ya hay un respaldo o una verificación en curso. Espera a que termine.");
      await segunda.capturar("Segunda pestaña");
    });

    const otro = await e.paso(2, "marina", "POST", "/api/respaldos", {});
    e.mensaje(otro, "Ya hay un respaldo en curso; espere a que termine antes de solicitar otro.");

    await e.pasoManual(3, async () => {
      await bloqueo.soltar();
    });

    await sinTrabajoEnCurso(e);
    const { datos } = await e.paso(4, "marina", "GET", "/api/respaldos", {});
    e.igual("respaldos nuevos", (datos.totalElementos ?? 0) - total, 1);
    e.igual("número y estado", [datos.contenido?.[0]?.id, datos.contenido?.[0]?.estado], [id, "COMPLETADO"]);
  },
  5,
);

caso("CU-028-EE-4-PP-1", async (e) => {
  const respaldo = await generarRespaldo(e);
  const { id } = respaldo;
  const desde = new Date();

  await e.enPantalla(1, "marina", async (v) => {
    await v.abrirDelMenu("Respaldos");
    const fila = v.pagina.getByRole("row").filter({ has: v.pagina.locator(`a[href="${RUTA}/${id}"]`) });
    await v.pulsar(fila.getByRole("button", { name: /^Verificar el respaldo del / }));
    await e.laApiResponde("POST", `/api/respaldos/${id}/verificacion`, () => v.pulsar(v.boton("Sí, verificar", fila)));
  });

  await sinTrabajoEnCurso(e);
  const { datos } = await e.paso(2, "marina", "GET", "/api/respaldos/{id}", { ruta: { id } });
  e.igual("verificación", datos.verificacion, "CORRECTA");
  const hora = Date.parse(datos.verificadoEn ?? "");
  e.comprobar("hora de esta verificación", hora >= desde.getTime() && hora <= Date.now(), `desde ${desde.toISOString()}`, datos.verificadoEn);
  e.igual("la copia no cambia", [datos.estado, datos.sha256, datos.tamanoBytes], [respaldo.estado, respaldo.sha256, respaldo.tamanoBytes]);

  for (const accion of ["RESPALDO_VERIFICACION_SOLICITADA", "RESPALDO_VERIFICADO"]) {
    await e.variante(accion, async () => {
      const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", { consulta: { accion, entidadId: id } });
      e.igual(`registros ${accion}`, auditoria.datos.contenido?.map((registro) => registro.accion), [accion]);
    });
  }
});

caso(
  "CU-028-EE-6-PP-1",
  async (e) => {
    await sinPruebasRecientes(e, "marina");
    const email = `${e.usuarioDe("marina")}@practica.tipi.test`;
    e.exigir((await correosDeAdministradores(e)).includes(email), `la dirección de Marina es ${email}`);
    const desde = new Date();

    await e.enPantalla(1, "marina", async (v) => {
      await v.abrirDelMenu("Respaldos");
      await e.laApiResponde("POST", "/api/correo/prueba", () => v.pulsar(v.boton("Enviar correo de prueba")));
      await v.aviso(`Correo de prueba enviado a ${email}. Si no aparece en unos minutos, revisa la carpeta de correo no deseado.`);
    });

    await e.pasoManual(2, async () => {
      const correos = await e.buzon.esperar(email, "TIPI 3.0: correo de prueba", desde);
      e.igual("correos", correos.length, 1);
      e.contiene("texto del correo", correos[0]?.texto, e.usuarioDe("marina"));
    });

    const { datos } = await e.paso(3, "marina", "GET", "/api/correo/avisos", {});
    const primero = datos.contenido?.[0];
    e.igual("tipo y estado del primero", [primero?.tipo, primero?.estado], ["PRUEBA", "ENVIADO"]);
    e.igual("persona que lo pidió", primero?.solicitadoPor, e.usuarioDe("marina"));
  },
  15,
);
