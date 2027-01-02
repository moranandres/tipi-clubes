import type { NextRequest } from "next/server";
import { api } from "@/lib/api/cliente";
import { RUTA_INSTITUCIONES } from "@/lib/portal/filtros-instituciones";
import { rutaDeFichaConAviso } from "@/lib/portal/reglas-documentos-adhesion";
import { idDe } from "@/lib/portal/validacion";
import { SIN_RESPUESTA, redirigir, reenviarArchivo } from "@/lib/sesion/descarga";

export async function GET(
  request: NextRequest,
  { params }: RouteContext<"/portal/instituciones/[id]/documentos/[documentoId]/archivo">,
) {
  const { id: segmentoDeInstitucion, documentoId: segmentoDeDocumento } = await params;
  const id = idDe(segmentoDeInstitucion);
  const documentoId = idDe(segmentoDeDocumento);

  if (!id || !documentoId) {
    return redirigir(RUTA_INSTITUCIONES);
  }

  return reenviarArchivo(request, {
    rutaDeVuelta: rutaDeFichaConAviso(id, SIN_RESPUESTA),
    rutaSegunEstado: (estado) => rutaDeFichaConAviso(id, estado),
    pedir: (opciones) =>
      api.GET("/api/instituciones/{id}/documentos-adhesion/{documentoId}/archivo", {
        ...opciones,
        params: { path: { id, documentoId } },
      }),
  });
}
