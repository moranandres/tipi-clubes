import { NextResponse, type NextRequest } from "next/server";
import { api } from "@/lib/api/cliente";
import { COOKIE_SESION, RUTA_LOGIN, opcionesCookieVencida } from "@/lib/sesion/cookie";
import { esMismoOrigen } from "@/lib/sesion/peticion";

const ESPERA_MAXIMA_MS = 5000;
const VER_OTRA_PAGINA = 303;

function esNavegacionDelFormulario(request: NextRequest): boolean {
  return request.headers.get("sec-fetch-mode") === "navigate";
}

export async function POST(request: NextRequest) {
  if (!esMismoOrigen(request)) {
    return NextResponse.json({ mensaje: "Origen no permitido." }, { status: 403 });
  }

  const token = request.cookies.get(COOKIE_SESION)?.value;

  if (token) {
    await api
      .POST("/api/auth/logout", {
        headers: { Authorization: `Bearer ${token}` },
        cache: "no-store",
        signal: AbortSignal.timeout(ESPERA_MAXIMA_MS),
      })
      .catch(() => null);
  }

  const respuesta = esNavegacionDelFormulario(request)
    ? new NextResponse(null, { status: VER_OTRA_PAGINA, headers: { Location: RUTA_LOGIN } })
    : new NextResponse(null, { status: 204 });
  respuesta.cookies.set(COOKIE_SESION, "", opcionesCookieVencida());
  return respuesta;
}
