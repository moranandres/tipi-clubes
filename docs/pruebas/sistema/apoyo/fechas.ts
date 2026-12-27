const ZONA = "America/Guayaquil";
const DESFASE = "-05:00";
const DIA_EN_MILISEGUNDOS = 86_400_000;
const VIERNES = 5;
const MESES_CORTOS = ["ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic"];

export const INICIO_DE_LA_PAUSA = "23:30:00";
export const FIN_DE_LA_PAUSA = "00:30:00";

const formatoDeFecha = new Intl.DateTimeFormat("en-CA", {
  timeZone: ZONA,
  year: "numeric",
  month: "2-digit",
  day: "2-digit",
});

const formatoDeHora = new Intl.DateTimeFormat("en-GB", {
  timeZone: ZONA,
  hour: "2-digit",
  minute: "2-digit",
  second: "2-digit",
  hourCycle: "h23",
});

export function fechaDe(instante: Date): string {
  return formatoDeFecha.format(instante);
}

export function hoy(): string {
  return fechaDe(new Date());
}

export function sumarDias(fecha: string, dias: number): string {
  return new Date(Date.parse(`${fecha}T00:00:00Z`) + dias * DIA_EN_MILISEGUNDOS).toISOString().slice(0, 10);
}

export function dentroDe(dias: number): string {
  return sumarDias(hoy(), dias);
}

export function ayer(): string {
  return dentroDe(-1);
}

export function proximoViernes(): string {
  const diaDeHoy = new Date(`${hoy()}T00:00:00Z`).getUTCDay();
  return dentroDe((VIERNES - diaDeHoy + 7) % 7 || 7);
}

export function anioDeHoy(): number {
  return Number(hoy().slice(0, 4));
}

export function enTexto(fecha: string): string {
  const [anio, mes, dia] = fecha.split("-");
  return `${dia}/${mes}/${anio}`;
}

export function fechaCorta(fecha: string): string {
  const [anio, mes, dia] = fecha.split("-").map(Number) as [number, number, number];
  return `${dia} ${MESES_CORTOS[mes - 1]} ${anio}`;
}

export function horaDe(instante: Date): string {
  return formatoDeHora.format(instante);
}

export function enGuayaquil(instante: Date): string {
  const milesimas = String(instante.getUTCMilliseconds()).padStart(3, "0");
  return `${fechaDe(instante)}T${horaDe(instante)}.${milesimas}${DESFASE}`;
}
