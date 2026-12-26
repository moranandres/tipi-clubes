import { readFileSync } from "node:fs";

export interface PasoDeFicha {
  numero: number;
  texto: string;
  cuenta: string | null;
  metodo: string | null;
  ruta: string | null;
  http: number | null;
}

export interface Ficha {
  id: string;
  nombre: string;
  requerimientos: string[];
  componente: string;
  codigos: number[];
  exclusivo: boolean;
  esperaMinutos: number;
  pasos: PasoDeFicha[];
  resultadoEsperado: string[];
}

export const fichas: readonly Ficha[] = JSON.parse(
  readFileSync(new URL("../casos.json", import.meta.url), "utf8"),
) as Ficha[];

export function fichaDe(id: string): Ficha {
  const ficha = fichas.find((candidata) => candidata.id === id);
  if (!ficha) {
    throw new Error(`El caso ${id} no está en casos.json.`);
  }
  return ficha;
}

export function idDeTitulo(titulo: string): string {
  return titulo.split(" ", 1)[0] ?? titulo;
}
