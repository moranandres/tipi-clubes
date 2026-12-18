import { io } from "next/cache";
import createClient from "openapi-fetch";
import { ipDeLaPeticionEnCurso } from "@/lib/sesion/peticion";
import type { components, paths } from "./tipos-api";

export type Esquemas = components["schemas"];

export const URL_API =
  process.env.API_URL ?? process.env.NEXT_PUBLIC_API_URL ?? "http://localhost:8080";

const CABECERA_IP = "X-Forwarded-For";
const METODOS_DE_LECTURA = new Set(["GET", "HEAD"]);
const ESPERA_POR_DEFECTO_MS = 15000;

class PeticionAlBackend extends Request {
  readonly conEsperaPropia: boolean;

  constructor(entrada: RequestInfo | URL, opciones?: RequestInit) {
    super(entrada, opciones);
    this.conEsperaPropia = Boolean(opciones?.signal);
  }
}

async function senalDe(peticion: Request): Promise<AbortSignal> {
  if (peticion instanceof PeticionAlBackend && peticion.conEsperaPropia) {
    return peticion.signal;
  }
  await io();
  return AbortSignal.any([peticion.signal, AbortSignal.timeout(ESPERA_POR_DEFECTO_MS)]);
}

async function conIpDelCliente(peticion: Request, opciones?: RequestInit): Promise<Response> {
  peticion.headers.delete(CABECERA_IP);
  const ip = await ipDeLaPeticionEnCurso();
  if (ip) {
    peticion.headers.set(CABECERA_IP, ip);
  }
  const senal = await senalDe(peticion);
  if (!METODOS_DE_LECTURA.has(peticion.method)) {
    return senal === peticion.signal
      ? globalThis.fetch(peticion, opciones)
      : globalThis.fetch(peticion, { ...opciones, signal: senal });
  }
  return globalThis.fetch(peticion.url, {
    ...opciones,
    method: peticion.method,
    headers: peticion.headers,
    cache: peticion.cache,
    redirect: peticion.redirect,
    signal: senal,
  });
}

export const api = createClient<paths>({ baseUrl: URL_API, fetch: conIpDelCliente, Request: PeticionAlBackend });

export const apiPublica = createClient<paths>({ baseUrl: URL_API });
