import "server-only";
import { api, type Esquemas } from "./cliente";
import { conSesion, intentar, tokenDeSesion } from "./con-sesion";
import { comoDetalle, type ResultadoDeDetalle } from "./detalle";

export type DocumentoDeAdhesion = Esquemas["DocumentoAdhesionResponse"];

export async function listarDocumentosDeAdhesion(
  institucionId: number,
): Promise<ResultadoDeDetalle<DocumentoDeAdhesion[]>> {
  const token = await tokenDeSesion();

  return comoDetalle(
    await intentar(
      api.GET("/api/instituciones/{id}/documentos-adhesion", {
        ...conSesion(token),
        params: { path: { id: institucionId } },
      }),
    ),
  );
}
