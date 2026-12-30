import "server-only";
import { cache } from "react";
import { api, type Esquemas } from "./cliente";
import { conSesion, exigirAutenticacion, intentar, tokenDeSesion } from "./con-sesion";
import { comoDetalle, type ResultadoDeDetalle } from "./detalle";

export type ResumenPanel = Esquemas["PanelResumenResponse"];
export type IndicadoresActividad = Esquemas["IndicadoresSeguimiento"];

export type ActividadPanel = {
  indicadores: IndicadoresActividad | null;
  estudiantesActivos: number | null;
  inscripcionesActivas: number | null;
};

export type ResultadoDeActividad =
  | { estado: "ok"; datos: ActividadPanel }
  | { estado: "denegado"; mensaje: string };

export const obtenerResumenPanel = cache(async (): Promise<ResultadoDeDetalle<ResumenPanel>> => {
  const token = await tokenDeSesion();
  return comoDetalle(await intentar(api.GET("/api/panel/resumen", conSesion(token))));
});

export const obtenerActividadPanel = cache(async (): Promise<ResultadoDeActividad> => {
  const token = await tokenDeSesion();

  const [seguimiento, estudiantes, inscripciones] = await Promise.all([
    intentar(api.GET("/api/seguimiento/resumen", conSesion(token))),
    intentar(
      api.GET("/api/estudiantes", {
        ...conSesion(token),
        params: { query: { estado: "ACTIVO", tamano: 1 } },
      }),
    ),
    intentar(
      api.GET("/api/inscripciones", {
        ...conSesion(token),
        params: { query: { estado: "ACTIVA", tamano: 1 } },
      }),
    ),
  ]);

  exigirAutenticacion(seguimiento, estudiantes, inscripciones);

  const resultado = comoDetalle(seguimiento);
  if (resultado.estado === "denegado") {
    return resultado;
  }
  return {
    estado: "ok",
    datos: {
      indicadores: seguimiento.datos?.totales ?? null,
      estudiantesActivos: estudiantes.datos?.totalElementos ?? null,
      inscripcionesActivas: inscripciones.datos?.totalElementos ?? null,
    },
  };
});
