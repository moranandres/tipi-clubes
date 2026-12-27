import type { Locator, Page, Route } from "@playwright/test";
import type { Caso } from "../caso.ts";
import { esperarUnMomento } from "../contenedores.ts";
import { lista, type Mano } from "./mano.ts";

type Papel = Parameters<Page["getByRole"]>[0];

export interface Descarga {
  nombre: string;
  contenido: Buffer;
}

const PLAZO = 15_000;
const PLAZO_DE_LA_DESCARGA = 60_000;
const PAUSA = 100;
const PLAZO_DE_LAS_ANIMACIONES = 3_000;
const TIEMPO_PARA_LEER_UN_AVISO = 1_000;
const CAMPOS_CON_CLAVE = 'input[type="password"], input[autocomplete$="password"], input[name*="clave" i], input[name*="password" i]';
const COLOR_DE_TAPADO = "#1f2937";

export function unaLinea(texto: string): string {
  return texto.replace(/\s+/g, " ").trim();
}

export class Ventana {
  constructor(
    readonly pagina: Page,
    readonly mano: Mano,
    readonly cuenta: string,
    private readonly caso: Caso,
  ) {}

  get contenido(): Locator {
    return this.pagina.getByRole("main");
  }

  get menu(): Locator {
    return this.pagina.getByRole("navigation", { name: "Secciones del portal" }).filter({ visible: true });
  }

  boton(nombre: string, dentro: Locator | Page = this.pagina): Locator {
    return dentro.getByRole("button", { name: nombre, exact: true });
  }

  enlace(nombre: string, dentro: Locator | Page = this.pagina): Locator {
    return dentro.getByRole("link", { name: nombre, exact: true });
  }

  campo(etiqueta: string | RegExp, dentro: Locator | Page = this.pagina): Locator {
    return dentro.getByLabel(etiqueta, { exact: true }).filter({ visible: true });
  }

  fila(...textos: string[]): Locator {
    return textos.reduce((filas, texto) => filas.filter({ hasText: texto }), this.pagina.getByRole("row"));
  }

  elemento(papel: Papel, texto: string, dentro: Locator | Page = this.contenido): Locator {
    return dentro.getByRole(papel).filter({ hasText: texto }).filter({ visible: true });
  }

  opcion(nombre: string, dentro: Locator | Page = this.contenido): Locator {
    return dentro.getByRole("radio", { name: nombre, exact: true });
  }

  async ir(ruta: string): Promise<void> {
    await this.pagina.goto(new URL(ruta, this.caso.ensayo.portal).toString());
  }

  async pulsar(objetivo: Locator): Promise<void> {
    await this.mano.pulsar(objetivo);
  }

  async escribir(etiqueta: string | Locator, texto: string): Promise<void> {
    await this.mano.escribir(typeof etiqueta === "string" ? this.campo(etiqueta) : etiqueta, texto);
  }

  async elegir(etiqueta: string | Locator, opcion: string): Promise<void> {
    const campo = typeof etiqueta === "string" ? this.campo(etiqueta) : etiqueta;
    await lista(campo);
    await this.mano.elegir(campo, opcion);
  }

  async elegirQueEmpieza(etiqueta: string | Locator, inicio: string): Promise<void> {
    const campo = typeof etiqueta === "string" ? this.campo(etiqueta) : etiqueta;
    await lista(campo);
    const textos = (await campo.getByRole("option").allInnerTexts()).map(unaLinea).filter((texto) => texto.startsWith(inicio));
    if (textos.length !== 1) {
      throw new Error(`Se esperaba una opción que empiece con «${inicio}» y hay ${textos.length}.`);
    }
    await this.elegir(campo, textos[0] as string);
  }

  async navegar(enlace: Locator): Promise<void> {
    await enlace.waitFor();
    const destino = new URL((await enlace.getAttribute("href")) ?? "", this.pagina.url());
    await this.pulsar(enlace);
    await this.pagina.waitForURL((direccion) => direccion.pathname === destino.pathname && direccion.search === destino.search);
    await this.contenido.getByRole("heading", { level: 1 }).first().waitFor();
  }

  async navegarEnLaLista(enlace: Locator): Promise<void> {
    const siguiente = this.enlace("Siguiente", this.contenido);
    await enlace.or(siguiente).first().waitFor();
    while (!(await enlace.isVisible())) {
      await this.navegar(siguiente);
      await enlace.or(siguiente).first().waitFor();
    }
    await this.navegar(enlace);
  }

  async filtrar(etiqueta: string, opcion: string): Promise<void> {
    const previa = this.pagina.url();
    await this.elegir(etiqueta, opcion);
    await this.pagina.waitForURL((direccion) => direccion.toString() !== previa);
  }

  async buscar(etiqueta: string, texto: string): Promise<void> {
    const previa = this.pagina.url();
    const campo = this.campo(etiqueta);
    await lista(campo);
    await this.escribir(campo, texto);
    await this.pagina.waitForURL((direccion) => direccion.toString() !== previa && [...direccion.searchParams.values()].includes(texto));
  }

  async desplegarMenu(): Promise<boolean> {
    const boton = this.boton("Abrir el menú");
    const plegado = (await this.menu.count()) === 0 && (await boton.isVisible());
    if (plegado) {
      await this.pulsar(boton);
    }
    return plegado;
  }

  async quieta(): Promise<void> {
    await this.pagina.evaluate(
      (plazo) =>
        Promise.race([
          new Promise<void>((resolver) => setTimeout(resolver, plazo)),
          Promise.all(
            document
              .getAnimations()
              .filter((animacion) => animacion.effect?.getComputedTiming().iterations !== Infinity)
              .map((animacion) => animacion.finished.catch(() => undefined)),
          ),
        ]),
      PLAZO_DE_LAS_ANIMACIONES,
    );
  }

  async abrirDelMenu(opcion: string): Promise<void> {
    await this.desplegarMenu();
    await this.navegar(this.enlace(opcion, this.menu));
  }

  async aparece(objetivo: Locator): Promise<boolean> {
    return objetivo
      .first()
      .waitFor({ state: "visible", timeout: PLAZO })
      .then(() => true)
      .catch(() => false);
  }

  async muestra(descripcion: string, objetivo: Locator): Promise<void> {
    const visible = await this.aparece(objetivo);
    this.caso.comprobar(descripcion, visible, "se ve en la página", visible ? "se ve en la página" : "no se ve en la página");
  }

  async noMuestra(descripcion: string, objetivo: Locator): Promise<void> {
    const cuantos = await objetivo.filter({ visible: true }).count();
    this.caso.igual(descripcion, cuantos, 0);
  }

  async texto(descripcion: string, objetivo: Locator, esperado: string): Promise<void> {
    const limite = Date.now() + PLAZO;
    let obtenido: string | null = null;
    do {
      obtenido = await objetivo
        .first()
        .innerText({ timeout: 1_000 })
        .then(unaLinea)
        .catch(() => null);
      if (obtenido === esperado) {
        break;
      }
      await esperarUnMomento(PAUSA);
    } while (Date.now() < limite);
    this.caso.igual(descripcion, obtenido, esperado);
  }

  async aviso(esperado: string, dentro: Locator | Page = this.pagina): Promise<void> {
    const objetivo = dentro.getByText(esperado, { exact: true }).filter({ visible: true });
    const legible = await this.permanece(objetivo);
    this.caso.comprobar("aviso de la página", legible, esperado, legible ? esperado : await this.avisosVisibles());
  }

  async avisoQueEmpieza(esperado: string): Promise<void> {
    const objetivo = this.contenido.getByRole("status").filter({ hasText: esperado }).first();
    await this.aparece(objetivo);
    const texto = (await objetivo.count()) > 0 ? (await objetivo.innerText()).replace(/\s+/g, " ").trim() : (await this.avisosVisibles()).join(" | ");
    this.caso.empieza("aviso de la página", texto, esperado);
  }

  async avisoAlPasar(esperado: string, accion: () => Promise<void>): Promise<void> {
    const dibujado = this.pagina
      .waitForFunction(
        (texto) =>
          Array.from(document.querySelectorAll<HTMLElement>("body *")).some(
            (elemento) => elemento.textContent?.trim() === texto && elemento.checkVisibility({ opacityProperty: true }),
          ),
        esperado,
        { polling: "raf", timeout: PLAZO },
      )
      .then(() => true)
      .catch(() => false);
    const retener = async (ruta: Route) => {
      if (ruta.request().isNavigationRequest()) {
        await dibujado;
      }
      await ruta.continue();
    };
    await this.pagina.route("**/*", retener);
    await accion();
    const visible = await dibujado;
    await this.pagina.unrouteAll({ behavior: "wait" });
    this.caso.comprobar("aviso de la página", visible, esperado, visible ? esperado : await this.avisosVisibles());
  }

  async descargar(accion: () => Promise<void>): Promise<Descarga> {
    const [descarga] = await Promise.all([this.pagina.waitForEvent("download", { timeout: PLAZO_DE_LA_DESCARGA }), accion()]);
    const partes: Buffer[] = [];
    for await (const parte of await descarga.createReadStream()) {
      partes.push(parte as Buffer);
    }
    await descarga.delete();
    return { nombre: descarga.suggestedFilename(), contenido: Buffer.concat(partes) };
  }

  async nuevaPestana(ruta: string): Promise<Ventana> {
    const nueva = new Ventana(await this.pagina.context().newPage(), this.mano, this.cuenta, this.caso);
    await nueva.ir(ruta);
    return nueva;
  }

  async capturar(descripcion: string): Promise<void> {
    if (this.pagina.isClosed()) {
      return;
    }
    const imagen = await this.pagina.screenshot({
      animations: "disabled",
      caret: "hide",
      mask: [this.pagina.locator(CAMPOS_CON_CLAVE)],
      maskColor: COLOR_DE_TAPADO,
    });
    this.caso.guardarCaptura(descripcion, imagen);
  }

  private async permanece(objetivo: Locator): Promise<boolean> {
    const limite = Date.now() + PLAZO;
    let desde: number | null = null;
    while (Date.now() < limite) {
      const visible = (await objetivo.count().catch(() => 0)) > 0;
      desde = visible ? (desde ?? Date.now()) : null;
      if (desde !== null && Date.now() - desde >= TIEMPO_PARA_LEER_UN_AVISO) {
        return true;
      }
      await esperarUnMomento(PAUSA);
    }
    return false;
  }

  private async avisosVisibles(): Promise<string[]> {
    const textos = await this.contenido
      .locator('[role="alert"], [role="status"], [aria-invalid="true"]')
      .filter({ visible: true })
      .allInnerTexts();
    return textos.map(unaLinea).filter((texto) => texto !== "");
  }
}
