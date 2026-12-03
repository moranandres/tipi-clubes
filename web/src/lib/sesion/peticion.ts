import "server-only";
import { isIP } from "node:net";
import { headers } from "next/headers";
import type { NextRequest } from "next/server";

const PREFIJO_IPV4_EN_IPV6 = "::ffff:";

export function esMismoOrigen(request: NextRequest): boolean {
  const origen = request.headers.get("origin");
  if (!origen) {
    return true;
  }
  const anfitrion = request.headers.get("x-forwarded-host") ?? request.headers.get("host");
  try {
    return new URL(origen).host === anfitrion;
  } catch {
    return false;
  }
}

export function ipDelCliente(cabeceras: Headers): string | null {
  const cadena = cabeceras.get("x-forwarded-for");
  if (!cadena) {
    return null;
  }
  const ultima = cadena.split(",").at(-1)?.trim() ?? "";
  const minusculas = ultima.toLowerCase();
  const ip =
    minusculas.startsWith(PREFIJO_IPV4_EN_IPV6) && isIP(ultima.slice(PREFIJO_IPV4_EN_IPV6.length)) === 4
      ? ultima.slice(PREFIJO_IPV4_EN_IPV6.length)
      : ultima;
  return isIP(ip) === 0 ? null : ip;
}

export async function ipDeLaPeticionEnCurso(): Promise<string | null> {
  return ipDelCliente(await headers());
}
