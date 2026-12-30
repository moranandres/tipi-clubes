import { fechaDeFiltro, rangoOrdenado } from "./filtros-actividades";
import {
  enteroPositivo,
  opcionValida,
  paginaEnRuta,
  primerValor,
  rutaConConsulta,
  type ParametrosDeBusqueda,
} from "./parametros";

export const TIPOS_DE_EVIDENCIA = ["FOTOGRAFIA", "DOCUMENTO", "ENLACE", "PRODUCTO"] as const;
export const ESTADOS_DE_EVIDENCIA = ["ACTIVA", "RETIRADA"] as const;

export type TipoEvidencia = (typeof TIPOS_DE_EVIDENCIA)[number];
export type EstadoEvidencia = (typeof ESTADOS_DE_EVIDENCIA)[number];

export const NOMBRES_DE_TIPO_DE_EVIDENCIA: Record<TipoEvidencia, string> = {
  FOTOGRAFIA: "Fotografía",
  DOCUMENTO: "Documento",
  ENLACE: "Enlace",
  PRODUCTO: "Producto",
};

export const PLURALES_DE_TIPO_DE_EVIDENCIA: Record<TipoEvidencia, string> = {
  FOTOGRAFIA: "Fotografías",
  DOCUMENTO: "Documentos",
  ENLACE: "Enlaces",
  PRODUCTO: "Productos",
};

export const DESCRIPCIONES_DE_TIPO_DE_EVIDENCIA: Record<TipoEvidencia, string> = {
  FOTOGRAFIA: "Foto JPG o PNG de la sesión.",
  DOCUMENTO: "Informe o acta en PDF.",
  ENLACE: "Video, repositorio o publicación en la web.",
  PRODUCTO: "Lo que construyeron: PDF o enlace.",
};

export const PUNTOS_DE_TIPO_DE_EVIDENCIA: Record<TipoEvidencia, string> = {
  FOTOGRAFIA: "bg-acento",
  DOCUMENTO: "bg-exito",
  ENLACE: "bg-aviso",
  PRODUCTO: "bg-error",
};

export const NOMBRES_DE_ESTADO_DE_EVIDENCIA: Record<EstadoEvidencia, string> = {
  ACTIVA: "Activas",
  RETIRADA: "Retiradas",
};

export type FiltrosEvidencias = {
  q: string;
  tipo: TipoEvidencia | null;
  estado: EstadoEvidencia | null;
  club: number | null;
  institucion: number | null;
  desde: string | null;
  hasta: string | null;
  pagina: number;
};

export const RUTA_EVIDENCIAS = "/portal/evidencias";
export const RUTA_NUEVA_EVIDENCIA = "/portal/evidencias/nueva";
export const EVIDENCIAS_POR_PAGINA = 12;

export const FILTROS_DE_EVIDENCIAS_VACIOS: FiltrosEvidencias = {
  q: "",
  tipo: null,
  estado: null,
  club: null,
  institucion: null,
  desde: null,
  hasta: null,
  pagina: 1,
};

export function leerFiltrosDeEvidencias(parametros: ParametrosDeBusqueda): FiltrosEvidencias {
  return {
    q: "",
    tipo: opcionValida(TIPOS_DE_EVIDENCIA, primerValor(parametros.tipo)),
    estado: opcionValida(ESTADOS_DE_EVIDENCIA, primerValor(parametros.estado)),
    club: enteroPositivo(primerValor(parametros.club)),
    institucion: enteroPositivo(primerValor(parametros.institucion)),
    ...rangoOrdenado(fechaDeFiltro(parametros.desde), fechaDeFiltro(parametros.hasta)),
    pagina: enteroPositivo(primerValor(parametros.pagina)) ?? 1,
  };
}

export function rutaDeEvidencias(filtros: FiltrosEvidencias): string {
  return rutaConConsulta(RUTA_EVIDENCIAS, {
    tipo: filtros.tipo,
    estado: filtros.estado,
    institucion: filtros.institucion,
    club: filtros.club,
    desde: filtros.desde,
    hasta: filtros.hasta,
    pagina: paginaEnRuta(filtros.pagina),
  });
}

export function hayFiltrosDeEvidencias(filtros: FiltrosEvidencias): boolean {
  return Boolean(
    filtros.tipo ||
      filtros.estado ||
      filtros.club ||
      filtros.institucion ||
      filtros.desde ||
      filtros.hasta,
  );
}

export function rutaDeEvidenciasDeSesion(actividadId: number, aviso?: string): string {
  return rutaConConsulta(`${RUTA_EVIDENCIAS}/${actividadId}`, { aviso });
}

export function anclaDeEvidencia(evidenciaId: number): string {
  return `evidencia-${evidenciaId}`;
}

export function rutaDeArchivoDeEvidencia(
  actividadId: number,
  evidenciaId: number,
  descargar: boolean,
): string {
  return rutaConConsulta(`${RUTA_EVIDENCIAS}/${actividadId}/archivo/${evidenciaId}`, {
    descargar: descargar ? 1 : null,
  });
}

export const AVISOS_DE_ARCHIVO = [
  "archivo-sin-permiso",
  "archivo-faltante",
  "archivo-no-disponible",
  "archivo-eliminado",
  "archivo-sin-abrir",
] as const;

export type AvisoDeArchivo = (typeof AVISOS_DE_ARCHIVO)[number];

export const MENSAJES_DE_AVISO_DE_ARCHIVO: Record<AvisoDeArchivo, string> = {
  "archivo-sin-permiso":
    "Tu rol permite consultar los datos de la evidencia, pero no abrir ni descargar su archivo.",
  "archivo-faltante":
    "No encontramos el archivo de esta evidencia en el servidor. Avisa al administrador del sistema.",
  "archivo-no-disponible":
    "No pudimos abrir el archivo. Puede que se haya retirado o que una fotografía ya no tenga la autorización de uso de imagen vigente. Revisa el estado de la evidencia abajo.",
  "archivo-eliminado":
    "El archivo de esta fotografía se eliminó al anonimizar a un estudiante que aparecía en ella. La evidencia sigue registrada con sus datos.",
  "archivo-sin-abrir": "No pudimos abrir el archivo en este momento. Inténtalo de nuevo en unos minutos.",
};

const PROHIBIDO = 403;
const NO_ENCONTRADO = 404;
const CONFLICTO = 409;
const ELIMINADO = 410;

export function avisoDeArchivoSegunEstado(estado: number): AvisoDeArchivo {
  switch (estado) {
    case PROHIBIDO:
      return "archivo-sin-permiso";
    case NO_ENCONTRADO:
      return "archivo-faltante";
    case CONFLICTO:
      return "archivo-no-disponible";
    case ELIMINADO:
      return "archivo-eliminado";
    default:
      return "archivo-sin-abrir";
  }
}

export function mensajeDeAvisoDeArchivo(aviso: string | string[] | undefined): string | null {
  const clave = typeof aviso === "string" ? opcionValida(AVISOS_DE_ARCHIVO, aviso) : null;
  return clave ? MENSAJES_DE_AVISO_DE_ARCHIVO[clave] : null;
}
