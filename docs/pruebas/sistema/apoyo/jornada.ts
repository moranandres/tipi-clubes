import { spawnSync } from "node:child_process";
import { createRequire } from "node:module";
import { fileURLToPath } from "node:url";
import { carpetaDeEvidencias, prepararVariables } from "./corrida.ts";
import { ETIQUETAS, fichas, type Ficha, type Grupo } from "./fichas.ts";

const CARPETA_DEL_PROYECTO = fileURLToPath(new URL("..", import.meta.url));
const FECHA = /^\d{4}-\d{2}-\d{2}$/;
const IDENTIFICADOR = /^CU-\d{3}-EE-\d+-PP-\d+$/;
const ORDEN: Grupo[] = ["casos", "exclusivos", "contenedores", "nocturno", "produccion", "esperas"];
const GRUPOS_DE_LA_JORNADA: ReadonlySet<Grupo> = new Set(["casos", "exclusivos"]);
const TODAS_LAS_ETIQUETAS = Object.values(ETIQUETAS).filter((etiqueta) => etiqueta !== null);

function detener(mensaje: string): never {
  console.error(mensaje);
  process.exit(2);
}

function esGrupo(texto: string | undefined): texto is Grupo {
  return texto !== undefined && ORDEN.includes(texto as Grupo);
}

function deLaFecha(fecha: string): readonly Ficha[] {
  if (!FECHA.test(fecha)) {
    detener(`«${fecha}» no es una fecha con el formato AAAA-MM-DD.`);
  }
  const elegidas = fichas.filter((ficha) => ficha.fecha === fecha);
  if (elegidas.length === 0) {
    const fechas = [...new Set(fichas.map((ficha) => ficha.fecha))].sort().join(", ");
    detener(`El plan no tiene casos de Playwright el ${fecha}. Las jornadas son: ${fechas}.`);
  }
  return elegidas;
}

function deLosIdentificadores(identificadores: string[]): readonly Ficha[] {
  const desconocidos = identificadores.filter((id) => !fichas.some((ficha) => ficha.id === id));
  if (desconocidos.length > 0) {
    detener(`No hay guiones para ${desconocidos.join(", ")}.`);
  }
  return fichas.filter(({ id }) => identificadores.includes(id));
}

function reproducir(grupo: Grupo, elegidas: readonly Ficha[]): number {
  const cli = createRequire(import.meta.url).resolve("@playwright/test/cli");
  const patron = `(?:^|\\s)(?:${elegidas.map(({ id }) => id).join("|")})\\s`;
  const aLaVez = grupo === "esperas" ? ["--fully-parallel", `--workers=${elegidas.length}`] : [];
  console.log(`\n${grupo}: ${elegidas.length} ${elegidas.length === 1 ? "caso" : "casos"}`);
  const { status } = spawnSync(process.execPath, [cli, "test", "--grep", patron, ...aLaVez], {
    cwd: CARPETA_DEL_PROYECTO,
    stdio: "inherit",
  });
  return status ?? 1;
}

function reproducirGrupos(grupos: Grupo[], elegidas: readonly Ficha[]): number {
  let peor = 0;
  for (const grupo of grupos) {
    const delGrupo = elegidas.filter((ficha) => ficha.grupo === grupo);
    if (delGrupo.length > 0) {
      peor = Math.max(peor, reproducir(grupo, delGrupo));
    }
  }
  return peor;
}

function anunciarFaltantes(fecha: string, elegidas: readonly Ficha[]): void {
  const faltantes = elegidas.filter(({ grupo }) => !GRUPOS_DE_LA_JORNADA.has(grupo));
  if (faltantes.length === 0) {
    console.log(`\nLa jornada del ${fecha} no tiene más casos de Playwright.`);
    return;
  }
  console.log(`\nDe la jornada del ${fecha} faltan ${faltantes.length} casos. En esta misma terminal:`);
  console.log(`  $env:TIPI_EVIDENCIAS = '${carpetaDeEvidencias()}'`);
  for (const grupo of ORDEN) {
    const delGrupo = faltantes.filter((ficha) => ficha.grupo === grupo);
    if (delGrupo.length > 0) {
      console.log(`  npm run ${grupo} -- ${fecha}`);
      delGrupo.forEach(({ id, nombre }) => console.log(`      ${id} ${nombre}`));
    }
  }
  console.log("  Remove-Item Env:TIPI_EVIDENCIAS");
}

const [modo, ...pedido] = process.argv.slice(2);
prepararVariables();

if (modo === "jornada") {
  const [primero] = pedido;
  if (primero === undefined) {
    detener("Indique una fecha o una lista de casos: npm run jornada -- 2026-12-30");
  }
  const conIdentificadores = pedido.every((texto) => IDENTIFICADOR.test(texto));
  if (!conIdentificadores && pedido.length > 1) {
    detener("Indique una sola fecha o solo identificadores de casos.");
  }
  const elegidas = conIdentificadores ? deLosIdentificadores(pedido) : deLaFecha(primero);
  process.exitCode = reproducirGrupos(conIdentificadores ? ORDEN : ORDEN.filter((grupo) => GRUPOS_DE_LA_JORNADA.has(grupo)), elegidas);
  console.log(`\nEvidencias de esta corrida: ${carpetaDeEvidencias()}`);
  if (!conIdentificadores) {
    anunciarFaltantes(primero, elegidas);
  }
} else if (esGrupo(modo) && TODAS_LAS_ETIQUETAS.includes(ETIQUETAS[modo] ?? "")) {
  const [fecha] = pedido;
  const elegidas = (fecha === undefined ? fichas : deLaFecha(fecha)).filter(({ grupo }) => grupo === modo);
  if (elegidas.length === 0) {
    detener(`El ${fecha} no tiene casos de ${modo}.`);
  }
  process.exitCode = reproducir(modo, elegidas);
  console.log(`\nEvidencias de esta corrida: ${carpetaDeEvidencias()}`);
} else {
  detener("Modo desconocido. Use npm run jornada, esperas, contenedores, nocturno o produccion.");
}
