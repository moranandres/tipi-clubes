import { caso, type Caso } from "../../apoyo/caso.ts";
import { esperarHasta } from "../../apoyo/contenedores.ts";
import { crearCursoTerminado, emitirCertificadoDeCurso } from "../../apoyo/datos.ts";

const CODIGO_INEXISTENTE = "TIPI-5A1C-8E0G-7JZS";
const FORMATO_INVALIDO = "El código de verificación debe tener el formato TIPI-XXXX-XXXX-XXXX.";
const CONSULTAS_POR_MINUTO = 30;
const PLAZO_DE_LAS_CONSULTAS = 30_000;
const VENTANA_DEL_LIMITE = 60;

function verificar(e: Caso, paso: number, codigo: string) {
  return e.paso(paso, "nadia", "GET", "/api/publico/certificados/{codigo}", { ruta: { codigo } });
}

function comprobarEspera(e: Caso, cabecera: string | undefined): number {
  const segundos = Number(cabecera);
  e.comprobar(
    "encabezado Retry-After",
    Number.isInteger(segundos) && segundos >= 1 && segundos <= VENTANA_DEL_LIMITE,
    "un número de segundos de 1 a 60",
    cabecera,
  );
  return segundos;
}

caso("CU-026-EE-4-PP-2", async (e) => {
  const codigos: [valor: string, codigo: string][] = [
    ["15 caracteres", "TIPI-5A1C-8E0G-7JZ"],
    ["17 caracteres", "TIPI-5A1C-8E0G-7JZSX"],
    ["Otro comienzo", "CERT-5A1C-8E0G-7JZS"],
    ["Letra no admitida", "TIPI-5A1C-8E0G-7JZU"],
  ];
  for (const [indice, [valor, codigo]] of codigos.entries()) {
    await e.variante(valor, async () => {
      e.mensaje(await verificar(e, indice + 1, codigo), FORMATO_INVALIDO);
    });
  }
});

caso("CU-026-EE-4-PP-3", async (e) => {
  const { integrante, curso, inscripcionCursoId } = await crearCursoTerminado(e, "026-4-3", "Nahuel", "Zurita Bermeo");
  const { codigoVerificacion } = await emitirCertificadoDeCurso(e, "PARTICIPACION_CURSO", inscripcionCursoId);
  const reservados = [codigoVerificacion, curso.nombre, integrante.nombres, integrante.apellidos, "SELECT", "SQL"];
  const textos: [valor: string, codigo: string][] = [
    ["Condición", "' OR '1'='1"],
    ["Comentario", `${CODIGO_INEXISTENTE}' --`],
    ["Unión", "' UNION SELECT nombres FROM estudiantes --"],
  ];
  for (const [indice, [valor, codigo]] of textos.entries()) {
    await e.variante(valor, async () => {
      const respuesta = await verificar(e, indice + 1, codigo);
      e.mensaje(respuesta, FORMATO_INVALIDO);
      const { instance: _, ...contenido } = JSON.parse(respuesta.bytes.toString("utf8")) as Record<string, unknown>;
      const texto = JSON.stringify(contenido);
      e.igual("datos de certificados o de estudiantes en la respuesta", reservados.filter((dato) => texto.includes(dato)), []);
    });
  }
});

caso("CU-026-EE-5-PP-1", async (e) => {
  const inicio = Date.now();
  for (let consulta = 1; consulta <= CONSULTAS_POR_MINUTO; consulta += 1) {
    await verificar(e, 1, CODIGO_INEXISTENTE);
  }
  const duracion = Date.now() - inicio;
  e.comprobar("duración de las 30 consultas", duracion < PLAZO_DE_LAS_CONSULTAS, "menos de 30 segundos", `${duracion} ms`);

  const siguiente = await verificar(e, 2, CODIGO_INEXISTENTE);
  e.mensaje(siguiente, "Demasiadas consultas de certificados desde esta conexión. Espera 1 minuto.");
  comprobarEspera(e, siguiente.cabeceras["retry-after"]);
});

caso("CU-026-EE-5-PP-2", async (e) => {
  const { inscripcionCursoId } = await crearCursoTerminado(e, "026-5-2", "Damián", "Rendón Burneo");
  const { codigoVerificacion } = await emitirCertificadoDeCurso(e, "PARTICIPACION_CURSO", inscripcionCursoId);
  for (let consulta = 1; consulta <= CONSULTAS_POR_MINUTO; consulta += 1) {
    await e.previo("nadia", "GET", "/api/publico/certificados/{codigo}", { ruta: { codigo: codigoVerificacion } });
  }

  const rechazada = await verificar(e, 1, codigoVerificacion);
  const segundos = comprobarEspera(e, rechazada.cabeceras["retry-after"]);

  await esperarHasta(Date.now() + segundos * 1_000);
  const aceptada = await verificar(e, 2, codigoVerificacion);
  e.igual("valido", aceptada.datos.valido, true);
}, 4);
