import { FILTROS_DE_AUDITORIA_VACIOS, rutaDeAuditoria } from "./filtros-auditoria";
import { paginaEnRuta, rutaConConsulta } from "./parametros";

export const RUTA_RESPALDOS = "/portal/respaldos";
export const RESPALDOS_POR_PAGINA = 20;
export const HORAS_MAXIMAS_SIN_RESPALDO = 26;
export const SEGUNDOS_ENTRE_REFRESCOS = 5;
export const MINUTOS_MAXIMOS_DE_REFRESCO = 15;
export const VARIABLE_HABILITADO = "RESPALDO_HABILITADO";
export const VARIABLE_CLAVE = "RESPALDO_CLAVE";

const MILISEGUNDOS_POR_HORA = 60 * 60 * 1000;
const UNIDADES_DE_TAMANO = ["KB", "MB", "GB", "TB"] as const;
const CRON_DIARIO = /^0 ([0-5]?\d) ([01]?\d|2[0-3]) \* \* [*?]$/;
const ZONA = "America/Guayaquil";

export const ESTADOS_DE_RESPALDO = ["EN_CURSO", "COMPLETADO", "FALLIDO", "ELIMINADO"] as const;
export type EstadoDeRespaldo = (typeof ESTADOS_DE_RESPALDO)[number];
export type OrigenDeRespaldo = "PROGRAMADO" | "MANUAL";
export type ResultadoDeVerificacion = "CORRECTA" | "FALLIDA";

export const NOMBRES_DE_ESTADO_DE_RESPALDO: Record<EstadoDeRespaldo, string> = {
  EN_CURSO: "En curso",
  COMPLETADO: "Completado",
  FALLIDO: "Fallido",
  ELIMINADO: "Eliminado por retención",
};

export const PUNTOS_DE_ESTADO_DE_RESPALDO: Record<EstadoDeRespaldo, string> = {
  EN_CURSO: "bg-acento",
  COMPLETADO: "bg-exito",
  FALLIDO: "bg-error",
  ELIMINADO: "bg-tenue",
};

export const NOMBRES_DE_VERIFICACION: Record<ResultadoDeVerificacion | "SIN_VERIFICAR", string> = {
  CORRECTA: "Correcta",
  FALLIDA: "Fallida",
  SIN_VERIFICAR: "Sin verificar",
};

export const PUNTOS_DE_VERIFICACION: Record<ResultadoDeVerificacion | "SIN_VERIFICAR", string> = {
  CORRECTA: "bg-exito",
  FALLIDA: "bg-error",
  SIN_VERIFICAR: "bg-tenue",
};

export const EXPLICACION_DE_VERIFICACION =
  "Descifra el respaldo completo y comprueba que nada cambió desde que se generó.";
export const EXPLICACION_DE_HUELLA =
  "Sirve para saber con qué clave se cifró cada respaldo; no es la clave.";

export type RespaldoParaReglas = {
  id?: number;
  estado?: EstadoDeRespaldo;
  inicio?: string;
  fin?: string;
  verificacion?: ResultadoDeVerificacion;
};

export type EstadoParaReglas = {
  habilitado?: boolean;
  claveConfigurada?: boolean;
  hayEnCurso?: boolean;
  hayVerificacionEnCurso?: boolean;
  ultimoCompletado?: RespaldoParaReglas;
  ultimoFallido?: RespaldoParaReglas;
};

export type Salud = "sano" | "atencion" | "deshabilitado" | "sin-respaldos";

export type MotivoDeAtencion =
  | { tipo: "fallo-reciente"; momento: string }
  | { tipo: "antiguo"; momento: string }
  | { tipo: "verificacion-fallida"; momento: string };

export type Diagnostico = {
  salud: Salud;
  motivos: MotivoDeAtencion[];
  variablesFaltantes: string[];
  falloMasReciente: boolean;
};

export const NOMBRES_DE_SALUD: Record<Salud, string> = {
  sano: "Sanos",
  atencion: "Requieren atención",
  deshabilitado: "Deshabilitados",
  "sin-respaldos": "Sin respaldos todavía",
};

export const PUNTOS_DE_SALUD: Record<Salud, string> = {
  sano: "bg-exito",
  atencion: "bg-error",
  deshabilitado: "bg-aviso",
  "sin-respaldos": "bg-tenue",
};

function instante(texto?: string): number | null {
  if (!texto) {
    return null;
  }
  const valor = Date.parse(texto);
  return Number.isNaN(valor) ? null : valor;
}

export function variablesFaltantes(estado: EstadoParaReglas): string[] {
  const faltantes: string[] = [];
  if (!estado.habilitado) {
    faltantes.push(VARIABLE_HABILITADO);
  }
  if (!estado.claveConfigurada) {
    faltantes.push(VARIABLE_CLAVE);
  }
  return faltantes;
}

export function diagnosticar(estado: EstadoParaReglas, ahora: number): Diagnostico {
  const completado = estado.ultimoCompletado;
  const fallido = estado.ultimoFallido;
  const inicioCompletado = instante(completado?.inicio);
  const inicioFallido = instante(fallido?.inicio);
  const falloMasReciente =
    inicioFallido !== null && (inicioCompletado === null || inicioFallido > inicioCompletado);
  const faltantes = variablesFaltantes(estado);

  if (faltantes.length > 0) {
    return { salud: "deshabilitado", motivos: [], variablesFaltantes: faltantes, falloMasReciente };
  }

  const motivos: MotivoDeAtencion[] = [];
  if (falloMasReciente && fallido?.inicio) {
    motivos.push({ tipo: "fallo-reciente", momento: fallido.fin ?? fallido.inicio });
  }
  if (completado?.verificacion === "FALLIDA" && completado.inicio) {
    motivos.push({ tipo: "verificacion-fallida", momento: completado.inicio });
  }
  if (
    inicioCompletado !== null &&
    completado?.inicio &&
    ahora - inicioCompletado > HORAS_MAXIMAS_SIN_RESPALDO * MILISEGUNDOS_POR_HORA
  ) {
    motivos.push({ tipo: "antiguo", momento: completado.inicio });
  }

  if (motivos.length > 0) {
    return { salud: "atencion", motivos, variablesFaltantes: [], falloMasReciente };
  }
  if (inicioCompletado === null) {
    return { salud: "sin-respaldos", motivos: [], variablesFaltantes: [], falloMasReciente };
  }
  return { salud: "sano", motivos: [], variablesFaltantes: [], falloMasReciente };
}

const FORMATO_DIA = new Intl.DateTimeFormat("es-EC", {
  day: "numeric",
  month: "short",
  timeZone: ZONA,
});

const FORMATO_DIA_CON_ANIO = new Intl.DateTimeFormat("es-EC", {
  day: "numeric",
  month: "short",
  year: "numeric",
  timeZone: ZONA,
});

const FORMATO_HORA = new Intl.DateTimeFormat("es-EC", {
  hour: "2-digit",
  minute: "2-digit",
  hourCycle: "h23",
  timeZone: ZONA,
});

const FORMATO_ANIO = new Intl.DateTimeFormat("es-EC", { year: "numeric", timeZone: ZONA });

function sinPunto(texto: string): string {
  return texto.replace(/\.(?=\s|$)/g, "");
}

export function diaYHora(texto: string | undefined, ahora: number): string {
  const valor = instante(texto);
  if (valor === null) {
    return "";
  }
  const fecha = new Date(valor);
  const mismoAnio = FORMATO_ANIO.format(fecha) === FORMATO_ANIO.format(new Date(ahora));
  const dia = sinPunto((mismoAnio ? FORMATO_DIA : FORMATO_DIA_CON_ANIO).format(fecha));
  return `${dia} a las ${FORMATO_HORA.format(fecha)}`;
}

export function textoDeMotivo(motivo: MotivoDeAtencion, ahora: number): string {
  const cuando = diaYHora(motivo.momento, ahora);
  if (motivo.tipo === "fallo-reciente") {
    return `El último respaldo falló el ${cuando}.`;
  }
  if (motivo.tipo === "verificacion-fallida") {
    return `La verificación del último respaldo completado, del ${cuando}, falló.`;
  }
  return `El último respaldo completado es del ${cuando}: tiene más de ${HORAS_MAXIMAS_SIN_RESPALDO} horas.`;
}

export function textoDeVariables(faltantes: string[]): string {
  const habilitado = faltantes.includes(VARIABLE_HABILITADO);
  const clave = faltantes.includes(VARIABLE_CLAVE);
  if (habilitado && clave) {
    return `Para activarlos hay que definir ${VARIABLE_HABILITADO}=true y una clave válida en ${VARIABLE_CLAVE} en la configuración del servidor.`;
  }
  if (habilitado) {
    return `Para activarlos hay que definir ${VARIABLE_HABILITADO}=true en la configuración del servidor.`;
  }
  return `Falta la clave de cifrado: ${VARIABLE_CLAVE} no está definida o no es una clave válida en la configuración del servidor.`;
}

const FORMATO_TAMANO = new Intl.NumberFormat("es-EC", { maximumFractionDigits: 1 });

export function tamanoLegible(bytes?: number | null): string {
  if (typeof bytes !== "number" || !Number.isFinite(bytes) || bytes < 0) {
    return "";
  }
  if (bytes < 1024) {
    return `${FORMATO_TAMANO.format(bytes)} B`;
  }
  let valor = bytes / 1024;
  let unidad = 0;
  while (valor >= 1024 && unidad < UNIDADES_DE_TAMANO.length - 1) {
    valor /= 1024;
    unidad += 1;
  }
  return `${FORMATO_TAMANO.format(valor)} ${UNIDADES_DE_TAMANO[unidad]}`;
}

export function duracionLegible(inicio?: string, fin?: string): string {
  const desde = instante(inicio);
  const hasta = instante(fin);
  if (desde === null || hasta === null || hasta < desde) {
    return "";
  }
  const segundos = Math.max(0, Math.round((hasta - desde) / 1000));
  if (segundos < 60) {
    return segundos === 0 ? "menos de 1 s" : `${segundos} s`;
  }
  const minutos = Math.floor(segundos / 60);
  if (minutos < 60) {
    const resto = segundos % 60;
    return resto > 0 ? `${minutos} min ${resto} s` : `${minutos} min`;
  }
  const horas = Math.floor(minutos / 60);
  const restoMinutos = minutos % 60;
  return restoMinutos > 0 ? `${horas} h ${restoMinutos} min` : `${horas} h`;
}

export function textoDeCron(cron?: string): string {
  const limpio = (cron ?? "").trim().replace(/\s+/g, " ");
  const partes = limpio.match(CRON_DIARIO);
  if (!partes) {
    return limpio;
  }
  const minuto = partes[1].padStart(2, "0");
  const hora = partes[2].padStart(2, "0");
  return `Todos los días a las ${hora}:${minuto}`;
}

export function textoDeRetencion(dias?: number, protegidos?: number): string {
  const tiempo = dias === 1 ? "1 día" : `${dias ?? 0} días`;
  const ultimos = protegidos === 1 ? "el último completado" : `los ${protegidos ?? 0} últimos completados`;
  return `Se conservan ${tiempo} y siempre ${ultimos}`;
}

export function textoDeArchivos(cantidad?: number | null): string {
  if (typeof cantidad !== "number") {
    return "";
  }
  return cantidad === 1 ? "1 archivo" : `${new Intl.NumberFormat("es-EC").format(cantidad)} archivos`;
}

export function textoDeOrigen(origen?: OrigenDeRespaldo, solicitadoPor?: string): string {
  if (origen === "MANUAL") {
    return solicitadoPor ? `Manual, por ${solicitadoPor}` : "Manual";
  }
  return "Programado";
}

export function claveDeVerificacion(
  verificacion?: ResultadoDeVerificacion,
): ResultadoDeVerificacion | "SIN_VERIFICAR" {
  return verificacion ?? "SIN_VERIFICAR";
}

export function sePuedeVerificar(estado?: EstadoDeRespaldo): boolean {
  return estado === "COMPLETADO";
}

export function rutaDeRespaldos(pagina: number): string {
  return rutaConConsulta(RUTA_RESPALDOS, { pagina: paginaEnRuta(pagina) });
}

export function rutaDeRespaldo(id: number): string {
  return `${RUTA_RESPALDOS}/${id}`;
}

export function rutaDeAuditoriaDeRespaldo(id: number): string {
  return rutaConConsulta("/portal/auditoria", { entidad: "RESPALDO", registro: id });
}

const ACCIONES_DE_AVISO_DE_CERTIFICADO: Partial<Record<TipoDeAviso, string>> = {
  CERTIFICADO_ALTERADO: "CERTIFICADO_HUELLA_ALTERADA",
  CERTIFICADO_SIN_ARCHIVO: "CERTIFICADO_ARCHIVO_NO_DISPONIBLE",
};

export function rutaDeAuditoriaDeCertificado(id: number, tipo?: TipoDeAviso): string {
  return rutaDeAuditoria({
    ...FILTROS_DE_AUDITORIA_VACIOS,
    entidad: "CERTIFICADO",
    accion: tipo ? (ACCIONES_DE_AVISO_DE_CERTIFICADO[tipo] ?? null) : null,
    registro: id,
  });
}

export const AVISOS_DE_CORREO_RECIENTES = 10;
export const VARIABLE_AVISOS = "TIPI_CORREO_AVISOS";

export type TipoDeAviso =
  | "RESPALDO_FALLIDO"
  | "VERIFICACION_FALLIDA"
  | "SIN_RESPALDO_RECIENTE"
  | "PRUEBA"
  | "CERTIFICADO_ALTERADO"
  | "CERTIFICADO_SIN_ARCHIVO";
export type EstadoDeAviso = "ENVIADO" | "FALLIDO" | "OMITIDO" | "SIN_DESTINATARIOS";
export type SeguridadDeCorreo = "STARTTLS" | "TLS" | "NINGUNO";

export const NOMBRES_DE_TIPO_DE_AVISO: Record<TipoDeAviso, string> = {
  RESPALDO_FALLIDO: "Respaldo fallido",
  VERIFICACION_FALLIDA: "Verificación fallida",
  SIN_RESPALDO_RECIENTE: `Sin respaldo en ${HORAS_MAXIMAS_SIN_RESPALDO} horas`,
  PRUEBA: "Correo de prueba",
  CERTIFICADO_ALTERADO: "Certificado alterado",
  CERTIFICADO_SIN_ARCHIVO: "Certificado sin PDF",
};

export const NOMBRES_DE_ESTADO_DE_AVISO: Record<EstadoDeAviso, string> = {
  ENVIADO: "Enviado",
  FALLIDO: "Falló",
  OMITIDO: "Omitido",
  SIN_DESTINATARIOS: "Sin destinatarios",
};

export const PUNTOS_DE_ESTADO_DE_AVISO: Record<EstadoDeAviso, string> = {
  ENVIADO: "bg-exito",
  FALLIDO: "bg-error",
  OMITIDO: "bg-tenue",
  SIN_DESTINATARIOS: "bg-aviso",
};

export const NOMBRES_DE_SEGURIDAD: Record<SeguridadDeCorreo, string> = {
  STARTTLS: "STARTTLS obligatorio",
  TLS: "TLS directo",
  NINGUNO: "Sin cifrado",
};

export type AvisoParaReglas = {
  tipo?: TipoDeAviso;
  estado?: EstadoDeAviso;
  destinatarios?: number;
  enviados?: number;
  mensajeError?: string;
  fecha?: string;
};

export type EstadoDeCorreoParaReglas = {
  seguridad?: SeguridadDeCorreo;
  destinatarios?: number;
  direccionesDeEjemplo?: number;
  ultimoAviso?: AvisoParaReglas;
  ultimaPrueba?: AvisoParaReglas;
};

export type SaludDeCorreo = "listo" | "atencion" | "sin-destinatarios";

export type DiagnosticoDeCorreo = {
  salud: SaludDeCorreo;
  titulo: string;
  motivos: string[];
};

export const PUNTOS_DE_SALUD_DE_CORREO: Record<SaludDeCorreo, string> = {
  listo: "bg-exito",
  atencion: "bg-aviso",
  "sin-destinatarios": "bg-error",
};

function cantidad(valor: number | undefined, singular: string, plural: string): string {
  const total = valor ?? 0;
  return `${new Intl.NumberFormat("es-EC").format(total)} ${total === 1 ? singular : plural}`;
}

export function textoDeDestinatarios(total?: number): string {
  if (!total) {
    return "Nadie recibe los avisos";
  }
  return `Se avisa a ${cantidad(total, "persona", "personas")}`;
}

export function detalleDeDestinatarios(administradores?: number, adicionales?: number): string {
  const partes = [cantidad(administradores, "administrador activo", "administradores activos")];
  if (adicionales) {
    partes.push(`${cantidad(adicionales, "dirección", "direcciones")} de ${VARIABLE_AVISOS}`);
  }
  return partes.join(" y ");
}

export function textoDeEnvios(aviso: AvisoParaReglas): string {
  const destinatarios = aviso.destinatarios ?? 0;
  const enviados = aviso.enviados ?? 0;
  if (aviso.estado === "SIN_DESTINATARIOS" || destinatarios === 0) {
    return "Sin destinatarios";
  }
  if (aviso.estado === "OMITIDO") {
    return "No se envió";
  }
  if (enviados === destinatarios) {
    return destinatarios === 1 ? "A 1 persona" : `A las ${destinatarios} personas`;
  }
  return `A ${enviados} de ${destinatarios} ${destinatarios === 1 ? "persona" : "personas"}`;
}

function masReciente(a?: AvisoParaReglas, b?: AvisoParaReglas): AvisoParaReglas | undefined {
  const fechaA = instante(a?.fecha);
  const fechaB = instante(b?.fecha);
  if (fechaA === null) {
    return fechaB === null ? undefined : b;
  }
  if (fechaB === null) {
    return a;
  }
  return fechaA >= fechaB ? a : b;
}

export function diagnosticarCorreo(estado: EstadoDeCorreoParaReglas): DiagnosticoDeCorreo {
  if (!estado.destinatarios) {
    return {
      salud: "sin-destinatarios",
      titulo: "Nadie recibirá los avisos por correo",
      motivos: [
        `No hay administradores activos ni direcciones en ${VARIABLE_AVISOS}. Los avisos se registran, pero no se envían.`,
      ],
    };
  }
  const motivos: string[] = [];
  const ultimo = masReciente(estado.ultimoAviso, estado.ultimaPrueba);
  if (ultimo?.estado === "FALLIDO") {
    motivos.push(
      ultimo.tipo === "PRUEBA"
        ? "La última prueba de correo falló. Revisa el mensaje más abajo y la configuración SMTP del servidor."
        : "El último aviso no se pudo enviar. Revisa el mensaje más abajo y la configuración SMTP del servidor.",
    );
  }
  if (estado.direccionesDeEjemplo) {
    motivos.push(
      `${cantidad(estado.direccionesDeEjemplo, "dirección usa", "direcciones usan")} un dominio de ejemplo y no ${
        estado.direccionesDeEjemplo === 1 ? "recibirá" : "recibirán"
      } los avisos. Actualiza el correo de esas cuentas.`,
    );
  }
  if (estado.seguridad === "NINGUNO") {
    motivos.push("El correo sale sin cifrado. Solo es aceptable en desarrollo, con Mailpit.");
  }
  if (motivos.length > 0) {
    return { salud: "atencion", titulo: "Los avisos por correo necesitan atención", motivos };
  }
  return { salud: "listo", titulo: "Los avisos por correo están activos", motivos: [] };
}
