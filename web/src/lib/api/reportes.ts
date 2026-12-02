import "server-only";
import type { NextRequest, NextResponse } from "next/server";
import {
  AVISO_FILTROS_INVALIDOS,
  avisoSegunEstado,
  PARAMETRO_DE_DESCARGA,
  leerSolicitudDeReporte,
  rutaDeDescarga,
  rutaDeReportes,
  type Reporte,
  type SolicitudDeReporte,
} from "@/lib/portal/filtros-reportes";
import { redirigir, reenviarArchivo, type OpcionesDeDescarga } from "@/lib/sesion/descarga";
import { api } from "./cliente";

type Pedido = (solicitud: SolicitudDeReporte, opciones: OpcionesDeDescarga) => Promise<{ response: Response }>;

function opcional<T>(valor: T | null): T | undefined {
  return valor ?? undefined;
}

function pedirSeguimiento(solicitud: SolicitudDeReporte, opciones: OpcionesDeDescarga) {
  const { formato, club, desde, hasta } = solicitud;
  if (club) {
    return api.GET("/api/reportes/seguimiento/clubes/{clubId}", {
      ...opciones,
      params: { path: { clubId: club }, query: { formato, desde: opcional(desde), hasta: opcional(hasta) } },
    });
  }
  return api.GET("/api/reportes/seguimiento", {
    ...opciones,
    params: {
      query: {
        formato,
        periodoId: opcional(solicitud.periodo),
        institucionId: opcional(solicitud.institucion),
        desde: opcional(desde),
        hasta: opcional(hasta),
      },
    },
  });
}

function pedirAsistencia(solicitud: SolicitudDeReporte, opciones: OpcionesDeDescarga) {
  const { formato, club, desde, hasta } = solicitud;
  if (club) {
    return api.GET("/api/reportes/asistencia/clubes/{clubId}", {
      ...opciones,
      params: { path: { clubId: club }, query: { formato, desde: opcional(desde), hasta: opcional(hasta) } },
    });
  }
  return api.GET("/api/reportes/asistencia", {
    ...opciones,
    params: {
      query: {
        formato,
        periodoId: opcional(solicitud.periodo),
        institucionId: opcional(solicitud.institucion),
        desde: opcional(desde),
        hasta: opcional(hasta),
      },
    },
  });
}

function pedirMatricula(solicitud: SolicitudDeReporte, opciones: OpcionesDeDescarga) {
  const { formato, club } = solicitud;
  if (club) {
    return api.GET("/api/reportes/matricula/clubes/{clubId}", {
      ...opciones,
      params: { path: { clubId: club }, query: { formato, estado: opcional(solicitud.estadoDeInscripcion) } },
    });
  }
  return api.GET("/api/reportes/matricula", {
    ...opciones,
    params: {
      query: {
        formato,
        periodoId: opcional(solicitud.periodo),
        institucionId: opcional(solicitud.institucion),
      },
    },
  });
}

function pedirCertificados(solicitud: SolicitudDeReporte, opciones: OpcionesDeDescarga) {
  return api.GET("/api/reportes/certificados", {
    ...opciones,
    params: {
      query: {
        formato: solicitud.formato,
        periodoId: opcional(solicitud.periodo),
        institucionId: opcional(solicitud.institucion),
        clubId: opcional(solicitud.club),
        tipo: opcional(solicitud.tipo),
        estado: opcional(solicitud.estadoDeCertificado),
        desde: opcional(solicitud.desde),
        hasta: opcional(solicitud.hasta),
      },
    },
  });
}

const PEDIDOS: Record<Reporte, Pedido> = {
  seguimiento: pedirSeguimiento,
  asistencia: pedirAsistencia,
  matricula: pedirMatricula,
  certificados: pedirCertificados,
};

export function descargarReporte(request: NextRequest, reporte: Reporte): Promise<NextResponse> | NextResponse {
  const lectura = leerSolicitudDeReporte(reporte, request.nextUrl.searchParams);

  if (!lectura.valida) {
    return redirigir(rutaDeReportes(lectura.filtros, AVISO_FILTROS_INVALIDOS, reporte));
  }

  if (!request.nextUrl.searchParams.has(PARAMETRO_DE_DESCARGA)) {
    const consulta = new URLSearchParams(request.nextUrl.searchParams);
    consulta.set(PARAMETRO_DE_DESCARGA, "1");
    return redirigir(`${rutaDeDescarga(reporte)}?${consulta.toString()}`);
  }

  const { solicitud } = lectura;

  return reenviarArchivo(request, {
    rutaDeVuelta: rutaDeReportes(solicitud, "no-disponible", reporte),
    rutaSegunEstado: (estado) => rutaDeReportes(solicitud, avisoSegunEstado(estado), reporte),
    pedir: (opciones) => PEDIDOS[reporte](solicitud, opciones),
  });
}
