"use client";

import { Archive } from "lucide-react";
import { ResolverConMotivo } from "@/components/portal/formularios/ResolverConMotivo";
import { retirarDocumentoDeAdhesion } from "@/lib/acciones/documentos-adhesion";
import { dejarAvisos, olvidarAvisos } from "@/lib/portal/avisos-pendientes";
import {
  ID_DEL_TITULO_DE_DOCUMENTOS,
  LIMITES_DE_DOCUMENTO_DE_ADHESION,
  destinoDeAvisosDeDocumentos,
} from "@/lib/portal/reglas-documentos-adhesion";

type Props = {
  institucionId: number;
  documentoId: number;
  referencia: string;
};

export function RetirarDocumentoDeAdhesion({ institucionId, documentoId, referencia }: Props) {
  const destino = destinoDeAvisosDeDocumentos(institucionId);

  return (
    <ResolverConMotivo
      compacto
      titulo={`Retirar ${referencia}`}
      descripcion="El archivo se elimina y no se puede recuperar desde el portal. Los datos del documento quedan en el historial con el motivo del retiro."
      etiqueta={
        <>
          Retirar
          <span className="sr-only"> {referencia}</span>
        </>
      }
      confirmar="Sí, retirar"
      textoCargando="Retirando"
      icono={<Archive aria-hidden="true" size={16} />}
      minimo={1}
      maximo={LIMITES_DE_DOCUMENTO_DE_ADHESION.motivo}
      ayuda={`Obligatorio, hasta ${LIMITES_DE_DOCUMENTO_DE_ADHESION.motivo} caracteres. También lo ve el responsable institucional.`}
      resolver={(motivo) => {
        olvidarAvisos(destino);
        return retirarDocumentoDeAdhesion(institucionId, documentoId, motivo);
      }}
      alResolver={({ mensaje }) => {
        document.getElementById(ID_DEL_TITULO_DE_DOCUMENTOS)?.focus();
        dejarAvisos(destino, [mensaje]);
      }}
    />
  );
}
