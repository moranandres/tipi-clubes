import "server-only";
import { cache } from "react";
import { AVISOS_DE_CORREO_RECIENTES, RESPALDOS_POR_PAGINA } from "@/lib/portal/reglas-respaldos";
import { api, type Esquemas } from "./cliente";
import { conSesion, exigirAutenticacion, intentar, tokenDeSesion } from "./con-sesion";
import { comoDetalle, type ResultadoDeDetalle } from "./detalle";
import { comoLista, type ResultadoDeLista } from "./lista";

export type EstadoDeRespaldos = Esquemas["EstadoRespaldosResponse"];
export type Respaldo = Esquemas["RespaldoResponse"];
export type EstadoDeCorreo = Esquemas["EstadoCorreoResponse"];
export type AvisoDeCorreo = Esquemas["AvisoCorreoResponse"];

export type ResultadoDeEstado =
  | { estado: "ok"; datos: EstadoDeRespaldos; consultadoEn: number }
  | { estado: "denegado"; mensaje: string }
  | { estado: "sin-servicio" };

export type ResultadoDeEstadoDeCorreo =
  | { estado: "ok"; datos: EstadoDeCorreo }
  | { estado: "denegado"; mensaje: string }
  | { estado: "sin-servicio" };

const ACCESO_DENEGADO = 403;
const MENSAJE_DENEGADO = "Solo el administrador puede consultar los respaldos.";
const MENSAJE_CORREO_DENEGADO = "Solo el administrador puede consultar los avisos por correo.";

export const consultarEstadoDeRespaldos = cache(async (): Promise<ResultadoDeEstado> => {
  const token = await tokenDeSesion();
  const respuesta = await intentar(api.GET("/api/respaldos/estado", conSesion(token)));

  exigirAutenticacion(respuesta);
  if (respuesta.estado === ACCESO_DENEGADO) {
    return { estado: "denegado", mensaje: respuesta.detalle ?? MENSAJE_DENEGADO };
  }
  if (!respuesta.datos) {
    return { estado: "sin-servicio" };
  }
  return { estado: "ok", datos: respuesta.datos, consultadoEn: Date.now() };
});

export async function listarRespaldos(pagina: number): Promise<ResultadoDeLista<Respaldo>> {
  const token = await tokenDeSesion();

  return comoLista<Respaldo>(
    await intentar(
      api.GET("/api/respaldos", {
        ...conSesion(token),
        params: { query: { pagina: pagina - 1, tamano: RESPALDOS_POR_PAGINA } },
      }),
    ),
  );
}

export async function obtenerRespaldo(id: number): Promise<ResultadoDeDetalle<Respaldo>> {
  const token = await tokenDeSesion();

  return comoDetalle(
    await intentar(
      api.GET("/api/respaldos/{id}", {
        ...conSesion(token),
        params: { path: { id } },
      }),
    ),
  );
}

export const consultarEstadoDeCorreo = cache(async (): Promise<ResultadoDeEstadoDeCorreo> => {
  const token = await tokenDeSesion();
  const respuesta = await intentar(api.GET("/api/correo/estado", conSesion(token)));

  exigirAutenticacion(respuesta);
  if (respuesta.estado === ACCESO_DENEGADO) {
    return { estado: "denegado", mensaje: respuesta.detalle ?? MENSAJE_CORREO_DENEGADO };
  }
  if (!respuesta.datos) {
    return { estado: "sin-servicio" };
  }
  return { estado: "ok", datos: respuesta.datos };
});

export async function listarAvisosDeCorreo(): Promise<ResultadoDeLista<AvisoDeCorreo>> {
  const token = await tokenDeSesion();

  return comoLista<AvisoDeCorreo>(
    await intentar(
      api.GET("/api/correo/avisos", {
        ...conSesion(token),
        params: { query: { pagina: 0, tamano: AVISOS_DE_CORREO_RECIENTES } },
      }),
    ),
  );
}
