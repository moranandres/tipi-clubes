import { CircleAlert, Download, FileText, Info, TriangleAlert } from "lucide-react";
import { AvisosPendientes } from "@/components/portal/formularios/AvisosPendientes";
import { BotonRecargar } from "@/components/portal/formularios/BotonRecargar";
import { PuntoDeEstado } from "@/components/portal/PuntoDeEstado";
import { BASE_BOTON, TAMANOS_BOTON, VARIANTES_BOTON } from "@/components/ui/estilos-boton";
import { listarDocumentosDeAdhesion, type DocumentoDeAdhesion } from "@/lib/api/documentos-adhesion";
import {
  puedeDescargarDocumentosDeAdhesion,
  puedeGestionarDocumentosDeAdhesion,
} from "@/lib/portal/permisos";
import { tamanoLegible } from "@/lib/portal/reglas-autorizaciones";
import {
  ANCLA_DE_DOCUMENTOS,
  ID_DEL_TITULO_DE_DOCUMENTOS,
  NOMBRES_DE_DOCUMENTO_DE_ADHESION,
  destinoDeAvisosDeDocumentos,
  rutaDeArchivoDeAdhesion,
} from "@/lib/portal/reglas-documentos-adhesion";
import { fechaCorta, momentoCorto } from "@/lib/portal/tiempo";
import { FormularioDocumentoDeAdhesion } from "./FormularioDocumentoDeAdhesion";
import { RetirarDocumentoDeAdhesion } from "./RetirarDocumentoDeAdhesion";

type Props = {
  institucionId: number;
  adherida: boolean;
  rol?: string;
};

const ENLACE = `${BASE_BOTON} ${TAMANOS_BOTON.compacto} ${VARIANTES_BOTON.elevado} whitespace-nowrap`;
const MENSAJE_FALTA = "Falta la documentación de respaldo de esta adhesión.";
const MENSAJE_VACIO = "Todavía no hay documentos de respaldo registrados.";
const MENSAJE_SIN_VIGENTES = "No hay documentos de respaldo vigentes.";
const MENSAJE_SIN_LISTA =
  "No pudimos cargar los documentos de respaldo. El resto de la ficha funciona con normalidad.";

function conAutor(momento?: string, autor?: string): string {
  return [momentoCorto(momento), autor ? `por ${autor}` : null].filter(Boolean).join(", ");
}

function Documento({
  documento,
  institucionId,
  descarga,
  gestiona,
}: {
  documento: DocumentoDeAdhesion;
  institucionId: number;
  descarga: boolean;
  gestiona: boolean;
}) {
  const id = documento.id ?? 0;
  const retirado = Boolean(documento.retirado);
  const tipo = documento.tipo ? NOMBRES_DE_DOCUMENTO_DE_ADHESION[documento.tipo] : "Documento";
  const referencia = documento.referencia ?? tipo;
  const conAcciones = !retirado && (descarga || gestiona);

  return (
    <li
      className={`min-w-0 rounded-pieza p-4 sm:p-5 ${retirado ? "border border-dashed border-linea" : "bg-superficie"}`}
    >
      <div className="flex flex-wrap items-start justify-between gap-x-3 gap-y-1 text-sm text-tenue">
        <PuntoDeEstado punto={retirado ? "bg-tenue" : "bg-exito"}>
          {tipo}
          {retirado ? " · Retirado" : ""}
        </PuntoDeEstado>
        <p>
          Fechado el <span className="cifras">{fechaCorta(documento.fechaDocumento)}</span>
        </p>
      </div>
      <h3 className={`mt-2 break-words font-medium ${retirado ? "text-tenue" : ""}`}>{referencia}</h3>
      {documento.archivoNombre ? (
        <p className="mt-2 flex min-w-0 items-center gap-2 text-sm text-tenue">
          <FileText aria-hidden="true" size={16} className="shrink-0" />
          <span className="min-w-0 truncate" title={documento.archivoNombre}>
            {documento.archivoNombre}
          </span>
          {typeof documento.archivoTamano === "number" ? (
            <span className="cifras shrink-0">{tamanoLegible(documento.archivoTamano)}</span>
          ) : null}
        </p>
      ) : null}
      <p className="cifras mt-2 break-words text-sm text-tenue">
        Registrado {conAutor(documento.fechaRegistro, documento.registradoPor)}
      </p>
      {retirado && documento.fechaRetiro ? (
        <p className="mt-2 break-words text-sm">
          <span className="cifras text-tenue">
            Retirado {conAutor(documento.fechaRetiro, documento.retiradoPor)}
          </span>
          {documento.motivoRetiro ? (
            <span className="mt-1 block whitespace-pre-line">Motivo: {documento.motivoRetiro}</span>
          ) : null}
        </p>
      ) : null}
      {conAcciones ? (
        <div className="mt-4 flex flex-wrap items-start gap-2">
          {descarga ? (
            <a href={rutaDeArchivoDeAdhesion(institucionId, id)} className={ENLACE}>
              <Download aria-hidden="true" size={16} />
              Descargar
              <span className="sr-only"> {referencia}</span>
            </a>
          ) : null}
          {gestiona ? (
            <RetirarDocumentoDeAdhesion
              institucionId={institucionId}
              documentoId={id}
              referencia={referencia}
            />
          ) : null}
        </div>
      ) : null}
    </li>
  );
}

function SinVigentes({ adherida, hayRetirados }: { adherida: boolean; hayRetirados: boolean }) {
  return adherida ? (
    <p className="mt-4 flex items-start gap-2 text-[0.9375rem]">
      <TriangleAlert aria-hidden="true" size={18} className="mt-0.5 shrink-0 text-aviso" />
      <span className="min-w-0">{MENSAJE_FALTA}</span>
    </p>
  ) : (
    <p className="mt-4 text-[0.9375rem] text-tenue">{hayRetirados ? MENSAJE_SIN_VIGENTES : MENSAJE_VACIO}</p>
  );
}

async function Documentos({ institucionId, adherida, rol }: Props) {
  const resultado = await listarDocumentosDeAdhesion(institucionId);

  if (resultado.estado !== "ok") {
    return (
      <div role="alert" className="mt-4 rounded-pieza bg-superficie p-4 sm:p-5">
        <p className="flex items-start gap-2 text-[0.9375rem]">
          <CircleAlert aria-hidden="true" size={18} className="mt-0.5 shrink-0 text-error" />
          <span className="min-w-0">
            {resultado.estado === "denegado" ? resultado.mensaje : MENSAJE_SIN_LISTA}
          </span>
        </p>
        <div className="mt-4">
          <BotonRecargar />
        </div>
      </div>
    );
  }

  const documentos = resultado.datos;
  const descarga = puedeDescargarDocumentosDeAdhesion(rol);
  const gestiona = puedeGestionarDocumentosDeAdhesion(rol);
  const hayVigentes = documentos.some((documento) => !documento.retirado);

  return (
    <>
      {hayVigentes ? null : (
        <SinVigentes adherida={adherida} hayRetirados={documentos.length > 0} />
      )}
      {gestiona ? <FormularioDocumentoDeAdhesion institucionId={institucionId} /> : null}
      <AvisosPendientes
        destino={destinoDeAvisosDeDocumentos(institucionId)}
        tono="exito"
        className="mt-4"
      />
      {documentos.length > 0 ? (
        <ul className="mt-4 flex flex-col gap-3">
          {documentos.map((documento) => (
            <Documento
              key={documento.id}
              documento={documento}
              institucionId={institucionId}
              descarga={descarga}
              gestiona={gestiona}
            />
          ))}
        </ul>
      ) : null}
      {!descarga && hayVigentes ? (
        <p className="mt-4 flex items-start gap-2 text-sm text-tenue">
          <Info aria-hidden="true" size={16} className="mt-0.5 shrink-0" />
          <span className="min-w-0">
            Tu rol permite consultar qué documentos hay, pero no abrir sus archivos.
          </span>
        </p>
      ) : null}
    </>
  );
}

export function DocumentosDeAdhesion(props: Props) {
  return (
    <section
      id={ANCLA_DE_DOCUMENTOS}
      aria-labelledby={ID_DEL_TITULO_DE_DOCUMENTOS}
      className="mt-8 border-t border-linea pt-8"
    >
      <h2 id={ID_DEL_TITULO_DE_DOCUMENTOS} tabIndex={-1} className="text-lg font-medium">
        Documentación de respaldo de la adhesión
      </h2>
      <Documentos {...props} />
    </section>
  );
}
