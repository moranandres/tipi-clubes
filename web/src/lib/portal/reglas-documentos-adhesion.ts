import { RUTA_INSTITUCIONES } from "./filtros-instituciones";
import { opcionValida, rutaConConsulta } from "./parametros";
import { esFechaValida } from "./tiempo";
import { errorDeObligatorio } from "./validacion";

export const TIPOS_DE_DOCUMENTO_DE_ADHESION = [
  "CONVENIO",
  "CARTA_COMPROMISO",
  "ACTA",
  "OFICIO",
  "OTRO",
] as const;

export type TipoDeDocumentoDeAdhesion = (typeof TIPOS_DE_DOCUMENTO_DE_ADHESION)[number];

export const NOMBRES_DE_DOCUMENTO_DE_ADHESION: Record<TipoDeDocumentoDeAdhesion, string> = {
  CONVENIO: "Convenio",
  CARTA_COMPROMISO: "Carta de compromiso",
  ACTA: "Acta",
  OFICIO: "Oficio",
  OTRO: "Otro documento",
};

export const OPCIONES_DE_DOCUMENTO_DE_ADHESION = TIPOS_DE_DOCUMENTO_DE_ADHESION.map((tipo) => ({
  valor: tipo,
  texto: NOMBRES_DE_DOCUMENTO_DE_ADHESION[tipo],
}));

export type DatosDeDocumentoDeAdhesion = {
  tipo: string;
  referencia: string;
  fechaDocumento: string;
};

export type CampoDeDocumentoDeAdhesion = keyof DatosDeDocumentoDeAdhesion | "archivo";
export type ErroresDeDocumentoDeAdhesion = Partial<Record<CampoDeDocumentoDeAdhesion, string>>;

export const CAMPOS_DE_DOCUMENTO_DE_ADHESION: readonly (keyof DatosDeDocumentoDeAdhesion)[] = [
  "tipo",
  "referencia",
  "fechaDocumento",
];

export const CAMPOS_CON_ERROR_DE_DOCUMENTO: readonly CampoDeDocumentoDeAdhesion[] = [
  ...CAMPOS_DE_DOCUMENTO_DE_ADHESION,
  "archivo",
];

export const LIMITES_DE_DOCUMENTO_DE_ADHESION = {
  referencia: 150,
  motivo: 500,
} as const;

export const ANCLA_DE_DOCUMENTOS = "documentacion-de-respaldo";
export const ID_DEL_TITULO_DE_DOCUMENTOS = "titulo-documentacion-de-respaldo";

export function rutaDeArchivoDeAdhesion(institucionId: number, documentoId: number): string {
  return rutaConConsulta(`${RUTA_INSTITUCIONES}/${institucionId}/documentos/${documentoId}/archivo`, {
    descargar: 1,
  });
}

export function destinoDeAvisosDeDocumentos(institucionId: number): string {
  return `${RUTA_INSTITUCIONES}/${institucionId}#${ANCLA_DE_DOCUMENTOS}`;
}

const AVISOS_DE_DOCUMENTO = [
  "documento-sin-permiso",
  "documento-faltante",
  "documento-retirado",
  "documento-sin-abrir",
] as const;

type AvisoDeDocumento = (typeof AVISOS_DE_DOCUMENTO)[number];

const MENSAJES_DE_AVISO_DE_DOCUMENTO: Record<AvisoDeDocumento, string> = {
  "documento-sin-permiso": "Tu cuenta no tiene permiso para descargar este documento de respaldo.",
  "documento-faltante":
    "No encontramos ese documento de respaldo en el servidor. Avisa al administrador del sistema.",
  "documento-retirado": "El documento de respaldo fue retirado y su archivo ya no está disponible.",
  "documento-sin-abrir":
    "No pudimos descargar el documento en este momento. Inténtalo de nuevo en unos minutos.",
};

const PROHIBIDO = 403;
const NO_ENCONTRADO = 404;
const CONFLICTO = 409;

function avisoSegunEstado(estado: number): AvisoDeDocumento {
  switch (estado) {
    case PROHIBIDO:
      return "documento-sin-permiso";
    case NO_ENCONTRADO:
      return "documento-faltante";
    case CONFLICTO:
      return "documento-retirado";
    default:
      return "documento-sin-abrir";
  }
}

export function rutaDeFichaConAviso(institucionId: number, estado: number): string {
  return rutaConConsulta(`${RUTA_INSTITUCIONES}/${institucionId}`, { aviso: avisoSegunEstado(estado) });
}

export function mensajeDeAvisoDeDocumento(aviso: string | string[] | undefined): string | null {
  const clave = typeof aviso === "string" ? opcionValida(AVISOS_DE_DOCUMENTO, aviso) : null;
  return clave ? MENSAJES_DE_AVISO_DE_DOCUMENTO[clave] : null;
}

export function esTipoDeDocumentoDeAdhesion(valor: string): valor is TipoDeDocumentoDeAdhesion {
  return TIPOS_DE_DOCUMENTO_DE_ADHESION.includes(valor as TipoDeDocumentoDeAdhesion);
}

function errorDeFecha(fecha: string, hoy: string): string | undefined {
  if (!fecha) {
    return "Indica la fecha que consta en el documento.";
  }
  if (!esFechaValida(fecha)) {
    return "Escribe la fecha con el formato día/mes/año.";
  }
  return fecha > hoy ? "La fecha del documento no puede ser futura." : undefined;
}

export function validarDocumentoDeAdhesion(
  datos: DatosDeDocumentoDeAdhesion,
  tieneArchivo: boolean,
  hoy: string,
): ErroresDeDocumentoDeAdhesion {
  return {
    tipo: esTipoDeDocumentoDeAdhesion(datos.tipo) ? undefined : "Elige el tipo de documento.",
    referencia: errorDeObligatorio(
      datos.referencia,
      "Escribe la referencia que identifica al documento.",
      LIMITES_DE_DOCUMENTO_DE_ADHESION.referencia,
    ),
    fechaDocumento: errorDeFecha(datos.fechaDocumento, hoy),
    archivo: tieneArchivo ? undefined : "Adjunta el archivo del documento.",
  };
}
