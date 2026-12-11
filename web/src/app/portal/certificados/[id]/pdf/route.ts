import type { NextRequest } from "next/server";
import { api } from "@/lib/api/cliente";
import {
  RUTA_CERTIFICADOS,
  avisoDePdfSegunEstado,
  rutaDeCertificado,
} from "@/lib/portal/filtros-certificados";
import { idDe } from "@/lib/portal/validacion";
import { SIN_RESPUESTA, redirigir, reenviarArchivo } from "@/lib/sesion/descarga";

export async function GET(request: NextRequest, { params }: RouteContext<"/portal/certificados/[id]/pdf">) {
  const { id: segmento } = await params;
  const id = idDe(segmento);

  if (!id) {
    return redirigir(RUTA_CERTIFICADOS);
  }

  return reenviarArchivo(request, {
    rutaDeVuelta: rutaDeCertificado(id, avisoDePdfSegunEstado(SIN_RESPUESTA)),
    rutaSegunEstado: (estado) => rutaDeCertificado(id, avisoDePdfSegunEstado(estado)),
    pedir: (opciones) =>
      api.GET("/api/certificados/{id}/pdf", {
        ...opciones,
        params: { path: { id } },
      }),
  });
}
