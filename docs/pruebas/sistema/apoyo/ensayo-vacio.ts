import { readFileSync } from "node:fs";
import { join } from "node:path";
import type { Caso } from "./caso.ts";
import { ejecutar, RAIZ_DEL_REPOSITORIO } from "./contenedores.ts";
import { carpetaDelEnsayo, exigirEnsayoLocal, type Ensayo } from "./ensayo.ts";

const GUION_DEL_ENSAYO = join(RAIZ_DEL_REPOSITORIO, "docs", "pruebas", "sistema", "preparar-ensayo.ps1");
const MEMORIA_DE_LOS_DOS_ENSAYOS = 6 * 1024 ** 3;

async function prepararVacio(e: Caso, modo: "montar" | "retirar"): Promise<void> {
  const { codigo, texto } = await ejecutar("powershell.exe", [
    "-NoProfile",
    "-NonInteractive",
    "-ExecutionPolicy",
    "Bypass",
    "-File",
    GUION_DEL_ENSAYO,
    modo,
    "-Vacio",
    "-Carpeta",
    carpetaDelEnsayo(),
    "-Proyecto",
    e.ensayo.proyecto,
    ...(modo === "montar" ? ["-Version", e.ensayo.version, "-Commit", e.ensayo.commit] : []),
  ]);
  if (codigo !== 0) {
    throw new Error(`preparar-ensayo.ps1 ${modo} -Vacio terminó con el código ${codigo}. ${texto.trim().split(/\r?\n/).at(-1) ?? ""}`);
  }
}

export async function montarEnsayoVacio(e: Caso): Promise<{ ensayo: Ensayo; carpeta: string }> {
  const { texto } = await ejecutar("docker", ["info", "--format", "{{.MemTotal}}"]);
  if (Number(texto.trim()) < MEMORIA_DE_LOS_DOS_ENSAYOS) {
    e.anotarHecho("Docker no tiene memoria para los dos ensayos: el principal se detiene y se inicia otra vez al final.");
    e.alTerminar("Iniciar otra vez el ensayo principal", () => e.contenedores.restablecer());
    await e.contenedores.detener("proxy", "web", "backend", "db", "correo");
  }
  e.alTerminar("Eliminar el ensayo vacío", () => prepararVacio(e, "retirar"));
  await prepararVacio(e, "montar");
  const carpeta = join(carpetaDelEnsayo(), "vacio");
  return { ensayo: exigirEnsayoLocal(JSON.parse(readFileSync(join(carpeta, "cuentas.json"), "utf8")) as Ensayo), carpeta };
}
