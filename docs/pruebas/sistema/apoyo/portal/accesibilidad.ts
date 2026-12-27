import AxeBuilder from "@axe-core/playwright";
import type { Caso } from "../caso.ts";
import { unaLinea, type Ventana } from "./ventana.ts";

export type Tema = "light" | "dark";
type Informe = Awaited<ReturnType<AxeBuilder["analyze"]>>;
type Nodo = Informe["violations"][number]["nodes"][number];

export interface PantallaRevisada {
  pantalla: string;
  tema: Tema;
  informe: Informe;
}

export interface TextoSinDecidir {
  texto: string;
  selector: string;
  motivo: string;
  tema: string;
  pantallas: string[];
  captura: string;
}

export const NOMBRES_DE_TEMA: Record<Tema, string> = { light: "claro", dark: "oscuro" };
const TEMAS: Tema[] = ["light", "dark"];
const IMPACTOS_GRAVES = new Set(["critical", "serious"]);
const REGLAS_DE_NOMBRE = new Set([
  "aria-command-name",
  "aria-input-field-name",
  "aria-toggle-field-name",
  "button-name",
  "image-alt",
  "input-button-name",
  "input-image-alt",
  "label",
  "role-img-alt",
  "select-name",
  "svg-img-alt",
]);
const ALTO_MAXIMO = 12_000;
const REGLA_DE_CONTRASTE = "color-contrast";

async function cambiarTema(v: Ventana, tema: Tema): Promise<void> {
  await v.pagina.emulateMedia({ colorScheme: tema });
  await v.pagina.waitForFunction((esperado) => document.documentElement.dataset["theme"] === esperado, tema);
  await v.quieta();
}

async function altoDelContenido(v: Ventana): Promise<number> {
  return v.pagina.evaluate(() =>
    Math.max(document.documentElement.scrollHeight, ...Array.from(document.querySelectorAll("nav"), (barra) => barra.scrollHeight + barra.getBoundingClientRect().top)),
  );
}

export async function revisarEnLosDosTemas(
  v: Ventana,
  pantalla: string,
  soloContraste: boolean,
  alRevisar: (revisada: PantallaRevisada) => Promise<void>,
): Promise<void> {
  const ventana = v.pagina.viewportSize() ?? { width: 1280, height: 800 };
  await v.pagina.setViewportSize({ width: ventana.width, height: Math.min(Math.max(ventana.height, Math.ceil(await altoDelContenido(v))), ALTO_MAXIMO) });
  try {
    for (const tema of TEMAS) {
      await cambiarTema(v, tema);
      const revision = new AxeBuilder({ page: v.pagina });
      const informe = await (soloContraste ? revision.withRules([REGLA_DE_CONTRASTE]) : revision).analyze();
      if (tema === "dark") {
        await v.capturar(`${pantalla} en el tema oscuro`);
      }
      await alRevisar({ pantalla, tema, informe });
    }
  } finally {
    await cambiarTema(v, "light");
    await v.pagina.setViewportSize(ventana);
  }
}

function selectorDe(nodo: Nodo): string {
  return nodo.target.flat().join(" ");
}

export function infraccionesGraves({ pantalla, tema, informe }: PantallaRevisada): string[] {
  return informe.violations
    .filter(({ impact }) => IMPACTOS_GRAVES.has(impact ?? ""))
    .flatMap(({ id, impact, nodes }) => nodes.map((nodo) => `${pantalla}, tema ${NOMBRES_DE_TEMA[tema]}: ${id} (${impact}) en ${selectorDe(nodo)}`));
}

export function nombresAccesibles({ pantalla, tema, informe }: PantallaRevisada): { revisados: number; sinNombre: string[] } {
  const deNombre = (reglas: Informe["violations"]) => reglas.filter(({ id }) => REGLAS_DE_NOMBRE.has(id));
  const pendientes = [...deNombre(informe.violations), ...deNombre(informe.incomplete)];
  const sinNombre = pendientes.flatMap(({ id, nodes }) => nodes.map((nodo) => `${pantalla}, tema ${NOMBRES_DE_TEMA[tema]}: ${id} en ${selectorDe(nodo)}`));
  const conNombre = deNombre(informe.passes).reduce((suma, { nodes }) => suma + nodes.length, 0);
  return { revisados: conNombre + sinNombre.length, sinNombre };
}

function contrastesDe(reglas: Informe["violations"]): { razon: number; exigida: string; nodo: Nodo }[] {
  return reglas
    .filter(({ id }) => id === REGLA_DE_CONTRASTE)
    .flatMap(({ nodes }) =>
      nodes.flatMap((nodo) =>
        nodo.any.map(({ data }) => ({ razon: Number(data?.contrastRatio ?? 0), exigida: String(data?.expectedContrastRatio ?? ""), nodo })),
      ),
    );
}

export function contrasteInsuficiente({ pantalla, tema, informe }: PantallaRevisada): string[] {
  return contrastesDe(informe.violations).map(
    ({ razon, exigida, nodo }) => `${pantalla}, tema ${NOMBRES_DE_TEMA[tema]}: ${razon}:1 en lugar de ${exigida} en ${selectorDe(nodo)}`,
  );
}

export function contrasteMasBajo({ pantalla, tema, informe }: PantallaRevisada) {
  const medidos = contrastesDe([...informe.passes, ...informe.violations]).filter(({ razon }) => razon > 0);
  const menor = medidos.toSorted((uno, otro) => uno.razon - otro.razon)[0];
  return {
    pantalla,
    tema: NOMBRES_DE_TEMA[tema],
    textosMedidos: medidos.length,
    contrasteMasBajo: menor?.razon ?? null,
    exigido: menor?.exigida ?? null,
    selector: menor ? selectorDe(menor.nodo) : null,
  };
}

export class SinDecidir {
  readonly textos = new Map<string, TextoSinDecidir>();

  constructor(private readonly e: Caso) {}

  async anotar(v: Ventana, { pantalla, tema, informe }: PantallaRevisada): Promise<void> {
    const nodos = informe.incomplete.filter(({ id }) => id === REGLA_DE_CONTRASTE).flatMap(({ nodes }) => nodes);
    if (nodos.length === 0) {
      return;
    }
    for (const nodo of nodos) {
      const selector = selectorDe(nodo);
      const elemento = v.pagina.locator(selector).first();
      const texto = unaLinea(await elemento.innerText().catch(() => "")) || nodo.html.slice(0, 120);
      const clave = JSON.stringify([texto, tema, unaLinea(nodo.any.map(({ data }) => String(data?.fgColor ?? "")).join(" "))]);
      const conocido = this.textos.get(clave);
      if (conocido) {
        if (!conocido.pantallas.includes(pantalla)) {
          conocido.pantallas.push(pantalla);
        }
        continue;
      }
      const captura = `sin-decidir-${String(this.textos.size + 1).padStart(2, "0")}.png`;
      const imagen = await elemento.screenshot({ animations: "disabled", timeout: 5_000 }).catch(() => v.pagina.screenshot());
      this.e.guardarArchivo(captura, imagen);
      this.textos.set(clave, {
        texto,
        selector,
        motivo: unaLinea(nodo.any.map(({ message }) => message).join(" ")),
        tema: NOMBRES_DE_TEMA[tema],
        pantallas: [pantalla],
        captura,
      });
    }
  }
}
