import { isDeepStrictEqual } from "node:util";
import { request, test as base, type APIRequestContext, type TestInfo } from "@playwright/test";
import {
  enviar,
  type DatosDe,
  type Leido,
  type Esquemas,
  type Metodo,
  type Opciones,
  type OpcionesLibres,
  type Operacion,
  type PeticionAnotada,
  type Respuesta,
  type RespuestaAnotada,
  type RutaDe,
} from "./api.ts";
import { direccionDelCaso, leerCorrida, sufijoConLetras, type Corrida } from "./corrida.ts";
import { leerEnsayo, type Ensayo, type Persona } from "./ensayo.ts";
import { enGuayaquil } from "./fechas.ts";
import { fichaDe, fichas, type Ficha } from "./fichas.ts";
import { limpiar, limpiarTexto, reservar } from "./reserva.ts";

export const ADJUNTO_DE_EVIDENCIA = "evidencia";
const MINUTO = 60_000;
const DATOS_INVALIDOS = "Datos inválidos.";

export interface CuentaPropia {
  id: number;
  usuario: string;
  clave: string;
  rol: string;
}

export type Quien = Persona | CuentaPropia | "nadia" | null;
type Fase = "precondición" | "paso" | "comprobación" | "restauración";

export interface Comprobacion {
  fase: Fase;
  paso: number | null;
  valor: string | null;
  descripcion: string;
  esperado: unknown;
  obtenido: unknown;
  cumple: boolean;
}

interface PeticionDeEvidencia {
  orden: number;
  fase: Fase;
  paso: number | null;
  valor: string | null;
  hora: string;
  cuenta: string;
  peticion: PeticionAnotada | { descripcion: string };
  respuesta: RespuestaAnotada | null;
}

export interface Evidencia {
  id: string;
  nombre: string;
  requerimientos: string[];
  componente: string;
  version: string;
  commit: string;
  corrida: string;
  ip: string;
  inicio: string;
  fin: string;
  cuentas: { cuenta: string; usuario: string; rol: string }[];
  peticiones: PeticionDeEvidencia[];
  codigosEsperados: string;
  codigosObtenidos: string;
  esperado: string[];
  obtenido: string[];
  comprobaciones: Comprobacion[];
}

type Pagina<T> = { contenido?: T[]; totalElementos?: number };
type Asiento = Leido<Esquemas["AuditoriaResponse"]>;

interface Restauracion {
  descripcion: string;
  accion: () => Promise<void>;
}

function comoTexto(valor: unknown): string {
  return typeof valor === "string" ? `«${valor}»` : (JSON.stringify(valor) ?? "nada");
}

function mensajeDe(error: unknown): string {
  const texto = error instanceof Error ? error.message : String(error);
  return limpiarTexto(texto).split("\n", 1)[0] ?? "";
}

export class Caso {
  readonly ip: string;
  readonly corrida: string;
  readonly corto: string;
  private readonly inicio = new Date();
  private readonly sesiones = new Map<string, string>();
  private readonly cuentas = new Map<string, { cuenta: string; usuario: string; rol: string }>();
  private readonly peticiones: PeticionDeEvidencia[] = [];
  private readonly comprobaciones: Comprobacion[] = [];
  private readonly fallos: string[] = [];
  private readonly restauraciones: Restauracion[] = [];
  private readonly codigosPorPaso = new Map<number, Set<number>>();
  private fase: Fase = "precondición";
  private pasoActual: number | null = null;
  private valorActual: string | null = null;

  private constructor(
    readonly ficha: Ficha,
    readonly ensayo: Ensayo,
    private readonly datosDeCorrida: Corrida,
    private readonly contexto: APIRequestContext,
  ) {
    this.ip = direccionDelCaso(fichas.indexOf(ficha), datosDeCorrida);
    this.corrida = datosDeCorrida.codigo;
    this.corto = ficha.id.replace(/^CU-(\d+)-EE-(\d+)-PP-(\d+)$/, "$1-$2-$3");
  }

  static async abrir(ficha: Ficha): Promise<Caso> {
    const ensayo = leerEnsayo();
    reservar(...Object.values(ensayo.cuentas).map((cuenta) => cuenta.clave));
    return new Caso(ficha, ensayo, leerCorrida(), await request.newContext({ ignoreHTTPSErrors: true }));
  }

  nombre(texto: string): string {
    return `${texto} ${this.corrida}`;
  }

  usuario(texto: string): string {
    return `${texto}.${this.corrida}`;
  }

  apellidos(texto: string): string {
    return `${texto} ${sufijoConLetras(this.corrida)}`;
  }

  exigir(condicion: boolean, precondicion: string): void {
    if (!condicion) {
      throw new Error(`No se cumple la precondición: ${precondicion}`);
    }
  }

  async previo<M extends Metodo, R extends RutaDe<M>>(
    quien: Quien,
    metodo: M,
    ruta: R,
    opciones: Opciones<Operacion<M, R>>,
  ): Promise<DatosDe<Operacion<M, R>>> {
    const respuesta = await this.pedir(quien, metodo, ruta, opciones);
    if (respuesta.codigo >= 400) {
      throw new Error(
        `No se pudo preparar el caso: ${metodo} ${ruta} respondió con el código ${respuesta.codigo}. ${respuesta.problema.detail ?? ""} ${JSON.stringify(respuesta.problema.errores ?? {})}`,
      );
    }
    return respuesta.datos;
  }

  async consultar<M extends Metodo, R extends RutaDe<M>>(
    quien: Quien,
    metodo: M,
    ruta: R,
    opciones: Opciones<Operacion<M, R>>,
  ): Promise<Respuesta<DatosDe<Operacion<M, R>>>> {
    const anterior = this.fase;
    this.fase = "comprobación";
    try {
      return await this.pedir(quien, metodo, ruta, opciones);
    } finally {
      this.fase = anterior;
    }
  }

  async paso<M extends Metodo, R extends RutaDe<M>>(
    numero: number,
    quien: Quien,
    metodo: M,
    ruta: R,
    opciones: Opciones<Operacion<M, R>>,
  ): Promise<Respuesta<DatosDe<Operacion<M, R>>>> {
    const previsto = this.empezarPaso(numero);
    const cuenta = quien === null || typeof quien === "string" ? quien : "propia";
    if (previsto.metodo !== metodo || previsto.ruta !== ruta || previsto.cuenta !== cuenta) {
      throw new Error(`El paso ${numero} del guion no coincide con la ficha, que pide «${previsto.texto}».`);
    }
    if (quien !== null && quien !== "nadia") {
      await this.sesionDe(quien, ruta);
    }
    this.fase = "paso";
    const respuesta = await this.pedir(quien, metodo, ruta, opciones);
    const codigos = this.codigosPorPaso.get(numero) ?? new Set();
    this.codigosPorPaso.set(numero, codigos.add(respuesta.codigo));
    this.igual("código HTTP", respuesta.codigo, previsto.http);
    return respuesta;
  }

  async pasoManual(numero: number, accion: () => Promise<void>): Promise<void> {
    const previsto = this.empezarPaso(numero);
    if (previsto.metodo !== null) {
      throw new Error(`El paso ${numero} de la ficha tiene una petición: «${previsto.texto}».`);
    }
    this.fase = "paso";
    this.codigosPorPaso.set(numero, new Set());
    this.anotar(previsto.cuenta ?? "nadie", { descripcion: previsto.texto }, null, new Date());
    await accion();
  }

  async abrirPagina(url: string, seguir: boolean): Promise<{ codigo: number; destino: string; contenido: string }> {
    const hora = new Date();
    const inicio = performance.now();
    const pagina = await this.contexto.get(url, { maxRedirects: seguir ? 20 : 0 });
    const cabeceras = pagina.headers();
    const contenido = await pagina.text();
    const destino = seguir ? pagina.url() : new URL(cabeceras["location"] ?? "", url).toString();
    this.anotar(
      "nadie",
      { metodo: "GET", url, cabeceras: {}, cuerpo: null },
      {
        codigo: pagina.status(),
        cabeceras: { "content-type": cabeceras["content-type"] ?? "", location: cabeceras["location"] ?? "" },
        cuerpo: { direccionFinal: destino, tamano: contenido.length },
        milisegundos: Math.round(performance.now() - inicio),
      },
      hora,
    );
    return { codigo: pagina.status(), destino, contenido };
  }

  async variante(valor: string, accion: () => Promise<void>): Promise<void> {
    this.valorActual = valor;
    try {
      await accion();
    } catch (error) {
      this.anotarFallo(mensajeDe(error));
    } finally {
      this.valorActual = null;
    }
  }

  igual(descripcion: string, obtenido: unknown, esperado: unknown): void {
    this.comprobar(descripcion, isDeepStrictEqual(obtenido, esperado), esperado, obtenido);
  }

  comprobar(descripcion: string, cumple: boolean, esperado: unknown, obtenido: unknown): void {
    this.comprobaciones.push({
      fase: this.fase,
      paso: this.pasoActual,
      valor: this.valorActual,
      descripcion,
      esperado: limpiar(esperado),
      obtenido: limpiar(obtenido) ?? null,
      cumple,
    });
    if (!cumple) {
      this.anotarFallo(`${descripcion}: se esperaba ${comoTexto(limpiar(esperado))} y se obtuvo ${comoTexto(limpiar(obtenido))}`);
    }
  }

  mensaje(respuesta: Respuesta<unknown>, esperado: string): void {
    this.igual("mensaje", respuesta.problema.detail, esperado);
  }

  campoInvalido(respuesta: Respuesta<unknown>, campo: string, esperado: string): void {
    this.igual("detalle", respuesta.problema.detail, DATOS_INVALIDOS);
    this.igual(`mensaje del campo ${campo}`, respuesta.problema.errores?.[campo], esperado);
  }

  creado(respuesta: Respuesta<{ id?: number } | undefined>, ruta: string): number {
    const id = respuesta.datos?.id;
    const destino = respuesta.ubicacion ? new URL(respuesta.ubicacion, this.ensayo.api).pathname : undefined;
    this.igual("cabecera Location", destino, `${ruta}/${id}`);
    if (id === undefined) {
      throw new Error("La respuesta no trae el número del registro creado.");
    }
    return id;
  }

  empieza(descripcion: string, texto: string | undefined, inicio: string): void {
    this.comprobar(descripcion, texto?.startsWith(inicio) === true, `empieza con ${inicio}`, texto);
  }

  contiene(descripcion: string, texto: string | undefined, ...fragmentos: string[]): void {
    for (const fragmento of fragmentos) {
      this.comprobar(descripcion, texto?.includes(fragmento) === true, `contiene ${fragmento}`, texto);
    }
  }

  auditoria(
    respuesta: Respuesta<Pagina<Asiento>>,
    accion: string,
    quien: Persona | CuentaPropia,
    ...fragmentos: string[]
  ): Asiento | undefined {
    const asientos = respuesta.datos?.contenido ?? [];
    this.igual(`registros ${accion}`, respuesta.datos?.totalElementos, 1);
    const asiento = asientos[0];
    this.igual("acción del registro", asiento?.accion, accion);
    this.igual("persona del registro", asiento?.identificador, this.usuarioDe(quien));
    this.igual("dirección IP del registro", asiento?.ip, this.ip);
    this.contiene("detalle del registro", asiento?.detalle, ...fragmentos);
    return asiento;
  }

  usuarioDe(quien: Persona | CuentaPropia): string {
    return typeof quien === "string" ? this.ensayo.cuentas[quien].usuario : quien.usuario;
  }

  alTerminar(descripcion: string, accion: () => Promise<void>): void {
    this.restauraciones.push({ descripcion, accion });
  }

  concluir(error?: unknown): void {
    if (error !== undefined) {
      this.anotarFallo(mensajeDe(error));
    }
    const pendientes = this.ficha.pasos.filter((paso) => !this.codigosPorPaso.has(paso.numero)).map((paso) => paso.numero);
    if (pendientes.length > 0) {
      this.pasoActual = null;
      this.anotarFallo(`no se ejecutaron los pasos ${pendientes.join(", ")} de la ficha`);
    }
    if (this.fallos.length > 0) {
      throw new Error(this.fallos.join(" | "));
    }
  }

  async cerrar(informacion: TestInfo): Promise<void> {
    const previos = this.fallos.length;
    this.fase = "restauración";
    this.pasoActual = null;
    for (const { descripcion, accion } of this.restauraciones.reverse()) {
      try {
        await accion();
      } catch (error) {
        this.anotarFallo(`${descripcion}: ${mensajeDe(error)}`);
      }
    }
    await informacion.attach(ADJUNTO_DE_EVIDENCIA, {
      body: JSON.stringify(this.evidencia()),
      contentType: "application/json",
    });
    await this.contexto.dispose();
    if (this.fallos.length > previos) {
      throw new Error(`Falló la restauración. ${this.fallos.slice(previos).join(" | ")}`);
    }
  }

  private empezarPaso(numero: number) {
    const previsto = this.ficha.pasos.find((paso) => paso.numero === numero);
    if (!previsto) {
      throw new Error(`La ficha no tiene el paso ${numero}.`);
    }
    this.pasoActual = numero;
    return previsto;
  }

  private anotarFallo(texto: string): void {
    const lugar = [
      this.fase === "restauración" ? "Restauración" : this.pasoActual === null ? null : `Paso ${this.pasoActual}`,
      this.valorActual === null ? null : `[${this.valorActual}]`,
    ].filter((parte) => parte !== null);
    this.fallos.push(limpiarTexto(lugar.length > 0 ? `${lugar.join(" ")}: ${texto}` : texto));
  }

  private anotar(cuenta: string, peticion: PeticionDeEvidencia["peticion"], respuesta: RespuestaAnotada | null, hora: Date): void {
    this.peticiones.push({
      orden: this.peticiones.length + 1,
      fase: this.fase,
      paso: this.fase === "paso" || this.fase === "comprobación" ? this.pasoActual : null,
      valor: this.valorActual,
      hora: enGuayaquil(hora),
      cuenta,
      peticion: limpiar(peticion) as PeticionDeEvidencia["peticion"],
      respuesta: limpiar(respuesta) as RespuestaAnotada | null,
    });
  }

  private async sesionDe(quien: Persona | CuentaPropia, ruta: string): Promise<string | undefined> {
    const usuario = this.usuarioDe(quien);
    const rol = typeof quien === "string" ? this.ensayo.cuentas[quien].rol : quien.rol;
    this.cuentas.set(usuario, { cuenta: typeof quien === "string" ? quien : "propia", usuario, rol });
    if (ruta === "/api/auth/login") {
      return undefined;
    }
    const abierta = this.sesiones.get(usuario);
    if (abierta) {
      return abierta;
    }
    const anterior = this.fase;
    this.fase = "precondición";
    try {
      const clave = typeof quien === "string" ? this.ensayo.cuentas[quien].clave : quien.clave;
      const respuesta = await this.previo(null, "POST", "/api/auth/login", {
        cuerpo: { identificador: usuario, password: clave },
      });
      return this.recordarSesion(usuario, respuesta.accessToken);
    } finally {
      this.fase = anterior;
    }
  }

  recordarSesion(usuario: string, credencial: string | undefined): string {
    if (!credencial) {
      throw new Error(`El ingreso de ${usuario} no abrió una sesión.`);
    }
    reservar(credencial);
    this.sesiones.set(usuario, credencial);
    return credencial;
  }

  private async pedir<M extends Metodo, R extends RutaDe<M>>(
    quien: Quien,
    metodo: M,
    ruta: R,
    opciones: Opciones<Operacion<M, R>>,
  ): Promise<Respuesta<DatosDe<Operacion<M, R>>>> {
    const credencial = quien === null || quien === "nadia" ? undefined : await this.sesionDe(quien, ruta);
    const hora = new Date();
    const { respuesta, peticionAnotada, respuestaAnotada } = await enviar(
      this.contexto,
      this.ensayo.api,
      this.ip,
      metodo,
      ruta,
      opciones as OpcionesLibres,
      credencial,
    ).catch((error: unknown) => {
      throw new Error(`${metodo} ${ruta} no recibió respuesta: ${mensajeDe(error)}`);
    });
    const cuenta = quien === null ? "sin sesión" : typeof quien === "string" ? quien : `propia (${quien.usuario})`;
    this.anotar(cuenta, peticionAnotada, respuestaAnotada, hora);
    return respuesta as Respuesta<DatosDe<Operacion<M, R>>>;
  }

  private evidencia(): Evidencia {
    const obtenidoPorPaso = (numero: number) => [...(this.codigosPorPaso.get(numero) ?? [])].join("/") || "sin respuesta";
    const conPeticion = this.ficha.pasos.filter((paso) => paso.http !== null);
    return {
      id: this.ficha.id,
      nombre: this.ficha.nombre,
      requerimientos: this.ficha.requerimientos,
      componente: this.ficha.componente,
      version: this.datosDeCorrida.version,
      commit: this.datosDeCorrida.commit,
      corrida: this.corrida,
      ip: this.ip,
      inicio: enGuayaquil(this.inicio),
      fin: enGuayaquil(new Date()),
      cuentas: [...this.cuentas.values()],
      peticiones: this.peticiones,
      codigosEsperados: conPeticion.map((paso) => paso.http).join(", "),
      codigosObtenidos: conPeticion.map((paso) => obtenidoPorPaso(paso.numero)).join(", "),
      esperado: this.ficha.resultadoEsperado,
      obtenido: this.comprobaciones.map((comprobacion) =>
        [
          comprobacion.paso === null ? comprobacion.fase : `Paso ${comprobacion.paso}`,
          comprobacion.valor === null ? "" : ` [${comprobacion.valor}]`,
          `: ${comprobacion.descripcion}: ${comoTexto(comprobacion.obtenido)}`,
          comprobacion.cumple ? "" : ` (se esperaba ${comoTexto(comprobacion.esperado)})`,
        ].join(""),
      ),
      comprobaciones: this.comprobaciones,
    };
  }
}

const prueba = base.extend<{ abrirCaso: (ficha: Ficha) => Promise<Caso> }>({
  abrirCaso: async ({}, use, informacion) => {
    let abierto: Caso | undefined;
    await use(async (ficha) => {
      abierto = await Caso.abrir(ficha);
      return abierto;
    });
    await abierto?.cerrar(informacion);
  },
});

export function caso(id: string, guion: (e: Caso) => Promise<void>): void {
  const ficha = fichaDe(id);
  const etiquetas = [`@${ficha.componente}`];
  if (ficha.exclusivo) {
    etiquetas.push("@exclusivo");
  }
  if (ficha.esperaMinutos > 0) {
    etiquetas.push("@espera");
  }
  prueba(`${ficha.id} ${ficha.nombre}`, { tag: etiquetas }, async ({ abrirCaso }, informacion) => {
    if (ficha.esperaMinutos > 0) {
      informacion.setTimeout((ficha.esperaMinutos + 5) * MINUTO);
    }
    const abierto = await abrirCaso(ficha);
    let error: unknown;
    try {
      await guion(abierto);
    } catch (causa) {
      error = causa ?? new Error("El guion se detuvo.");
    }
    abierto.concluir(error);
  });
}
