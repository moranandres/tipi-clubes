import { spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, readdirSync, renameSync, rmSync, statSync, writeFileSync } from 'node:fs';
import { dirname, join, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const VERSION = '1.2026.10';
const SUMA_ESPERADA = '71972b58fe9208a78bbed614c806042b8404ca5f24022581d986bd9a1cc9463e';
const NOMBRE_JAR = `plantuml-${VERSION}.jar`;
const ORIGEN = `https://repo.maven.apache.org/maven2/net/sourceforge/plantuml/plantuml/${VERSION}/${NOMBRE_JAR}`;
const RESOLUCION_PNG = 200;
const LADO_MAXIMO_PNG = 16384;
const ARCHIVO_DE_ESTILO = 'estilo.puml';
const SENALES_DE_ERROR = ['An error has occured', 'An error has occurred', 'Syntax Error', 'PlantUML has crashed', 'Dot executable'];
const USO = 'Uso: node herramientas/diagramas/generar.mjs --comprobar | --salida <carpeta>';

const carpetaDeLaHerramienta = dirname(fileURLToPath(import.meta.url));
const raiz = resolve(carpetaDeLaHerramienta, '..', '..');
const carpetaDeDiagramas = join(raiz, 'docs', 'diagramas');
const carpetaDelJar = join(carpetaDeLaHerramienta, 'cache');
const jar = join(carpetaDelJar, NOMBRE_JAR);

function terminar(mensaje) {
  console.error(mensaje);
  process.exit(1);
}

function leerArgumentos(argumentos) {
  if (argumentos.length === 1 && argumentos[0] === '--comprobar') {
    return { salida: null };
  }
  if (argumentos.length === 2 && argumentos[0] === '--salida' && !argumentos[1].startsWith('--')) {
    return { salida: resolve(argumentos[1]) };
  }
  return terminar(USO);
}

function sumaDe(contenido) {
  return createHash('sha256').update(contenido).digest('hex');
}

function exigirSuma(contenido, procedencia) {
  const suma = sumaDe(contenido);
  if (suma !== SUMA_ESPERADA) {
    terminar(
      `${procedencia} no es el PlantUML esperado y no se usará.\n` +
        `  SHA-256 esperado: ${SUMA_ESPERADA}\n  SHA-256 obtenido: ${suma}`
    );
  }
}

async function asegurarJar() {
  if (existsSync(jar)) {
    exigirSuma(readFileSync(jar), relative(raiz, jar));
    return;
  }
  console.log(`Descargando ${ORIGEN}`);
  let contenido;
  try {
    const respuesta = await fetch(ORIGEN);
    if (!respuesta.ok) {
      terminar(`La descarga de PlantUML respondió ${respuesta.status}.`);
    }
    contenido = Buffer.from(await respuesta.arrayBuffer());
  } catch (error) {
    terminar(`No se pudo descargar PlantUML: ${error.message}`);
  }
  exigirSuma(contenido, 'El archivo descargado');
  mkdirSync(carpetaDelJar, { recursive: true });
  const parcial = `${jar}.${process.pid}.parcial`;
  writeFileSync(parcial, contenido);
  renameSync(parcial, jar);
}

function buscarDiagramas() {
  if (!existsSync(carpetaDeDiagramas)) {
    terminar(`No existe la carpeta ${relative(raiz, carpetaDeDiagramas)}.`);
  }
  const nombres = readdirSync(carpetaDeDiagramas)
    .filter(nombre => nombre.endsWith('.puml') && nombre !== ARCHIVO_DE_ESTILO)
    .sort();
  if (nombres.length === 0) {
    terminar('No hay diagramas .puml en docs/diagramas.');
  }
  return nombres;
}

function rutaDeJava() {
  const carpeta = process.env.JAVA_HOME;
  if (carpeta) {
    const candidata = join(carpeta, 'bin', process.platform === 'win32' ? 'java.exe' : 'java');
    if (existsSync(candidata)) {
      return candidata;
    }
  }
  return 'java';
}

function ejecutarPlantUml(opciones, nombres) {
  const resultado = spawnSync(
    rutaDeJava(),
    [
      '-Djava.awt.headless=true',
      `-DPLANTUML_LIMIT_SIZE=${LADO_MAXIMO_PNG}`,
      '-jar',
      jar,
      '-charset',
      'UTF-8',
      ...opciones,
      ...nombres.map(nombre => join(carpetaDeDiagramas, nombre)),
    ],
    { cwd: carpetaDeDiagramas, encoding: 'utf8' }
  );
  if (resultado.error) {
    terminar(`No se pudo ejecutar Java: ${resultado.error.message}. Hace falta Java 17 o posterior.`);
  }
  return { codigo: resultado.status, mensajes: `${resultado.stdout}${resultado.stderr}`.trim() };
}

function comprobar(nombres) {
  const { codigo, mensajes } = ejecutarPlantUml(['-checkonly'], nombres);
  if (codigo === 0) {
    return;
  }
  const conError = nombres.filter(nombre => ejecutarPlantUml(['-checkonly'], [nombre]).codigo !== 0);
  terminar(`Diagramas con errores: ${conError.join(', ') || 'sin identificar'}\n${mensajes}`);
}

function exportar(nombres, salida, formato, opciones) {
  const { codigo, mensajes } = ejecutarPlantUml([`-t${formato}`, ...opciones, '-o', salida], nombres);
  if (codigo !== 0) {
    terminar(`PlantUML terminó con código ${codigo} al exportar ${formato.toUpperCase()}.\n${mensajes}`);
  }
}

function comprobarImagenes(nombres, salida) {
  const problemas = [];
  for (const nombre of nombres) {
    const base = nombre.slice(0, -'.puml'.length);
    for (const formato of ['svg', 'png']) {
      const imagen = join(salida, `${base}.${formato}`);
      if (!existsSync(imagen) || statSync(imagen).size === 0) {
        problemas.push(`${nombre}: no se generó ${base}.${formato}`);
      }
    }
    const vectorial = join(salida, `${base}.svg`);
    if (existsSync(vectorial)) {
      const contenido = readFileSync(vectorial, 'utf8');
      if (SENALES_DE_ERROR.some(senal => contenido.includes(senal))) {
        problemas.push(`${nombre}: PlantUML dibujó un mensaje de error en lugar del diagrama`);
      }
    }
  }
  if (problemas.length > 0) {
    terminar(problemas.join('\n'));
  }
}

const { salida } = leerArgumentos(process.argv.slice(2));
const nombres = buscarDiagramas();
await asegurarJar();
comprobar(nombres);
console.log(`${nombres.length} diagramas sin errores de sintaxis`);

if (salida !== null) {
  mkdirSync(salida, { recursive: true });
  for (const nombre of nombres) {
    const base = nombre.slice(0, -'.puml'.length);
    rmSync(join(salida, `${base}.svg`), { force: true });
    rmSync(join(salida, `${base}.png`), { force: true });
  }
  exportar(nombres, salida, 'svg', []);
  exportar(nombres, salida, 'png', [`-Sdpi=${RESOLUCION_PNG}`]);
  comprobarImagenes(nombres, salida);
  console.log(`${nombres.length} diagramas exportados en SVG y PNG a ${salida}`);
}
