import type { Esquemas } from "../../apoyo/api.ts";
import { caso, type Caso } from "../../apoyo/caso.ts";
import { institucionDe, periodoVigente } from "../../apoyo/datos.ts";
import { ayer, enTexto, hoy, sumarDias } from "../../apoyo/fechas.ts";

const PRACTICA_01 = "Unidad Educativa Fiscal de Práctica 01";

type Parametros = Esquemas["ParametrosSeguimientoRequest"];

async function parametrosVigentes(e: Caso): Promise<Parametros> {
  const { diasGraciaRegistro = 0, umbralAdecuado = 0, umbralMinimo = 0 } = await e.previo("marina", "GET", "/api/seguimiento/parametros", {});
  return { diasGraciaRegistro, umbralAdecuado, umbralMinimo };
}

async function anotarParametros(e: Caso): Promise<void> {
  const vigentes = await parametrosVigentes(e);
  e.alTerminar("Restaurar los parámetros del seguimiento", async () => {
    await e.previo("marina", "PUT", "/api/seguimiento/parametros", { cuerpo: vigentes });
    e.igual("parámetros del seguimiento", await parametrosVigentes(e), vigentes);
  });
}

caso("CU-023-EE-1-PP-2", async (e) => {
  const periodoId = (await periodoVigente(e)).id;
  const institucionId = await institucionDe(e);

  const { datos: resumen } = await e.paso(1, "elena", "GET", "/api/seguimiento/resumen", { consulta: { periodoId } });
  const clubes = resumen.clubes ?? [];
  e.comprobar("clubes del resumen", clubes.length >= 2, "2 o más", clubes.length);
  e.igual("instituciones de los clubes", [...new Set(clubes.map((club) => `${club.institucionId} ${club.institucionNombre}`))], [
    `${institucionId} ${PRACTICA_01}`,
  ]);
  e.igual("lista instituciones", resumen.instituciones?.map((institucion) => institucion.institucionId), [institucionId]);

  const propios = new Set<number | undefined>();
  let paginas = 1;
  for (let pagina = 0; pagina < paginas; pagina += 1) {
    const { datos } = await e.paso(2, "elena", "GET", "/api/clubes", { consulta: { periodoId, institucionId, pagina, tamano: 100 } });
    paginas = datos.totalPaginas ?? 0;
    for (const { id } of datos.contenido ?? []) {
      propios.add(id);
    }
  }
  e.igual(
    "clubes del resumen que no están en la lista",
    clubes.filter(({ clubId }) => !propios.has(clubId)).map(({ clubNombre }) => clubNombre),
    [],
  );
});

caso("CU-023-EE-3-PP-1", async (e) => {
  const { id: periodoId, fechaInicio = "", fechaFin = "" } = await periodoVigente(e, "tomas");

  await e.variante("Un día antes", async () => {
    const fuera = await e.paso(1, "tomas", "GET", "/api/seguimiento/resumen", {
      consulta: { periodoId, desde: sumarDias(fechaInicio, -1), hasta: hoy() },
    });
    e.mensaje(
      fuera,
      `El rango debe estar dentro del período académico «Período de práctica SUS» (${enTexto(fechaInicio)} a ${enTexto(fechaFin)}).`,
    );
  });

  await e.variante("Primer día", async () => {
    const { datos } = await e.paso(2, "tomas", "GET", "/api/seguimiento/resumen", {
      consulta: { periodoId, desde: fechaInicio, hasta: hoy() },
    });
    e.igual("rango", [datos.desde, datos.hasta], [fechaInicio, hoy()]);
    e.comprobar("indicadores del rango", typeof datos.totales?.planificadas === "number", "con un valor", datos.totales);
  });
});

caso("CU-023-EE-3-PP-2", async (e) => {
  const { id: periodoId } = await periodoVigente(e, "tomas");

  const { problema, datos, ...respuesta } = await e.paso(1, "tomas", "GET", "/api/seguimiento/resumen", {
    consulta: { periodoId, desde: hoy(), hasta: ayer() },
  });
  e.mensaje({ ...respuesta, problema, datos }, "La fecha «hasta» no puede ser anterior a «desde».");
  e.igual("indicadores", datos.totales ?? null, null);
});

caso("CU-023-EE-5-PP-2", async (e) => {
  await anotarParametros(e);
  const mensaje = "El umbral mínimo debe ser menor que el umbral adecuado.";
  const intentos = [
    { paso: 1, valor: "Mínimo menor", umbralMinimo: 79.9, rechazado: false },
    { paso: 2, valor: "Mínimo igual", umbralMinimo: 80, rechazado: true },
    { paso: 3, valor: "Mínimo mayor", umbralMinimo: 80.1, rechazado: true },
  ];
  for (const { paso, valor, umbralMinimo, rechazado } of intentos) {
    await e.variante(valor, async () => {
      const cambio = await e.paso(paso, "marina", "PUT", "/api/seguimiento/parametros", {
        cuerpo: { diasGraciaRegistro: 2, umbralAdecuado: 80, umbralMinimo },
      });
      if (rechazado) {
        e.mensaje(cambio, mensaje);
      } else {
        e.igual("umbralMinimo", cambio.datos.umbralMinimo, umbralMinimo);
      }
    });
  }

  const { datos } = await e.paso(4, "marina", "GET", "/api/seguimiento/parametros", {});
  e.igual("umbralMinimo", datos.umbralMinimo, 79.9);
});

caso("CU-023-EE-5-PP-3", async (e) => {
  await anotarParametros(e);
  const gracia = "Los días de gracia van de 0 a 15";
  const intentos = [
    { paso: 1, valor: "Gracia -1", dias: -1, adecuado: 80, campo: "diasGraciaRegistro", mensaje: gracia },
    { paso: 2, valor: "Gracia 0", dias: 0, adecuado: 80, campo: null, mensaje: "" },
    { paso: 3, valor: "Gracia 15", dias: 15, adecuado: 80, campo: null, mensaje: "" },
    { paso: 4, valor: "Gracia 16", dias: 16, adecuado: 80, campo: "diasGraciaRegistro", mensaje: gracia },
    { paso: 5, valor: "Umbral 100", dias: 2, adecuado: 100, campo: null, mensaje: "" },
    { paso: 6, valor: "Umbral 100,1", dias: 2, adecuado: 100.1, campo: "umbralAdecuado", mensaje: "El umbral no puede superar 100" },
  ];
  for (const { paso, valor, dias, adecuado, campo, mensaje } of intentos) {
    await e.variante(valor, async () => {
      const cambio = await e.paso(paso, "marina", "PUT", "/api/seguimiento/parametros", {
        cuerpo: { diasGraciaRegistro: dias, umbralAdecuado: adecuado, umbralMinimo: 60 },
      });
      if (campo) {
        e.campoInvalido(cambio, campo, mensaje);
      } else {
        const { diasGraciaRegistro, umbralAdecuado, umbralMinimo } = cambio.datos;
        e.igual("valores guardados", [diasGraciaRegistro, umbralAdecuado, umbralMinimo], [dias, adecuado, 60]);
      }
    });
  }

  const { datos } = await e.paso(7, "marina", "GET", "/api/seguimiento/parametros", {});
  e.igual("días de gracia y umbral adecuado", [datos.diasGraciaRegistro, datos.umbralAdecuado], [2, 100]);
});
