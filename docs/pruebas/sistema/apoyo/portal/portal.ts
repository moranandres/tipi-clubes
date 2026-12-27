import type { Browser, BrowserContext } from "@playwright/test";
import type { Caso, Quien } from "../caso.ts";
import { raton, type Mano } from "./mano.ts";
import { nombreDelNavegador, type AbrirNavegador, type Canal } from "./navegadores.ts";
import { Ventana } from "./ventana.ts";

export interface AjustesDeVentana {
  canal?: Canal;
  ancho?: number;
  alto?: number;
  tema?: "light" | "dark";
  mano?: Mano;
  sesionNueva?: boolean;
}

type EstadoDeSesion = Awaited<ReturnType<BrowserContext["storageState"]>>;

const ANCHO = 1280;
const ALTO = 800;
const PLAZO_DE_NAVEGACION = 30_000;
const PLAZO_DE_ACCION = 15_000;
const VIGENCIA_DE_LA_SESION = 15 * 60_000;

const sesiones = new Map<string, { estado: EstadoDeSesion; desde: number }>();

export async function entrar(ventana: Ventana, usuario: string, clave: string): Promise<void> {
  await ventana.ir("/login");
  await ventana.escribir("Usuario o correo", usuario);
  await ventana.escribir("Contraseña", clave);
  await ventana.pulsar(ventana.boton("Entrar al portal"));
}

export class Portal {
  private readonly ventanas = new Map<string, Ventana>();
  private readonly contextos: BrowserContext[] = [];

  constructor(
    private readonly caso: Caso,
    private readonly abrirNavegador: AbrirNavegador,
  ) {}

  async ventana(quien: Quien, ajustes: AjustesDeVentana = {}): Promise<Ventana> {
    const cuenta = quien === null || quien === "nadia" ? null : this.caso.usuarioDe(quien);
    const abierta = this.ventanas.get(cuenta ?? "");
    if (abierta && !abierta.pagina.isClosed()) {
      return abierta;
    }
    const nueva = await this.abrir(cuenta, ajustes);
    this.ventanas.set(cuenta ?? "", nueva);
    if (cuenta !== null && !ajustes.sesionNueva) {
      await this.conSesion(nueva, quien as Exclude<Quien, null | "nadia">, cuenta);
    }
    return nueva;
  }

  async cerrar(): Promise<void> {
    for (const contexto of this.contextos) {
      await contexto.close().catch(() => undefined);
    }
  }

  private async abrir(cuenta: string | null, ajustes: AjustesDeVentana): Promise<Ventana> {
    const canal = ajustes.canal ?? "chrome";
    const navegador: Browser = await this.abrirNavegador(canal);
    this.caso.anotarNavegador(nombreDelNavegador(canal, navegador));
    const contexto = await navegador.newContext({
      baseURL: this.caso.ensayo.portal,
      ignoreHTTPSErrors: true,
      locale: "es-EC",
      timezoneId: "America/Guayaquil",
      viewport: { width: ajustes.ancho ?? ANCHO, height: ajustes.alto ?? ALTO },
      colorScheme: ajustes.tema ?? "light",
      acceptDownloads: true,
    });
    contexto.setDefaultTimeout(PLAZO_DE_ACCION);
    contexto.setDefaultNavigationTimeout(PLAZO_DE_NAVEGACION);
    this.contextos.push(contexto);
    return new Ventana(await contexto.newPage(), ajustes.mano ?? raton, cuenta ?? "sin sesión", this.caso);
  }

  private async conSesion(ventana: Ventana, quien: Exclude<Quien, null | "nadia">, cuenta: string): Promise<void> {
    const contexto = ventana.pagina.context();
    const guardada = sesiones.get(cuenta);
    if (guardada && Date.now() - guardada.desde < VIGENCIA_DE_LA_SESION) {
      await contexto.addCookies(guardada.estado.cookies);
      await ventana.ir("/portal");
      if (new URL(ventana.pagina.url()).pathname === "/portal") {
        return;
      }
    }
    const desde = Date.now();
    await entrar(ventana, cuenta, this.caso.claveDe(quien));
    await ventana.pagina.waitForURL((direccion) => direccion.pathname === "/portal");
    if (typeof quien === "string") {
      sesiones.set(cuenta, { estado: await contexto.storageState(), desde });
    }
  }
}
