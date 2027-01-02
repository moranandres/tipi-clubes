import type { Locator, Page } from "@playwright/test";
import { lista, type Mano } from "./mano.ts";

export interface Parada {
  elemento: string;
  problema: string;
}

const PARADAS_MAXIMAS = 250;
const PLAZO_DEL_ENFOQUE = 2_000;

export class Teclado implements Mano {
  paradas = 0;
  private readonly encontrados: Parada[] = [];
  private readonly calendarios = new Map<string, { enfocado?: Buffer; sinEnfoque?: Buffer }>();

  get problemas(): Parada[] {
    const sinMarca = [...this.calendarios]
      .filter(([, { enfocado, sinEnfoque }]) => enfocado && (!sinEnfoque || enfocado.equals(sinEnfoque)))
      .map(([elemento]) => ({ elemento: `${elemento}, botón del calendario`, problema: "no muestra ninguna marca de enfoque" }));
    return [...this.encontrados, ...sinMarca];
  }

  async pulsar(objetivo: Locator): Promise<void> {
    await this.enfocar(objetivo);
    const esEnlace = await objetivo.evaluate((elemento) => elemento instanceof HTMLAnchorElement);
    await objetivo.page().keyboard.press(esEnlace ? "Enter" : "Space");
  }

  async escribir(campo: Locator, texto: string): Promise<void> {
    await this.enfocar(campo);
    await campo.page().keyboard.type(texto);
    await campo.and(campo.page().locator(":focus")).waitFor();
    const escrito = await campo.inputValue();
    if (escrito !== texto) {
      throw new Error("El campo no quedó con el texto escrito con el teclado.");
    }
  }

  async elegir(opciones: Locator, opcion: string): Promise<void> {
    await this.enfocar(opciones);
    const teclado = opciones.page().keyboard;
    await teclado.press("Alt+ArrowDown");
    await teclado.type(opcion);
    await teclado.press("Enter");
  }

  async marcar(opcion: Locator): Promise<void> {
    await lista(opcion);
    if (await opcion.isChecked()) {
      return;
    }
    const teclado = opcion.page().keyboard;
    if ((await opcion.getAttribute("type")) !== "radio") {
      await this.enfocar(opcion);
      await teclado.press("Space");
    } else {
      const grupo = await this.enfocarGrupo(opcion);
      if (await this.estaActivo(opcion)) {
        await teclado.press("Space");
      }
      for (let paso = 0; paso < grupo && !(await opcion.isChecked()); paso += 1) {
        await teclado.press("ArrowDown");
        await this.revisarParada(opcion.page());
      }
    }
    if (!(await opcion.isChecked())) {
      throw new Error("La opción no quedó marcada con el teclado.");
    }
  }

  async adjuntar(campo: Locator, archivo: Parameters<Mano["adjuntar"]>[1]): Promise<void> {
    await this.enfocar(campo);
    const selector = campo.page().waitForEvent("filechooser");
    await campo.page().keyboard.press("Space");
    await (await selector).setFiles({ name: archivo.nombre, mimeType: archivo.tipo, buffer: archivo.contenido });
  }

  private async enfocar(objetivo: Locator): Promise<void> {
    await lista(objetivo);
    await objetivo.and(objetivo.page().locator(":enabled, a[href]")).waitFor({ state: "attached" });
    await this.avanzarHasta(objetivo, () => this.estaActivo(objetivo));
  }

  private async enfocarGrupo(opcion: Locator): Promise<number> {
    await this.avanzarHasta(opcion, () =>
      opcion.evaluate((elemento) => {
        const activo = document.activeElement;
        const radio = elemento as HTMLInputElement;
        return activo instanceof HTMLInputElement && activo.type === "radio" && activo.name === radio.name && activo.form === radio.form;
      }),
    );
    return opcion.evaluate((elemento) => {
      const { name, form } = elemento as HTMLInputElement;
      return Array.from(document.querySelectorAll<HTMLInputElement>('input[type="radio"]')).filter((otro) => otro.name === name && otro.form === form).length;
    });
  }

  private async avanzarHasta(objetivo: Locator, llego: () => Promise<boolean>): Promise<void> {
    const pagina = objetivo.page();
    for (let paradas = 0; paradas < PARADAS_MAXIMAS; paradas += 1) {
      if (await llego()) {
        return;
      }
      const quedoAtras = await objetivo.evaluate((elemento) => {
        const activo = document.activeElement;
        return activo !== null && activo !== document.body && (activo.compareDocumentPosition(elemento) & Node.DOCUMENT_POSITION_PRECEDING) !== 0;
      });
      await pagina.keyboard.press(quedoAtras ? "Shift+Tab" : "Tab");
      await this.revisarParada(pagina);
    }
    throw new Error(`No se llegó con el teclado al elemento después de ${PARADAS_MAXIMAS} paradas.`);
  }

  private estaActivo(objetivo: Locator): Promise<boolean> {
    return objetivo.evaluate((elemento) => document.activeElement === elemento);
  }

  private async revisarParada(pagina: Page): Promise<void> {
    this.paradas += 1;
    if (await this.anotarCalendario(pagina)) {
      return;
    }
    const parada = await pagina.evaluate(async (plazo) => {
      const activo = document.activeElement;
      if (!(activo instanceof HTMLElement) || activo === document.body) {
        return null;
      }
      const oculto = activo.getBoundingClientRect().width <= 1 || getComputedStyle(activo).opacity === "0";
      const etiqueta = activo instanceof HTMLInputElement ? activo.labels?.[0] : undefined;
      const siguiente = activo.nextElementSibling;
      const visibles = (oculto ? [siguiente, etiqueta, activo.parentElement] : [activo]).filter((elemento) => elemento instanceof HTMLElement);
      const marcado = () =>
        visibles.find((elemento) => {
          const { outlineStyle, outlineWidth } = getComputedStyle(elemento);
          return outlineStyle !== "none" && Number.parseFloat(outlineWidth) > 0;
        });
      const dentro = (elemento: HTMLElement) => {
        const { left, right, top, bottom, width, height } = elemento.getBoundingClientRect();
        const x = Math.min(Math.max((left + right) / 2, 0), innerWidth - 1);
        const y = Math.min(Math.max((top + bottom) / 2, 0), innerHeight - 1);
        const encima = document.elementFromPoint(x, y);
        return width > 1 && height > 1 && bottom > 0 && top < innerHeight && right > 0 && left < innerWidth && encima !== null && (elemento.contains(encima) || encima.contains(elemento));
      };
      const limite = performance.now() + plazo;
      let problema = "";
      do {
        const elemento = marcado();
        problema = !elemento ? "no muestra ninguna marca de enfoque" : dentro(elemento) ? "" : "queda fuera de la vista o tapado";
        if (problema === "") {
          return null;
        }
        await new Promise((resolver) => setTimeout(resolver, 50));
      } while (performance.now() < limite);
      const nombre = activo.getAttribute("aria-label") ?? etiqueta?.textContent ?? activo.textContent ?? "";
      return { elemento: `${location.pathname} ${activo.tagName.toLowerCase()} ${nombre.trim().slice(0, 80)}`, problema };
    }, PLAZO_DEL_ENFOQUE);
    if (parada !== null && !this.encontrados.some(({ elemento, problema }) => elemento === parada.elemento && problema === parada.problema)) {
      this.encontrados.push(parada);
    }
  }

  private async anotarCalendario(pagina: Page): Promise<boolean> {
    const fecha = await pagina.evaluate(async (plazo) => {
      const activo = document.activeElement;
      if (!(activo instanceof HTMLInputElement) || activo.type !== "date") {
        return null;
      }
      const limite = performance.now() + plazo;
      let anterior = Number.NaN;
      while (performance.now() < limite) {
        const { top, bottom } = activo.getBoundingClientRect();
        if (top === anterior && top >= 0 && bottom <= innerHeight) {
          break;
        }
        anterior = top;
        await new Promise((resolver) => setTimeout(resolver, 50));
      }
      const { left, right: derecha, top: arriba, bottom: abajo } = activo.getBoundingClientRect();
      const mitad = Math.min(Math.max((arriba + abajo) / 2, 0), innerHeight - 1);
      if ((arriba < 0 || abajo > innerHeight) && document.elementFromPoint((left + derecha) / 2, mitad) === activo) {
        activo.scrollIntoView({ block: "nearest", behavior: "instant" });
      }
      const { right, top, bottom } = activo.getBoundingClientRect();
      return {
        elemento: `${location.pathname} ${activo.labels?.[0]?.textContent?.trim() ?? activo.name}`,
        enElCalendario: !activo.matches(":focus-visible"),
        aLaVista: top >= 0 && bottom <= innerHeight,
        zona: { x: right - 38, y: (top + bottom) / 2 - 12, width: 28, height: 24 },
      };
    }, PLAZO_DEL_ENFOQUE);
    if (fecha === null || !fecha.aLaVista) {
      return false;
    }
    const imagen = await pagina.screenshot({ clip: fecha.zona, animations: "disabled" });
    this.calendarios.set(fecha.elemento, { ...this.calendarios.get(fecha.elemento), [fecha.enElCalendario ? "enfocado" : "sinEnfoque"]: imagen });
    return fecha.enElCalendario;
  }
}
