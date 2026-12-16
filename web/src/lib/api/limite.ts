const SEGUNDOS_POR_MINUTO = 60;

export const DEMASIADAS_SOLICITUDES = 429;

export function minutosDeEspera(respuesta: Response): number {
  const segundos = Number.parseInt(respuesta.headers.get("Retry-After") ?? "", 10);
  if (!Number.isFinite(segundos) || segundos <= 0) {
    return 1;
  }
  return Math.max(1, Math.ceil(segundos / SEGUNDOS_POR_MINUTO));
}

export function textoDeMinutos(minutos: number): string {
  return minutos === 1 ? "1 minuto" : `${minutos} minutos`;
}
