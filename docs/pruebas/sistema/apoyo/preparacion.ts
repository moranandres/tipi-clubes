import { leerEnsayo } from "./ensayo.ts";
import { horaDe } from "./fechas.ts";
import { iniciarCorrida } from "./corrida.ts";

const INICIO_DE_LA_PAUSA = "23:30:00";
const FIN_DE_LA_PAUSA = "00:30:00";

export default async function preparar(): Promise<void> {
  const ahora = horaDe(new Date());
  if (ahora >= INICIO_DE_LA_PAUSA || ahora < FIN_DE_LA_PAUSA) {
    throw new Error("Los guiones no se ejecutan entre las 23:30 y las 00:30 de Guayaquil, porque la fecha cambia durante la corrida.");
  }
  const ensayo = leerEnsayo();
  const respuesta = await fetch(new URL("/api/publico/estadisticas", ensayo.api)).catch(() => null);
  if (!respuesta?.ok) {
    throw new Error(`La API del ensayo no responde en ${ensayo.api}. Compruébelo con preparar-ensayo.ps1 estado.`);
  }
  iniciarCorrida(ensayo);
}
