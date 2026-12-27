import { readFileSync } from "node:fs";

export type Grupo = "casos" | "exclusivos" | "esperas" | "contenedores" | "nocturno" | "produccion";

export interface PasoDeFicha {
  numero: number;
  texto: string;
  cuenta: string | null;
  metodo: string | null;
  ruta: string | null;
  http: number | null;
  httpPortal?: number;
}

export interface Ficha {
  id: string;
  nombre: string;
  requerimientos: string[];
  componente: string;
  codigos: number[];
  modo: "api" | "portal" | "herramienta";
  herramienta: string;
  fecha: string;
  grupo: Grupo;
  exclusivo: boolean;
  esperaMinutos: number;
  pasos: PasoDeFicha[];
  resultadoEsperado: string[];
}

export const ETIQUETAS: Record<Grupo, string | null> = {
  casos: null,
  exclusivos: "@exclusivo",
  esperas: "@espera",
  contenedores: "@contenedores",
  nocturno: "@nocturno",
  produccion: "@produccion",
};

export const GRUPOS_EN_SOLITARIO: ReadonlySet<Grupo> = new Set(["exclusivos", "contenedores", "nocturno"]);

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

export function etiquetasDe(ficha: Ficha): string[] {
  const delGrupo = ETIQUETAS[ficha.grupo];
  return [`@${ficha.componente}`, `@dia-${ficha.fecha}`, ...(delGrupo ? [delGrupo] : [])];
}
