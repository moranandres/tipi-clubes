import { request } from "@playwright/test";
import { leerEnsayo } from "./ensayo.ts";
import { FIN_DE_LA_PAUSA, horaDe, INICIO_DE_LA_PAUSA } from "./fechas.ts";
import { iniciarCorrida } from "./corrida.ts";

const PLAZO = 20_000;

async function codigoDe(direccion: string): Promise<number | null> {
  const contexto = await request.newContext({ ignoreHTTPSErrors: true });
  try {
    return (await contexto.get(direccion, { maxRedirects: 0, timeout: PLAZO })).status();
  } catch {
    return null;
  } finally {
    await contexto.dispose();
  }
}

export default async function preparar(): Promise<void> {
  const ahora = horaDe(new Date());
  if (ahora >= INICIO_DE_LA_PAUSA || ahora < FIN_DE_LA_PAUSA) {
    throw new Error("Los guiones no se ejecutan entre las 23:30 y las 00:30 de Guayaquil, porque la fecha cambia durante la corrida.");
  }
  const ensayo = leerEnsayo();
  const servicios: [nombre: string, direccion: string, codigo: number][] = [
    ["La API", `${ensayo.api}/api/auth/me`, 401],
    ["El portal", `${ensayo.portal}/login`, 200],
    ["El buzón de pruebas", `${ensayo.buzon}/api/v1/info`, 200],
  ];
  const codigos = await Promise.all(servicios.map(([, direccion]) => codigoDe(direccion)));
  servicios.forEach(([nombre, direccion, esperado], indice) => {
    if (codigos[indice] !== esperado) {
      throw new Error(
        `${nombre} del ensayo no responde como se espera en ${direccion}. Compruébelo con preparar-ensayo.ps1 estado y, si quedó un contenedor detenido, use preparar-ensayo.ps1 restablecer.`,
      );
    }
  });
  iniciarCorrida(ensayo);
}
