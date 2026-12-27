import { createHash } from "node:crypto";
import type { APIRequestContext, APIResponse } from "@playwright/test";
import type { components, paths } from "../../../../web/src/lib/api/tipos-api.d.ts";
import type { ArchivoDePrueba } from "./archivos.ts";

export type Esquemas = components["schemas"];
export type Metodo = "GET" | "POST" | "PUT" | "PATCH" | "DELETE";

export type RutaDe<M extends Metodo> = {
  [R in keyof paths]: [NonNullable<paths[R][Lowercase<M>]>] extends [never] ? never : R;
}[keyof paths];

export type Operacion<M extends Metodo, R extends RutaDe<M>> = NonNullable<paths[R][Lowercase<M>]>;

type ClavesDe<T> = T extends unknown ? keyof T : never;
type ValorDe<T, C extends PropertyKey> = T extends unknown ? (C extends keyof T ? T[C] : never) : never;

export type Leido<T> = [NonNullable<T>] extends [string | number | boolean]
  ? NonNullable<T>
  : [NonNullable<T>] extends [readonly unknown[]]
    ? Leido<NonNullable<T>[number]>[]
    : { [C in ClavesDe<NonNullable<T>>]?: Leido<ValorDe<NonNullable<T>, C>> };

type ContenidoJson<O> = O extends { responses: infer Respuestas }
  ? {
      [C in keyof Respuestas & (200 | 201 | 202)]: Respuestas[C] extends { content: { "application/json": infer J } } ? J : never;
    }[keyof Respuestas & (200 | 201 | 202)]
  : never;

export type DatosDe<O> = [ContenidoJson<O>] extends [never] ? undefined : Leido<ContenidoJson<O>>;

type ConRuta<O> = O extends { parameters: { path: infer Parametros } }
  ? [Parametros] extends [never]
    ? { ruta?: never }
    : [Parametros] extends [undefined]
      ? { ruta?: never }
      : { ruta: Parametros }
  : { ruta?: never };

type ConConsulta<O> = O extends { parameters: { query?: infer Consulta } } ? { consulta?: Consulta } : { consulta?: never };

type CuerpoDe<O> = O extends { requestBody?: infer Peticion } ? NonNullable<Peticion> : never;

type ContenidoDelCuerpo<O> = [CuerpoDe<O>] extends [never]
  ? never
  : CuerpoDe<O> extends { content: infer Contenido }
    ? Contenido
    : never;

type ConCuerpo<O> = [ContenidoDelCuerpo<O>] extends [never]
  ? { cuerpo?: never }
  : ContenidoDelCuerpo<O> extends { "multipart/form-data": infer Formulario }
    ? { formulario: Omit<Formulario, "archivo">; archivo?: ArchivoDePrueba }
    : ContenidoDelCuerpo<O> extends { "application/json": infer Cuerpo }
      ? { cuerpo: Cuerpo } | { cuerpoInvalido: unknown }
      : never;

export type Opciones<O> = ConRuta<O> & ConConsulta<O> & ConCuerpo<O>;

export interface OpcionesLibres {
  ruta?: Record<string, string | number>;
  consulta?: Record<string, string | number | boolean | undefined>;
  cuerpo?: unknown;
  cuerpoInvalido?: unknown;
  formulario?: Record<string, unknown>;
  archivo?: ArchivoDePrueba;
}

export interface Problema {
  detail?: string;
  errores?: Record<string, string>;
}

export interface Respuesta<T> {
  codigo: number;
  ubicacion: string | undefined;
  cabeceras: Record<string, string>;
  tipo: string;
  bytes: Buffer;
  datos: T;
  problema: Problema;
}

export interface PeticionAnotada {
  metodo: string;
  url: string;
  cabeceras: Record<string, string>;
  cuerpo: unknown;
}

export interface RespuestaAnotada {
  codigo: number;
  cabeceras: Record<string, string>;
  cuerpo: unknown;
  milisegundos: number;
}

const CABECERAS_DE_RESPUESTA = ["content-type", "content-disposition", "location", "retry-after", "set-cookie"];

export function huella(bytes: Buffer): string {
  return createHash("sha256").update(bytes).digest("hex");
}

function describirArchivo(nombre: string, tipo: string, bytes: Buffer) {
  return { archivo: nombre, tipo, tamano: bytes.length, sha256: huella(bytes) };
}

function resolverRuta(plantilla: string, valores: Record<string, string | number> = {}): string {
  return plantilla.replace(/\{(\w+)\}/g, (_, nombre: string) => {
    const valor = valores[nombre];
    if (valor === undefined) {
      throw new Error(`Falta el valor de {${nombre}} en ${plantilla}.`);
    }
    return encodeURIComponent(String(valor));
  });
}

function armarFormulario(campos: Record<string, unknown>, archivo: ArchivoDePrueba | undefined): FormData {
  const formulario = new FormData();
  for (const [campo, valor] of Object.entries(campos)) {
    for (const elemento of Array.isArray(valor) ? valor : [valor]) {
      if (elemento !== undefined && elemento !== null) {
        formulario.append(campo, String(elemento));
      }
    }
  }
  if (archivo) {
    formulario.append("archivo", new File([new Uint8Array(archivo.contenido)], archivo.nombre, { type: archivo.tipo }));
  }
  return formulario;
}

function leerJson(texto: string, tipo: string): unknown {
  if (!tipo.includes("json") || texto === "") {
    return undefined;
  }
  return JSON.parse(texto);
}

function sinNulos(valor: unknown): unknown {
  if (Array.isArray(valor)) {
    return valor.map(sinNulos);
  }
  if (typeof valor !== "object" || valor === null) {
    return valor ?? undefined;
  }
  return Object.fromEntries(
    Object.entries(valor)
      .filter(([, contenido]) => contenido !== null)
      .map(([campo, contenido]) => [campo, sinNulos(contenido)]),
  );
}

export interface Intercambio {
  respuesta: Respuesta<unknown>;
  peticionAnotada: PeticionAnotada;
  respuestaAnotada: RespuestaAnotada;
}

export async function enviar(
  contexto: APIRequestContext,
  direccion: string,
  ip: string,
  metodo: Metodo,
  plantilla: string,
  opciones: OpcionesLibres,
  credencial: string | undefined,
): Promise<Intercambio> {
  const url = new URL(resolverRuta(plantilla, opciones.ruta), direccion);
  for (const [nombre, valor] of Object.entries(opciones.consulta ?? {})) {
    if (valor !== undefined) {
      url.searchParams.set(nombre, String(valor));
    }
  }
  const cabeceras: Record<string, string> = { "X-Forwarded-For": ip };
  if (credencial) {
    cabeceras["Authorization"] = `Bearer ${credencial}`;
  }
  const cuerpo = opciones.cuerpo ?? opciones.cuerpoInvalido;
  const inicio = performance.now();
  const cruda: APIResponse = await contexto.fetch(url.toString(), {
    method: metodo,
    headers: cabeceras,
    maxRedirects: 0,
    ...(cuerpo === undefined ? {} : { data: cuerpo }),
    ...(opciones.formulario === undefined ? {} : { multipart: armarFormulario(opciones.formulario, opciones.archivo) }),
  });
  const bytes = await cruda.body();
  const milisegundos = Math.round(performance.now() - inicio);
  const recibidas = cruda.headers();
  const tipo = recibidas["content-type"] ?? "";
  const recibido = leerJson(bytes.toString("utf8"), tipo);
  const datos = sinNulos(recibido);
  await cruda.dispose();
  const codigo = cruda.status();
  const problema = codigo >= 400 && datos !== undefined ? (datos as Problema) : {};
  return {
    respuesta: { codigo, ubicacion: recibidas["location"], cabeceras: recibidas, tipo, bytes, datos, problema },
    peticionAnotada: {
      metodo,
      url: `${url.pathname}${url.search}`,
      cabeceras,
      cuerpo:
        opciones.formulario === undefined
          ? (cuerpo ?? null)
          : {
              ...opciones.formulario,
              ...(opciones.archivo
                ? { archivo: describirArchivo(opciones.archivo.nombre, opciones.archivo.tipo, opciones.archivo.contenido) }
                : {}),
            },
    },
    respuestaAnotada: {
      codigo,
      cabeceras: Object.fromEntries(Object.entries(recibidas).filter(([nombre]) => CABECERAS_DE_RESPUESTA.includes(nombre))),
      cuerpo: recibido ?? (bytes.length === 0 ? null : describirArchivo(url.pathname, tipo, bytes)),
      milisegundos,
    },
  };
}
