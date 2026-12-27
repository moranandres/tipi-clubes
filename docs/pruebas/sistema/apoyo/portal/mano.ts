import type { Locator } from "@playwright/test";
import type { ArchivoDePrueba } from "../archivos.ts";

export interface Mano {
  pulsar(objetivo: Locator): Promise<void>;
  escribir(campo: Locator, texto: string): Promise<void>;
  elegir(lista: Locator, opcion: string): Promise<void>;
  marcar(opcion: Locator): Promise<void>;
  adjuntar(campo: Locator, archivo: ArchivoDePrueba): Promise<void>;
}

const PLAZO_DE_REACT = 15_000;

export async function lista(objetivo: Locator): Promise<Locator> {
  await objetivo.waitFor({ state: "attached" });
  await objetivo.evaluate(
    (elemento, plazo) =>
      new Promise<void>((resolver, rechazar) => {
        const limite = performance.now() + plazo;
        const revisar = () => {
          if (Object.keys(elemento).some((clave) => clave.startsWith("__reactProps$"))) {
            resolver();
          } else if (performance.now() > limite) {
            rechazar(new Error("La página no terminó de activarse."));
          } else {
            setTimeout(revisar, 50);
          }
        };
        revisar();
      }),
    PLAZO_DE_REACT,
  );
  return objetivo;
}

export async function etiquetaDe(opcion: Locator): Promise<Locator> {
  const id = await opcion.getAttribute("id");
  const asociada = opcion.page().locator(`label[for="${id}"]`);
  return id && (await asociada.count()) > 0 ? asociada.first() : opcion.locator("xpath=ancestor::label[1]");
}

export const raton: Mano = {
  async pulsar(objetivo) {
    await (await lista(objetivo)).click();
  },

  async escribir(campo, texto) {
    await (await lista(campo)).fill(texto);
  },

  async elegir(opciones, opcion) {
    await (await lista(opciones)).selectOption({ label: opcion });
  },

  async marcar(opcion) {
    await lista(opcion);
    if (await opcion.isChecked()) {
      return;
    }
    const etiqueta = await etiquetaDe(opcion);
    await ((await etiqueta.count()) > 0 ? etiqueta.click() : opcion.check());
    if (!(await opcion.isChecked())) {
      throw new Error("La opción elegida no quedó marcada.");
    }
  },

  async adjuntar(campo, archivo) {
    await (await lista(campo)).setInputFiles({ name: archivo.nombre, mimeType: archivo.tipo, buffer: archivo.contenido });
  },
};
