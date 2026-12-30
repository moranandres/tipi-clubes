export const COOKIE_SESION = "tipi_sesion";
export const COOKIE_AVISO_SESION = "tipi_aviso_sesion";

export const RUTA_LOGIN = "/login";
export const RUTA_PORTAL = "/portal";
export const RUTA_CAMBIO_DE_CLAVE = "/cambiar-clave";
export const RUTA_SESION_EXPIRADA = "/login?sesion=expirada";

const DESTINO_DEL_PORTAL = /^\/portal(?:[/?]|$)/;

export function esDestinoDelPortal(destino: string | null | undefined): destino is string {
  return typeof destino === "string" && DESTINO_DEL_PORTAL.test(destino);
}

const DURACION_PREDETERMINADA_S = 30 * 60;
const DURACION_DEL_AVISO_S = 12 * 60 * 60;
const VALOR_DEL_AVISO = "1";

type AlmacenDeCookies = {
  set(nombre: string, valor: string, opciones: ReturnType<typeof opcionesCookieSesion>): unknown;
};

function cookieSegura(): boolean {
  const indicada = process.env.SESION_COOKIE_SEGURA?.trim().toLowerCase();
  if (indicada === "true") {
    return true;
  }
  if (indicada === "false") {
    return false;
  }
  return process.env.NODE_ENV === "production";
}

function opcionesCookieSesion(duracionSegundos?: number) {
  const duracion =
    duracionSegundos && duracionSegundos > 0
      ? Math.floor(duracionSegundos)
      : DURACION_PREDETERMINADA_S;

  return {
    httpOnly: true,
    secure: cookieSegura(),
    sameSite: "lax" as const,
    path: "/",
    maxAge: duracion,
  };
}

export function guardarSesion(cookies: AlmacenDeCookies, token: string, duracionSegundos?: number): void {
  cookies.set(COOKIE_SESION, token, opcionesCookieSesion(duracionSegundos));
  cookies.set(COOKIE_AVISO_SESION, VALOR_DEL_AVISO, opcionesCookieSesion(DURACION_DEL_AVISO_S));
}

export function borrarSesion(cookies: AlmacenDeCookies): void {
  const vencida = { ...opcionesCookieSesion(), maxAge: 0 };
  cookies.set(COOKIE_SESION, "", vencida);
  cookies.set(COOKIE_AVISO_SESION, "", vencida);
}
