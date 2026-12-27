import { chromium, type Browser } from "@playwright/test";

export type Canal = "chrome" | "msedge";
export type AbrirNavegador = (canal: Canal) => Promise<Browser>;

const NOMBRES: Record<Canal, string> = { chrome: "Google Chrome", msedge: "Microsoft Edge" };

export class Navegadores {
  private readonly abiertos = new Map<Canal, Promise<Browser>>();

  readonly abrir: AbrirNavegador = async (canal) => {
    const existente = await this.abiertos.get(canal)?.catch(() => undefined);
    if (existente?.isConnected()) {
      return existente;
    }
    const nuevo = chromium.launch({ channel: canal }).catch(() => {
      throw new Error(`No se pudo abrir ${NOMBRES[canal]}. Compruebe que está instalado en este equipo.`);
    });
    this.abiertos.set(canal, nuevo);
    return nuevo;
  };

  async cerrar(): Promise<void> {
    for (const abierto of this.abiertos.values()) {
      await abierto.then((navegador) => navegador.close()).catch(() => undefined);
    }
    this.abiertos.clear();
  }
}

export function nombreDelNavegador(canal: Canal, navegador: Browser): string {
  return `${NOMBRES[canal]} ${navegador.version()}`;
}
