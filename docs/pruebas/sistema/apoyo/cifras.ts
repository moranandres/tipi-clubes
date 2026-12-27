import type { Caso } from "./caso.ts";
import { esperarHasta } from "./contenedores.ts";

export const RUTA_DE_LAS_CIFRAS = "/api/publico/estadisticas";

export const TOTALES_PUBLICOS = [
  "certificadosEmitidos",
  "clubes",
  "clubesActivos",
  "docentesActivos",
  "estudiantesParticipantes",
  "evidenciasRegistradas",
  "horasEjecutadas",
  "instituciones",
  "institucionesConClubes",
  "proyectos",
  "sesionesEjecutadas",
] as const;

const VIGENCIA_DE_LAS_CIFRAS = 300_000;
const MARGEN = 5_000;

export async function esperarCifrasVencidas(e: Caso): Promise<void> {
  const ultima = await e.accesos.ultimo("GET", RUTA_DE_LAS_CIFRAS);
  if (ultima) {
    e.anotarHecho(`La última consulta de las cifras fue a las ${ultima.hora}. Se esperan más de cinco minutos desde entonces.`);
    await esperarHasta(Date.parse(`${ultima.hora.replace(" ", "T")}-05:00`) + VIGENCIA_DE_LAS_CIFRAS + MARGEN);
  }
}
