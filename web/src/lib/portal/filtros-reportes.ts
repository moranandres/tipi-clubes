import {
  ESTADOS_DE_CERTIFICADO,
  PLURALES_DE_ESTADO_DE_CERTIFICADO,
  TIPOS_DE_CERTIFICADO,
  type EstadoCertificado,
  type TipoCertificado,
} from "./filtros-certificados";
import { leerFiltrosDePeriodo, type FiltrosDePeriodo } from "./filtros-seguimiento";
import { opcionValida, rutaConConsulta, type ParametrosDeBusqueda } from "./parametros";
import { esFechaValida } from "./tiempo";
import { idDe } from "./validacion";

export const REPORTES = ["seguimiento", "asistencia", "matricula", "certificados"] as const;
export const FORMATOS_DE_REPORTE = ["PDF", "XLSX"] as const;
export const ESTADOS_DE_INSCRIPCION = ["ACTIVA", "RETIRADA", "TRASLADADA", "FINALIZADA"] as const;
export const AVISOS_DE_REPORTE = ["filtros-invalidos", "sin-permiso", "no-encontrado", "no-disponible"] as const;

export type Reporte = (typeof REPORTES)[number];
export type FormatoReporte = (typeof FORMATOS_DE_REPORTE)[number];
export type EstadoInscripcion = (typeof ESTADOS_DE_INSCRIPCION)[number];
export type AvisoDeReporte = (typeof AVISOS_DE_REPORTE)[number];

export type FiltrosCompartidos = {
  periodo: number | null;
  institucion: number | null;
  desde: string | null;
  hasta: string | null;
};

export type SolicitudDeReporte = FiltrosCompartidos & {
  formato: FormatoReporte;
  club: number | null;
  estadoDeInscripcion: EstadoInscripcion | null;
  tipo: TipoCertificado | null;
  estadoDeCertificado: EstadoCertificado | null;
};

export type LecturaDeSolicitud =
  | { valida: true; solicitud: SolicitudDeReporte }
  | { valida: false; filtros: FiltrosCompartidos };

export const RUTA_REPORTES = "/portal/reportes";
export const FORMATO_POR_DEFECTO: FormatoReporte = "PDF";
export const PARAMETRO_DE_DESCARGA = "descargar";
export const AVISO_FILTROS_INVALIDOS: AvisoDeReporte = "filtros-invalidos";

export const TITULOS_DE_REPORTE: Record<Reporte, string> = {
  seguimiento: "Seguimiento de actividades",
  asistencia: "Asistencia",
  matricula: "Matrícula y cupos",
  certificados: "Certificados",
};

export const NOMBRES_DE_FORMATO: Record<FormatoReporte, string> = {
  PDF: "PDF",
  XLSX: "Hoja de cálculo (.xlsx)",
};

export const OPCIONES_DE_FORMATO = FORMATOS_DE_REPORTE.map((formato) => ({
  valor: formato,
  texto: NOMBRES_DE_FORMATO[formato],
}));

export const PLURALES_DE_ESTADO_DE_INSCRIPCION: Record<EstadoInscripcion, string> = {
  ACTIVA: "Activas",
  RETIRADA: "Retiradas",
  TRASLADADA: "Trasladadas",
  FINALIZADA: "Finalizadas",
};

export const OPCIONES_DE_ESTADO_DE_INSCRIPCION = ESTADOS_DE_INSCRIPCION.map((estado) => ({
  valor: estado,
  texto: PLURALES_DE_ESTADO_DE_INSCRIPCION[estado],
}));

export const OPCIONES_DE_ESTADO_DE_CERTIFICADO = ESTADOS_DE_CERTIFICADO.map((estado) => ({
  valor: estado,
  texto: PLURALES_DE_ESTADO_DE_CERTIFICADO[estado],
}));

export const MENSAJES_DE_AVISO: Record<AvisoDeReporte, string> = {
  "filtros-invalidos":
    "Los filtros de la descarga no son válidos. Revisa el período, la institución, el club y que la fecha final no sea anterior a la inicial.",
  "sin-permiso": "No tienes permiso para ese club o institución. Elige uno dentro de tu alcance.",
  "no-encontrado": "No encontramos el club o el período elegido. Puede que se haya eliminado; vuelve a elegirlo.",
  "no-disponible": "El servidor no pudo generar el reporte. Intenta de nuevo en unos minutos.",
};

const SOLICITUD_INCORRECTA = 400;
const PROHIBIDO = 403;
const NO_ENCONTRADO = 404;

export function avisoSegunEstado(estado: number): AvisoDeReporte {
  if (estado === SOLICITUD_INCORRECTA) {
    return "filtros-invalidos";
  }
  if (estado === PROHIBIDO) {
    return "sin-permiso";
  }
  return estado === NO_ENCONTRADO ? "no-encontrado" : "no-disponible";
}

export function leerFiltrosCompartidos(parametros: ParametrosDeBusqueda): FiltrosCompartidos {
  const { periodo, institucion, desde, hasta } = leerFiltrosDePeriodo(parametros);
  return { periodo, institucion, desde, hasta };
}

export function comoFiltrosDePeriodo(filtros: FiltrosCompartidos): FiltrosDePeriodo {
  return { ...filtros, q: "", pagina: 1 };
}

export function leerAviso(parametros: ParametrosDeBusqueda): { aviso: AvisoDeReporte | null; reporte: Reporte | null } {
  const aviso = typeof parametros.aviso === "string" ? opcionValida(AVISOS_DE_REPORTE, parametros.aviso) : null;
  const reporte = typeof parametros.reporte === "string" ? opcionValida(REPORTES, parametros.reporte) : null;
  return { aviso, reporte: aviso ? reporte : null };
}

export function idDeTarjeta(reporte: Reporte): string {
  return `reporte-${reporte}`;
}

export function rutaDeDescarga(reporte: Reporte): string {
  return `${RUTA_REPORTES}/${reporte}/descarga`;
}

export function rutaDeReportes(filtros: FiltrosCompartidos, aviso?: AvisoDeReporte, reporte?: Reporte): string {
  const ruta = rutaConConsulta(RUTA_REPORTES, {
    periodo: filtros.periodo,
    institucion: filtros.institucion,
    desde: filtros.desde,
    hasta: filtros.hasta,
    reporte: aviso ? reporte : null,
    aviso,
  });
  return aviso && reporte ? `${ruta}#${idDeTarjeta(reporte)}` : ruta;
}

type Campo<T> = { valido: true; valor: T | null } | { valido: false };

const VACIO = { valido: true, valor: null } as const;
const INVALIDO = { valido: false } as const;

function campoDeId(texto: string | null): Campo<number> {
  if (!texto) {
    return VACIO;
  }
  const id = idDe(texto);
  return id ? { valido: true, valor: id } : INVALIDO;
}

function campoDeFecha(texto: string | null): Campo<string> {
  if (!texto) {
    return VACIO;
  }
  return esFechaValida(texto) ? { valido: true, valor: texto } : INVALIDO;
}

function campoDeOpcion<T extends string>(opciones: readonly T[], texto: string | null): Campo<T> {
  if (!texto) {
    return VACIO;
  }
  const valor = opcionValida(opciones, texto);
  return valor ? { valido: true, valor } : INVALIDO;
}

function valorDe<T>(campo: Campo<T>): T | null {
  return campo.valido ? campo.valor : null;
}

export function leerSolicitudDeReporte(reporte: Reporte, consulta: URLSearchParams): LecturaDeSolicitud {
  const texto = (clave: string) => consulta.get(clave)?.trim() || null;
  const periodo = campoDeId(texto("periodo"));
  const institucion = campoDeId(texto("institucion"));
  const desde = campoDeFecha(texto("desde"));
  const hasta = campoDeFecha(texto("hasta"));
  const club = campoDeId(texto("club"));
  const formato = campoDeOpcion(FORMATOS_DE_REPORTE, texto("formato"));
  const estadoDeInscripcion =
    reporte === "matricula" ? campoDeOpcion(ESTADOS_DE_INSCRIPCION, texto("estado")) : VACIO;
  const tipo = reporte === "certificados" ? campoDeOpcion(TIPOS_DE_CERTIFICADO, texto("tipo")) : VACIO;
  const estadoDeCertificado =
    reporte === "certificados" ? campoDeOpcion(ESTADOS_DE_CERTIFICADO, texto("estado")) : VACIO;

  const filtros: FiltrosCompartidos = {
    periodo: valorDe(periodo),
    institucion: valorDe(institucion),
    desde: valorDe(desde),
    hasta: valorDe(hasta),
  };
  const campos = [periodo, institucion, desde, hasta, club, formato, estadoDeInscripcion, tipo, estadoDeCertificado];
  const formatoElegido = valorDe(formato);
  const rangoInvertido = Boolean(filtros.desde && filtros.hasta && filtros.hasta < filtros.desde);

  if (campos.some((campo) => !campo.valido) || !formatoElegido || rangoInvertido) {
    return { valida: false, filtros: rangoInvertido ? { ...filtros, desde: null, hasta: null } : filtros };
  }

  return {
    valida: true,
    solicitud: {
      ...filtros,
      formato: formatoElegido,
      club: valorDe(club),
      estadoDeInscripcion: valorDe(club) ? valorDe(estadoDeInscripcion) : null,
      tipo: valorDe(tipo),
      estadoDeCertificado: valorDe(estadoDeCertificado),
    },
  };
}
