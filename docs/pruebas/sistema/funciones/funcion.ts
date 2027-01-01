import { mkdirSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { test } from "@playwright/test";
import { ADJUNTO_DE_EVIDENCIA, CARPETA_DE_CASOS, Caso } from "../apoyo/caso.ts";
import { carpetaDeEvidencias } from "../apoyo/corrida.ts";
import type { Persona } from "../apoyo/ensayo.ts";
import { fichas, type Ficha } from "../apoyo/fichas.ts";
import { Navegadores } from "../apoyo/portal/navegadores.ts";

export interface PasoDeFuncion {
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

function fichaDeLaFuncion(id: string, nombre: string, pasos: PasoDeFuncion[]): Ficha {
  return {
    id,
    nombre,
    requerimientos: [id.replace(/-N\d{2}$/, "")],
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

export function funcion(id: string, nombre: string, pasos: PasoDeFuncion[], guion: (e: Caso) => Promise<void>, minutos = 3): void {
  const numero = Number(/-N(\d{2})$/.exec(id)?.[1]);
  const ficha = fichaDeLaFuncion(id, nombre, pasos);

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
