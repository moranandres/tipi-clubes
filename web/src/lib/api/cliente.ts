import createClient from "openapi-fetch";
import { ipDeLaPeticionEnCurso } from "@/lib/sesion/peticion";
import type { components, paths } from "./tipos-api";

export type Esquemas = components["schemas"];

export const URL_API =
  process.env.API_URL ?? process.env.NEXT_PUBLIC_API_URL ?? "http://localhost:8080";

const CABECERA_IP = "X-Forwarded-For";
const METODOS_DE_LECTURA = new Set(["GET", "HEAD"]);

async function conIpDelCliente(peticion: Request, opciones?: RequestInit): Promise<Response> {
  peticion.headers.delete(CABECERA_IP);
  const ip = await ipDeLaPeticionEnCurso();
  if (ip) {
    peticion.headers.set(CABECERA_IP, ip);
  }
  if (!METODOS_DE_LECTURA.has(peticion.method)) {
    return globalThis.fetch(peticion, opciones);
  }
  return globalThis.fetch(peticion.url, {
    ...opciones,
    method: peticion.method,
    headers: peticion.headers,
    cache: peticion.cache,
    redirect: peticion.redirect,
    signal: peticion.signal,
  });
}

export const api = createClient<paths>({ baseUrl: URL_API, fetch: conIpDelCliente });

export const apiPublica = createClient<paths>({ baseUrl: URL_API });
