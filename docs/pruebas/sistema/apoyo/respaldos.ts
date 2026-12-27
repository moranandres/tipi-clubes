import type { Esquemas, Leido } from "./api.ts";
import type { Caso, CuentaPropia } from "./caso.ts";
import { esperarHasta } from "./contenedores.ts";
import type { Persona } from "./ensayo.ts";

export type Respaldo = Leido<Esquemas["RespaldoResponse"]>;

export const PG_DUMP_QUE_NO_EXISTE = "/no/existe";
export const ERROR_DE_PG_DUMP =
  "No se pudo ejecutar pg_dump («existe»); configure RESPALDO_PG_DUMP con la ruta del ejecutable.";

const CARPETA_DE_RESPALDOS = "/var/lib/tipi/respaldos";
const NOMBRE_DE_RESPALDO = /^tipi-respaldo-\d{8}-\d{6}\.tipibak$/;
const PLAZO_DEL_TRABAJO = 120_000;
const VENTANA_DE_PRUEBAS = 10 * 60_000;
const MARGEN = 2_000;
const FORMATO_DEL_DIA = new Intl.DateTimeFormat("es-EC", { day: "numeric", month: "short", timeZone: "America/Guayaquil" });

export function diaDelAsunto(instante: Date): string {
  const partes = new Map(FORMATO_DEL_DIA.formatToParts(instante).map(({ type, value }) => [type, value]));
  return `${partes.get("day")} ${partes.get("month")?.replace(".", "")}`;
}

export function asuntoDeFallo(respaldo: Respaldo): string {
  return `TIPI 3.0: el respaldo del ${diaDelAsunto(new Date(respaldo.fin ?? ""))} falló`;
}

export function asuntoDeVerificacion(respaldo: Respaldo): string {
  return `TIPI 3.0: la verificación del respaldo del ${diaDelAsunto(new Date(respaldo.inicio ?? ""))} falló`;
}

export function rutaDelRespaldo(respaldo: Respaldo): string {
  if (!respaldo.nombreArchivo || !NOMBRE_DE_RESPALDO.test(respaldo.nombreArchivo)) {
    throw new Error("El nombre del archivo del respaldo no tiene la forma esperada.");
  }
  return `${CARPETA_DE_RESPALDOS}/${respaldo.nombreArchivo}`;
}

export async function sinTrabajoEnCurso(e: Caso): Promise<void> {
  await e.contenedores.hasta("que termine el trabajo de respaldos", PLAZO_DEL_TRABAJO, async () => {
    const { datos } = await e.consultar("marina", "GET", "/api/respaldos/estado", {});
    return datos.hayEnCurso === false && datos.hayVerificacionEnCurso === false;
  });
}

export async function ultimoRespaldo(e: Caso): Promise<Respaldo | undefined> {
  const { contenido } = await e.previo("marina", "GET", "/api/respaldos", { consulta: { pagina: 0, tamano: 1 } });
  return contenido?.[0];
}

export async function totalDeRespaldos(e: Caso): Promise<number | undefined> {
  return (await e.previo("marina", "GET", "/api/respaldos", {})).totalElementos;
}

export async function generarRespaldo(e: Caso): Promise<Respaldo & { id: number }> {
  await sinTrabajoEnCurso(e);
  const { id } = await e.previo("marina", "POST", "/api/respaldos", {});
  if (id === undefined) {
    throw new Error("El respaldo solicitado no trae su número.");
  }
  await sinTrabajoEnCurso(e);
  const respaldo = await e.previo("marina", "GET", "/api/respaldos/{id}", { ruta: { id } });
  e.exigir(respaldo.estado === "COMPLETADO" && respaldo.verificacion === "CORRECTA", "hay un respaldo Completado y verificado");
  return { ...respaldo, id };
}

export async function sinPruebasRecientes(e: Caso, quien: Persona | CuentaPropia): Promise<void> {
  const usuario = e.usuarioDe(quien);
  const { contenido = [] } = await e.previo("marina", "GET", "/api/correo/avisos", { consulta: { pagina: 0, tamano: 100 } });
  const ultima = contenido.find(({ tipo, solicitadoPor }) => tipo === "PRUEBA" && solicitadoPor === usuario);
  if (ultima?.fecha) {
    await esperarHasta(Date.parse(ultima.fecha) + VENTANA_DE_PRUEBAS + MARGEN);
  }
}
