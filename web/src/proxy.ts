import { NextResponse, type NextRequest } from "next/server";
import { RUTA_REPORTES } from "@/lib/portal/filtros-reportes";
import { COOKIE_SESION, RUTA_CAMBIO_DE_CLAVE, RUTA_LOGIN, RUTA_PORTAL, RUTA_SESION_EXPIRADA } from "@/lib/sesion/cookie";

const DESCARGA_DE_REPORTE = /^\/portal\/reportes\/[^/]+\/descarga$/;

export function proxy(request: NextRequest) {
  const { pathname, search, searchParams } = request.nextUrl;
  const haySesion = request.cookies.has(COOKIE_SESION);

  if (pathname === RUTA_LOGIN) {
    if (haySesion && searchParams.get("sesion") !== "expirada") {
      return NextResponse.redirect(new URL(RUTA_PORTAL, request.url));
    }
    return NextResponse.next();
  }

  if (haySesion) {
    return NextResponse.next();
  }

  if (DESCARGA_DE_REPORTE.test(pathname)) {
    const expirada = new URL(RUTA_SESION_EXPIRADA, request.url);
    expirada.searchParams.set("destino", RUTA_REPORTES);
    return NextResponse.redirect(expirada);
  }

  const destino = new URL(RUTA_LOGIN, request.url);
  if (pathname !== RUTA_PORTAL && pathname !== RUTA_CAMBIO_DE_CLAVE) {
    destino.searchParams.set("destino", `${pathname}${search}`);
  }
  return NextResponse.redirect(destino);
}

export const config = {
  matcher: ["/portal/:path*", "/login", "/cambiar-clave"],
};
