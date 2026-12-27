import { execFile } from "node:child_process";
import { mkdirSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { request } from "@playwright/test";
import { carpetaDelEnsayo, type Ensayo } from "./ensayo.ts";
import { limpiarTexto } from "./reserva.ts";

export type Servicio = "db" | "backend" | "web" | "proxy" | "correo";

export interface Salida {
  codigo: number;
  texto: string;
  error: string;
}

export const RAIZ_DEL_REPOSITORIO = fileURLToPath(new URL("../../../../", import.meta.url));

const SERVICIOS: Servicio[] = ["db", "backend", "web", "proxy", "correo"];
const PROYECTO_DE_ENSAYO = /^tipi-ensayo(-[a-z0-9-]+)?$/;
const VARIABLES_DE_COMPOSE = /^(COMPOSE|POSTGRES|JWT|MAIL|RESPALDO|AVISO|TIPI|ADMIN_INITIAL|FRONTEND|CORS|SESION)_/i;
const USUARIO_DE_LA_BASE = "tipi";
const PLAZO_DE_ARRANQUE = 240_000;
const PAUSA_ENTRE_INTENTOS = 1_000;
const TAMANO_MAXIMO_DE_SALIDA = 64 * 1024 * 1024;
const SIN_SESION = 401;

export function esperarHasta(momento: number): Promise<void> {
  return esperarUnMomento(Math.max(0, momento - Date.now()));
}

export function esperarUnMomento(milisegundos: number): Promise<void> {
  return new Promise((resolver) => setTimeout(resolver, milisegundos));
}

function entornoLimpio(): NodeJS.ProcessEnv {
  return Object.fromEntries(Object.entries(process.env).filter(([nombre]) => !VARIABLES_DE_COMPOSE.test(nombre)));
}

export function ejecutar(programa: string, argumentos: string[], entrada?: string): Promise<Salida> {
  return new Promise((resolver, rechazar) => {
    const proceso = execFile(
      programa,
      argumentos,
      { env: entornoLimpio(), maxBuffer: TAMANO_MAXIMO_DE_SALIDA, windowsHide: true },
      (error, texto, salidaDeError) => {
        if (error && typeof error.code !== "number") {
          rechazar(new Error(`No se pudo ejecutar ${programa}: ${limpiarTexto(error.message)}`));
          return;
        }
        resolver({ codigo: error ? Number(error.code) : 0, texto, error: salidaDeError });
      },
    );
    proceso.stdin?.end(entrada ?? "");
  });
}

export class Contenedores {
  private readonly carpeta: string;

  constructor(
    private readonly ensayo: Ensayo,
    carpeta: string = carpetaDelEnsayo(),
  ) {
    if (!PROYECTO_DE_ENSAYO.test(ensayo.proyecto)) {
      throw new Error(`El proyecto de Compose «${ensayo.proyecto}» no es el de un ensayo.`);
    }
    this.carpeta = carpeta;
  }

  async compose(argumentos: string[], adicional?: string): Promise<string> {
    const salida = await this.intentar(argumentos, adicional);
    if (salida.codigo !== 0) {
      throw new Error(`docker compose ${argumentos[0]} terminó con el código ${salida.codigo}. ${limpiarTexto(salida.error).trim().slice(-400)}`);
    }
    return salida.texto;
  }

  intentar(argumentos: string[], adicional?: string): Promise<Salida> {
    return ejecutar("docker", [
      "compose",
      "-p",
      this.ensayo.proyecto,
      "--project-directory",
      RAIZ_DEL_REPOSITORIO,
      "--env-file",
      join(this.carpeta, ".env"),
      "-f",
      join(RAIZ_DEL_REPOSITORIO, "docker-compose.prod.yml"),
      "-f",
      join(this.carpeta, "complemento.yml"),
      ...(adicional ? ["-f", adicional] : []),
      ...argumentos,
    ]);
  }

  dentroDe(servicio: Servicio, orden: string): Promise<string> {
    return this.compose(["exec", "-T", servicio, "sh", "-c", orden]);
  }

  async sql(sentencia: string): Promise<string[]> {
    const salida = await this.compose([
      "exec",
      "-T",
      "db",
      "psql",
      "-U",
      USUARIO_DE_LA_BASE,
      "-d",
      this.ensayo.base,
      "-qAt",
      "-v",
      "ON_ERROR_STOP=1",
      "-c",
      sentencia,
    ]);
    return salida.split(/\r?\n/).filter((linea) => linea !== "");
  }

  async bloquearTabla(tabla: string, segundos: number): Promise<{ soltar: () => Promise<void> }> {
    const marca = `tipi-bloqueo-${process.pid}`;
    const sentencia = `SET application_name = '${marca}'; BEGIN; LOCK TABLE ${tabla} IN ACCESS EXCLUSIVE MODE; SELECT pg_sleep(${segundos}); COMMIT;`;
    const bloqueo = this.sql(sentencia).catch(() => []);
    const propio = `application_name = '${marca}'`;
    await this.hasta("el bloqueo de la tabla", 20_000, async () => {
      const [cuantos] = await this.sql(
        `SELECT count(*) FROM pg_locks l JOIN pg_stat_activity a USING (pid) WHERE a.${propio} AND l.relation = '${tabla}'::regclass AND l.granted`,
      );
      return cuantos === "1";
    });
    return {
      soltar: async () => {
        await this.sql(`SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE ${propio} AND pid <> pg_backend_pid()`);
        await bloqueo;
      },
    };
  }

  async encendidoDesde(...servicios: Servicio[]): Promise<Date> {
    const contenedores = (await this.compose(["ps", "-q", ...servicios])).split(/\r?\n/).filter((linea) => linea !== "");
    const { texto } = await ejecutar("docker", ["inspect", "--format", "{{.State.StartedAt}}", ...contenedores]);
    const inicios = texto.trim().split(/\r?\n/).map((linea) => Date.parse(linea));
    return new Date(Math.max(...inicios));
  }

  async detener(...servicios: Servicio[]): Promise<void> {
    await this.compose(["stop", ...servicios]);
  }

  async arrancarCon(variables: Record<string, string>): Promise<void> {
    const carpeta = join(this.carpeta, "adicionales");
    mkdirSync(carpeta, { recursive: true });
    const adicional = join(carpeta, `adicional-${process.pid}.yml`);
    const lineas = Object.entries(variables).map(([nombre, valor]) => `      ${nombre}: ${JSON.stringify(valor)}`);
    writeFileSync(adicional, ["services:", "  backend:", "    environment:", ...lineas, ""].join("\n"));
    try {
      await this.compose(["up", "-d", "--no-build", "--no-deps", "backend"], adicional);
    } finally {
      rmSync(adicional, { force: true });
    }
    await this.esperarApi();
  }

  async restablecer(): Promise<void> {
    await this.compose(["up", "-d", "--no-build", ...SERVICIOS]);
    await this.esperarApi();
    await this.esperarDireccion(`${this.ensayo.portal}/login`, "el portal");
    await this.esperarDireccion(`${this.ensayo.buzon}/api/v1/info`, "el buzón de pruebas");
  }

  esperarApi(): Promise<void> {
    return this.hasta(`la API en ${this.ensayo.api}`, PLAZO_DE_ARRANQUE, async () => {
      const respuesta = await fetch(new URL("/api/auth/me", this.ensayo.api)).catch(() => null);
      return respuesta?.status === SIN_SESION;
    });
  }

  async hasta(descripcion: string, plazo: number, condicion: () => Promise<boolean>): Promise<void> {
    const limite = Date.now() + plazo;
    while (!(await condicion())) {
      if (Date.now() > limite) {
        throw new Error(`Pasaron ${Math.round(plazo / 1000)} segundos sin ${descripcion}.`);
      }
      await esperarUnMomento(PAUSA_ENTRE_INTENTOS);
    }
  }

  private async esperarDireccion(direccion: string, descripcion: string): Promise<void> {
    const contexto = await request.newContext({ ignoreHTTPSErrors: true });
    try {
      await this.hasta(descripcion, PLAZO_DE_ARRANQUE, async () => {
        const respuesta = await contexto.get(direccion, { timeout: 10_000 }).catch(() => null);
        return respuesta?.ok() === true;
      });
    } finally {
      await contexto.dispose();
    }
  }
}

