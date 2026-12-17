import "server-only";
import { api, type Esquemas } from "@/lib/api/cliente";
import { DEMASIADAS_SOLICITUDES, minutosDeEspera, textoDeMinutos } from "@/lib/api/limite";

const ESPERA_MAXIMA_MS = 8000;

export const LONGITUD_MAXIMA_DE_CREDENCIAL = 200;

const MENSAJE_CREDENCIALES = "Usuario o contraseña incorrectos, o cuenta temporalmente no disponible.";
const MENSAJE_SIN_SERVICIO =
  "El servidor de TIPI 3.0 no responde. Vuelve a intentarlo en unos minutos.";
const MENSAJE_FALTAN_DATOS = "Escribe tu usuario y tu contraseña.";
const MENSAJE_DEMASIADO_LARGOS = "El usuario o la contraseña son demasiado largos.";

export type InicioDeSesion =
  | {
      estado: "abierta";
      token: string;
      duracionSegundos?: number;
      usuario: Esquemas["UsuarioResumen"] | null;
    }
  | { estado: "rechazada"; codigo: number; mensaje: string; minutosDeEspera?: number };

function rechazo(codigo: number, mensaje: string, minutos?: number): InicioDeSesion {
  return { estado: "rechazada", codigo, mensaje, minutosDeEspera: minutos };
}

export async function iniciarSesionEnElServidor(
  identificador: string,
  password: string,
): Promise<InicioDeSesion> {
  if (!identificador || !password) {
    return rechazo(400, MENSAJE_FALTAN_DATOS);
  }
  if (
    identificador.length > LONGITUD_MAXIMA_DE_CREDENCIAL ||
    password.length > LONGITUD_MAXIMA_DE_CREDENCIAL
  ) {
    return rechazo(400, MENSAJE_DEMASIADO_LARGOS);
  }

  try {
    const { data, error, response } = await api.POST("/api/auth/login", {
      body: { identificador, password },
      cache: "no-store",
      signal: AbortSignal.timeout(ESPERA_MAXIMA_MS),
    });

    if (data?.accessToken) {
      return {
        estado: "abierta",
        token: data.accessToken,
        duracionSegundos: data.expiresInSeconds,
        usuario: data.usuario ?? null,
      };
    }
    if (response.status === 401) {
      return rechazo(401, error?.detail ?? MENSAJE_CREDENCIALES);
    }
    if (response.status === DEMASIADAS_SOLICITUDES) {
      const minutos = minutosDeEspera(response);
      return rechazo(
        DEMASIADAS_SOLICITUDES,
        `Demasiados intentos. Espera ${textoDeMinutos(minutos)}.`,
        minutos,
      );
    }
    if (response.status === 400) {
      return rechazo(400, error?.detail ?? "Revisa los datos e inténtalo de nuevo.");
    }
    return rechazo(502, MENSAJE_SIN_SERVICIO);
  } catch {
    return rechazo(503, MENSAJE_SIN_SERVICIO);
  }
}
