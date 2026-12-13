import { NextResponse, type NextRequest } from "next/server";
import { COOKIE_SESION, RUTA_SESION_EXPIRADA } from "./cookie";

export type OpcionesDeDescarga = {
  headers: Record<string, string>;
  parseAs: "stream";
  cache: "no-store";
  signal: AbortSignal;
};

type Reenvio = {
  rutaDeVuelta: string;
  pedir: (opciones: OpcionesDeDescarga) => Promise<{ response: Response }>;
  rutaSegunEstado?: (estado: number) => string;
};

const ESPERA_MAXIMA_MS = 20000;
const NO_AUTENTICADO = 401;
const PARAMETRO_DE_DESCARGA = "descargar";
const TIPO_GENERICO = "application/octet-stream";
const DISPOSICION_ADJUNTA = /^\s*attachment/i;
const REDIRECCION_TEMPORAL = 307;

export const SIN_RESPUESTA = 0;

export function redirigir(ruta: string): NextResponse {
  return new NextResponse(null, { status: REDIRECCION_TEMPORAL, headers: { Location: ruta } });
}

function disposicionDe(original: string | null, descargar: boolean): string {
  const base = original ?? "attachment";
  return descargar ? base : base.replace(DISPOSICION_ADJUNTA, "inline");
}

async function descartarCuerpo(respuesta: Response): Promise<void> {
  await respuesta.body?.cancel().catch(() => undefined);
}

function vueltaSegunEstado({ rutaDeVuelta, rutaSegunEstado }: Reenvio, estado: number): NextResponse {
  return redirigir(rutaSegunEstado ? rutaSegunEstado(estado) : rutaDeVuelta);
}

export async function reenviarArchivo(request: NextRequest, reenvio: Reenvio): Promise<NextResponse> {
  const token = request.cookies.get(COOKIE_SESION)?.value;
  if (!token) {
    return redirigir(RUTA_SESION_EXPIRADA);
  }

  let respuesta: Response;
  try {
    const { response } = await reenvio.pedir({
      headers: { Authorization: `Bearer ${token}` },
      parseAs: "stream",
      cache: "no-store",
      signal: AbortSignal.timeout(ESPERA_MAXIMA_MS),
    });
    respuesta = response;
  } catch {
    return vueltaSegunEstado(reenvio, SIN_RESPUESTA);
  }

  if (respuesta.status === NO_AUTENTICADO) {
    await descartarCuerpo(respuesta);
    return redirigir(RUTA_SESION_EXPIRADA);
  }
  if (!respuesta.ok || !respuesta.body) {
    await descartarCuerpo(respuesta);
    return vueltaSegunEstado(reenvio, respuesta.status);
  }

  const descargar = request.nextUrl.searchParams.has(PARAMETRO_DE_DESCARGA);
  const cabeceras = new Headers({
    "Content-Type": respuesta.headers.get("content-type") ?? TIPO_GENERICO,
    "Content-Disposition": disposicionDe(respuesta.headers.get("content-disposition"), descargar),
    "Cache-Control": "private, no-store",
    "X-Content-Type-Options": "nosniff",
  });
  const longitud = respuesta.headers.get("content-length");
  if (longitud) {
    cabeceras.set("Content-Length", longitud);
  }

  return new NextResponse(respuesta.body, { status: 200, headers: cabeceras });
}
