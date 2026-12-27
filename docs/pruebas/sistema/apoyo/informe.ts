import { existsSync, mkdirSync, readdirSync, readFileSync, renameSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import type { FullConfig, FullResult, Reporter, Suite, TestCase, TestError, TestResult } from "@playwright/test/reporter";
import { ADJUNTO_DE_EVIDENCIA, CARPETA_DE_CASOS, type Evidencia } from "./caso.ts";
import { carpetaDeEvidencias } from "./corrida.ts";
import { carpetaDelEnsayo } from "./ensayo.ts";
import { enGuayaquil, horaDe, INICIO_DE_LA_PAUSA } from "./fechas.ts";
import { fichaDe, GRUPOS_EN_SOLITARIO, idDeTitulo } from "./fichas.ts";
import { limpiarTexto } from "./reserva.ts";

type Resultado = "Aprobado" | "Fallido" | "Pendiente";

type EvidenciaConResultado = Partial<Evidencia> & {
  id: string;
  resultado: Resultado;
  fallo: string;
  duracionSegundos: number;
};

const SEPARADOR = ";";
const MARCA_UTF8 = "\ufeff";
const MINUTO = 60_000;
const MARGEN_DE_LAS_ESPERAS = 3;

function celda(valor: unknown): string {
  const texto = String(valor ?? "").replace(/\s+/g, " ").trim();
  return /[;"]/.test(texto) ? `"${texto.replaceAll('"', '""')}"` : texto;
}

function escribirTabla(archivo: string, filas: unknown[][]): void {
  const temporal = `${archivo}.${process.pid}.tmp`;
  writeFileSync(temporal, MARCA_UTF8 + filas.map((fila) => fila.map(celda).join(SEPARADOR)).join("\r\n") + "\r\n");
  renameSync(temporal, archivo);
}

function enSegundos(duracion: number): string {
  return duracion.toFixed(1).replace(".", ",");
}

function sigueActivo(proceso: number): boolean {
  try {
    process.kill(proceso, 0);
    return true;
  } catch (error) {
    return (error as NodeJS.ErrnoException).code === "EPERM";
  }
}

export default class Informe implements Reporter {
  private carpeta = "";
  private marca = "";
  private total = 0;
  private hechos = 0;
  private detenido = false;

  printsToStdio(): boolean {
    return true;
  }

  onBegin(configuracion: FullConfig, suite: Suite): void {
    const seleccion = suite.allTests();
    this.total = seleccion.length;
    try {
      this.carpeta = carpetaDeEvidencias();
      this.exigirCasosNuevos(seleccion);
      this.exigirHora(seleccion, configuracion.workers > 1);
      this.exigirTurno(seleccion);
    } catch (error) {
      console.error((error as Error).message);
      process.exit(2);
    }
    console.log(`Casos seleccionados: ${this.total}. Evidencias en ${this.carpeta}`);
  }

  onError(error: TestError): void {
    this.detenido = true;
    console.error(limpiarTexto(error.message ?? String(error.value)));
  }

  onTestEnd(prueba: TestCase, resultado: TestResult): void {
    this.hechos += 1;
    const ficha = fichaDe(idDeTitulo(prueba.title));
    const aprobado = resultado.status === "passed";
    const adjunto = resultado.attachments.find(({ name }) => name === ADJUNTO_DE_EVIDENCIA)?.body;
    const fallo = resultado.errors.map(({ message, value }) => limpiarTexto(message ?? value ?? "").replace(/^Error: /, "")).join(" | ");
    const minima = {
      id: ficha.id,
      nombre: ficha.nombre,
      requerimientos: ficha.requerimientos,
      componente: ficha.componente,
      inicio: enGuayaquil(resultado.startTime),
      codigosEsperados: ficha.pasos.flatMap(({ http }) => http ?? []).join(", "),
      codigosObtenidos: "sin respuesta",
      esperado: ficha.resultadoEsperado,
    };
    const completa = adjunto ? (JSON.parse(adjunto.toString("utf8")) as Evidencia) : undefined;
    const pendiente = aprobado ? (completa?.pendiente ?? null) : null;
    const evidencia: EvidenciaConResultado = {
      ...(completa ?? minima),
      pendiente,
      resultado: !aprobado ? "Fallido" : pendiente === null ? "Aprobado" : "Pendiente",
      fallo: aprobado ? "" : fallo || `La prueba terminó con el estado ${resultado.status}.`,
      duracionSegundos: Math.round(resultado.duration / 100) / 10,
    };
    const destino = join(this.carpeta, CARPETA_DE_CASOS);
    mkdirSync(destino, { recursive: true });
    writeFileSync(join(destino, `${ficha.id}.json`), `${JSON.stringify(evidencia, null, 2)}\n`);
    console.log(`${String(this.hechos).padStart(3)}/${this.total} ${evidencia.resultado} ${ficha.id} ${ficha.nombre} (${enSegundos(evidencia.duracionSegundos)} s)`);
    if (evidencia.resultado !== "Aprobado") {
      console.log(`        ${pendiente ?? evidencia.fallo}`);
    }
  }

  onEnd(resultado: FullResult): void {
    if (this.marca) {
      rmSync(this.marca, { force: true });
    }
    if (this.hechos === 0) {
      console.log(this.detenido ? "No se ejecutó ningún caso." : "La selección no tiene casos.");
      return;
    }
    this.escribirInforme();
    console.log(`Duración de este comando: ${enSegundos(resultado.duration / 1000)} s`);
  }

  private exigirCasosNuevos(seleccion: TestCase[]): void {
    const repetidos = seleccion
      .map(({ title }) => idDeTitulo(title))
      .filter((id) => existsSync(join(this.carpeta, CARPETA_DE_CASOS, `${id}.json`)));
    if (repetidos.length > 0) {
      throw new Error(
        `La carpeta ${this.carpeta} ya tiene la evidencia de ${repetidos.length} de los casos elegidos, como ${repetidos[0]}. Indique otra carpeta en TIPI_EVIDENCIAS.`,
      );
    }
  }

  private exigirHora(seleccion: TestCase[], aLaVez: boolean): void {
    const esperas = seleccion.map(({ title }) => fichaDe(idDeTitulo(title)).esperaMinutos);
    const minutos = aLaVez ? Math.max(0, ...esperas) : esperas.reduce((suma, espera) => suma + espera, 0);
    if (minutos === 0) {
      return;
    }
    const ahora = new Date();
    const final = horaDe(new Date(ahora.getTime() + (minutos + MARGEN_DE_LAS_ESPERAS) * MINUTO));
    if (final >= INICIO_DE_LA_PAUSA || final < horaDe(ahora)) {
      throw new Error(`Las esperas de esta selección suman ${minutos} minutos y terminarían después de las 23:30. Ejecútelas más temprano.`);
    }
  }

  private exigirTurno(seleccion: TestCase[]): void {
    const carpeta = join(carpetaDelEnsayo(), "en-curso");
    if (!existsSync(carpetaDelEnsayo())) {
      return;
    }
    mkdirSync(carpeta, { recursive: true });
    const exclusivos = seleccion.some(({ title }) => GRUPOS_EN_SOLITARIO.has(fichaDe(idDeTitulo(title)).grupo));
    this.marca = join(carpeta, `${process.pid}${exclusivos ? "-exclusivos" : ""}`);
    writeFileSync(this.marca, "");
    const otras = readdirSync(carpeta).filter((nombre) => {
      const proceso = Number.parseInt(nombre, 10);
      if (proceso === process.pid) {
        return false;
      }
      if (sigueActivo(proceso)) {
        return true;
      }
      rmSync(join(carpeta, nombre), { force: true });
      return false;
    });
    if (otras.length > 0 && (exclusivos || otras.some((nombre) => nombre.endsWith("-exclusivos")))) {
      rmSync(this.marca, { force: true });
      throw new Error("Los casos exclusivos no se ejecutan junto a otros. Espere a que termine la otra corrida del ensayo y repita el comando.");
    }
  }

  private escribirInforme(): void {
    const destino = join(this.carpeta, CARPETA_DE_CASOS);
    const evidencias = readdirSync(destino)
      .filter((nombre) => nombre.endsWith(".json"))
      .sort()
      .map((nombre) => JSON.parse(readFileSync(join(destino, nombre), "utf8")) as EvidenciaConResultado);
    escribirTabla(join(this.carpeta, "resultados.csv"), [
      ["id", "nombre", "requerimientos", "componente", "resultado", "código esperado", "código obtenido", "detalle del fallo", "motivo del pendiente", "duración (s)", "inicio", "evidencia"],
      ...evidencias.map((evidencia) => [
        evidencia.id,
        evidencia.nombre,
        evidencia.requerimientos?.join(", "),
        evidencia.componente,
        evidencia.resultado,
        evidencia.codigosEsperados,
        evidencia.codigosObtenidos,
        evidencia.fallo,
        evidencia.pendiente,
        enSegundos(evidencia.duracionSegundos),
        evidencia.inicio,
        `${CARPETA_DE_CASOS}/${evidencia.id}.json`,
      ]),
    ]);
    const componentes = [...new Set(evidencias.map(({ componente }) => componente ?? ""))].sort();
    const resumir = (nombre: string, grupo: EvidenciaConResultado[]) => {
      const contar = (buscado: Resultado) => grupo.filter(({ resultado }) => resultado === buscado).length;
      const duracion = grupo.reduce((suma, { duracionSegundos }) => suma + duracionSegundos, 0);
      return [nombre, grupo.length, contar("Aprobado"), contar("Fallido"), contar("Pendiente"), enSegundos(duracion)];
    };
    const resumen = [
      ...componentes.map((nombre) => resumir(nombre, evidencias.filter(({ componente }) => componente === nombre))),
      resumir("Total", evidencias),
    ];
    escribirTabla(join(this.carpeta, "resumen.csv"), [["componente", "casos", "aprobados", "fallidos", "pendientes", "duración (s)"], ...resumen]);
    console.log(`\nInforme de la corrida, con ${evidencias.length} casos: ${join(this.carpeta, "resultados.csv")}`);
    for (const [nombre, casos, aprobados, fallidos, pendientes] of resumen) {
      console.log(`  ${String(nombre).padEnd(7)} ${String(casos).padStart(4)} casos  ${String(aprobados).padStart(4)} aprobados  ${String(fallidos).padStart(4)} fallidos  ${String(pendientes).padStart(4)} pendientes`);
    }
  }
}
