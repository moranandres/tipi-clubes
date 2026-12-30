import { mkdirSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { test } from "@playwright/test";
import { ADJUNTO_DE_EVIDENCIA, CARPETA_DE_CASOS, Caso } from "../apoyo/caso.ts";
import { carpetaDeEvidencias } from "../apoyo/corrida.ts";
import type { Persona } from "../apoyo/ensayo.ts";
import { fichas, type Ficha } from "../apoyo/fichas.ts";
import { Navegadores } from "../apoyo/portal/navegadores.ts";

export interface PasoDeDefecto {
  cuenta: Persona | "nadia" | "propia";
  texto: string;
}

const MINUTO = 60_000;

const prueba = test.extend<object, { navegadores: Navegadores }>({
  navegadores: [
    async ({}, use) => {
      const navegadores = new Navegadores();
      await use(navegadores);
      await navegadores.cerrar();
    },
    { scope: "worker" },
  ],
});

function fichaDelDefecto(id: string, nombre: string, pasos: PasoDeDefecto[]): Ficha {
  return {
    id,
    nombre,
    requerimientos: [],
    componente: "",
    codigos: [],
    modo: "portal",
    herramienta: "Playwright",
    fecha: "",
    grupo: "casos",
    exclusivo: false,
    esperaMinutos: 0,
    pasos: pasos.map((paso, indice) => ({ ...paso, numero: indice + 1, metodo: null, ruta: null, http: null })),
    resultadoEsperado: [],
  };
}

export function defecto(id: string, nombre: string, pasos: PasoDeDefecto[], guion: (e: Caso) => Promise<void>, minutos = 3): void {
  const numero = Number(/^BUG-(\d{3})/.exec(id)?.[1]);
  const ficha = fichaDelDefecto(id, nombre, pasos);

  prueba(`${id} ${nombre}`, async ({ navegadores }, informacion) => {
    informacion.setTimeout(minutos * MINUTO);
    const e = await Caso.abrir(ficha, navegadores.abrir, fichas.length + numero);
    let fallo: Error | undefined;
    try {
      let causa: unknown;
      try {
        await guion(e);
      } catch (error) {
        causa = error ?? new Error("El guion se detuvo.");
      }
      e.concluir(causa);
    } catch (error) {
      fallo = error as Error;
    }
    await e.cerrar(informacion).catch((error: Error) => {
      fallo ??= error;
    });
    const evidencia = informacion.attachments.find(({ name }) => name === ADJUNTO_DE_EVIDENCIA)?.body;
    const carpeta = join(carpetaDeEvidencias(), CARPETA_DE_CASOS);
    mkdirSync(carpeta, { recursive: true });
    writeFileSync(
      join(carpeta, `${id}.json`),
      `${JSON.stringify({ ...JSON.parse(evidencia?.toString("utf8") ?? "{}"), resultado: fallo ? "Fallido" : "Aprobado", fallo: fallo?.message ?? "" }, null, 2)}\n`,
    );
    if (fallo) {
      throw fallo;
    }
  });
}
