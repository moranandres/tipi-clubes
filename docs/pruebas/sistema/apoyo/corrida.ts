import { existsSync, linkSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { homedir } from "node:os";
import { isAbsolute, join, relative, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { carpetaDelEnsayo, type Ensayo } from "./ensayo.ts";
import { enGuayaquil, fechaDe, horaDe } from "./fechas.ts";

export interface Corrida {
  numero: number;
  codigo: string;
  montado: string;
  version: string;
  commit: string;
  inicio: string;
}

const PRIMERA_RED_DE_PRUEBAS = [198, 18] as const;
const REDES_DE_PRUEBAS = 512;
const REDES_POR_BLOQUE = 256;
const DIRECCIONES_POR_RED = 254;
const SALTO_POR_CORRIDA = 300;
const RAIZ_DEL_REPOSITORIO = fileURLToPath(new URL("../../../../", import.meta.url));

export function prepararVariables(carpeta = "pp"): void {
  if (!process.env["TIPI_EVIDENCIAS"]) {
    const ahora = new Date();
    const sello = `${fechaDe(ahora)}_${horaDe(ahora).replaceAll(":", "-")}`;
    process.env["TIPI_EVIDENCIAS"] = join(homedir(), "Documents", "TIPI-evidencias-abet", carpeta, sello);
  }
}

export function carpetaDeEvidencias(): string {
  const carpeta = process.env["TIPI_EVIDENCIAS"];
  if (!carpeta) {
    throw new Error("Falta la variable TIPI_EVIDENCIAS con la carpeta de las evidencias.");
  }
  const completa = resolve(carpeta);
  const desdeElRepositorio = relative(RAIZ_DEL_REPOSITORIO, completa);
  if (!desdeElRepositorio.startsWith("..") && !isAbsolute(desdeElRepositorio)) {
    throw new Error("La carpeta de las evidencias debe quedar fuera del repositorio.");
  }
  return completa;
}

function siguienteNumero(): number {
  const carpeta = join(carpetaDelEnsayo(), "corridas");
  mkdirSync(carpeta, { recursive: true });
  let numero = Math.max(0, ...readdirSync(carpeta).map(Number).filter(Number.isInteger)) + 1;
  for (;;) {
    try {
      writeFileSync(join(carpeta, String(numero)), "", { flag: "wx" });
      return numero;
    } catch (error) {
      if ((error as NodeJS.ErrnoException).code !== "EEXIST") {
        throw error;
      }
      numero += 1;
    }
  }
}

export function leerCorrida(): Corrida {
  return JSON.parse(readFileSync(join(carpetaDeEvidencias(), "corrida.json"), "utf8")) as Corrida;
}

export function iniciarCorrida(ensayo: Ensayo): Corrida {
  const carpeta = carpetaDeEvidencias();
  const archivo = join(carpeta, "corrida.json");
  mkdirSync(carpeta, { recursive: true });
  if (!existsSync(archivo)) {
    const numero = siguienteNumero();
    const nueva: Corrida = {
      numero,
      codigo: String(numero).padStart(3, "0"),
      montado: ensayo.montado,
      version: ensayo.version,
      commit: ensayo.commit,
      inicio: enGuayaquil(new Date()),
    };
    const temporal = join(carpeta, `corrida-${process.pid}.tmp`);
    writeFileSync(temporal, `${JSON.stringify(nueva, null, 2)}\n`);
    try {
      linkSync(temporal, archivo);
    } catch (error) {
      if ((error as NodeJS.ErrnoException).code !== "EEXIST") {
        throw error;
      }
    } finally {
      rmSync(temporal, { force: true });
    }
  }
  const corrida = leerCorrida();
  if (corrida.montado !== ensayo.montado) {
    throw new Error(`La carpeta ${carpeta} tiene evidencias de otro montaje del ensayo. Indique una carpeta nueva en TIPI_EVIDENCIAS.`);
  }
  return corrida;
}

export function direccionDelCaso(posicion: number, corrida: Corrida): string {
  const total = REDES_DE_PRUEBAS * DIRECCIONES_POR_RED;
  const indice = (posicion + (corrida.numero - 1) * SALTO_POR_CORRIDA) % total;
  const red = Math.floor(indice / DIRECCIONES_POR_RED);
  const [primero, segundo] = PRIMERA_RED_DE_PRUEBAS;
  return [primero, segundo + Math.floor(red / REDES_POR_BLOQUE), red % REDES_POR_BLOQUE, (indice % DIRECCIONES_POR_RED) + 1].join(".");
}

export function direccionDeOtroEquipo(corrida: Corrida): string {
  return direccionDelCaso(SALTO_POR_CORRIDA - 1, corrida);
}

export function sufijoConLetras(codigo: string): string {
  const letras = [...codigo].map((cifra) => String.fromCharCode("a".charCodeAt(0) + Number(cifra))).join("");
  return letras.charAt(0).toUpperCase() + letras.slice(1);
}
