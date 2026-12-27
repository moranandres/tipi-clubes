import { existsSync, readFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

export type Persona =
  | "marina"
  | "tomas"
  | "elena"
  | "oscar"
  | "lucia"
  | "ismael"
  | "ivan"
  | "diego"
  | "admin";

export interface CuentaDelEnsayo {
  usuario: string;
  clave: string;
  rol: string;
}

export interface Ensayo {
  version: string;
  commit: string;
  api: string;
  portal: string;
  buzon: string;
  base: string;
  proyecto: string;
  periodo: string;
  montado: string;
  cuentas: Record<Persona, CuentaDelEnsayo>;
}

const EQUIPOS_LOCALES = new Set(["localhost", "127.0.0.1"]);

export function carpetaDelEnsayo(): string {
  return process.env["TIPI_ENSAYO"] ?? join(tmpdir(), "tipi-ensayo");
}

function exigirDireccionLocal(nombre: string, direccion: string): void {
  if (!URL.canParse(direccion) || !EQUIPOS_LOCALES.has(new URL(direccion).hostname)) {
    throw new Error(
      `Los guiones solo se ejecutan contra un ensayo de este equipo, y ${nombre} es «${direccion}». Se admiten localhost y 127.0.0.1.`,
    );
  }
}

export function exigirEnsayoLocal(ensayo: Ensayo): Ensayo {
  exigirDireccionLocal("la API", ensayo.api);
  exigirDireccionLocal("el portal", ensayo.portal);
  exigirDireccionLocal("el buzón de pruebas", ensayo.buzon);
  return ensayo;
}

export function leerEnsayo(): Ensayo {
  const archivo = join(carpetaDelEnsayo(), "cuentas.json");
  if (!existsSync(archivo)) {
    throw new Error(
      `No existe ${archivo}. Monte el ensayo con preparar-ensayo.ps1 montar o indique su carpeta en TIPI_ENSAYO.`,
    );
  }
  return exigirEnsayoLocal(JSON.parse(readFileSync(archivo, "utf8")) as Ensayo);
}
