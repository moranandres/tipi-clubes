import type { Contenedores } from "./contenedores.ts";
import { esperarUnMomento } from "./contenedores.ts";

export interface Acceso {
  hora: string;
  metodo: string;
  ruta: string;
  codigo: number;
  linea: string;
}

const ARCHIVOS = "/tmp/accesos/access_log.*.log";
const FORMATO = /^(\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3}) ([A-Z]+) (\S+) (\d{3})$/;
const PLAZO = 20_000;
const PAUSA = 250;

function leerLinea(linea: string): Acceso | null {
  const partes = FORMATO.exec(linea.trim());
  if (!partes) {
    return null;
  }
  const [, hora = "", metodo = "", ruta = "", codigo = ""] = partes;
  return { hora, metodo, ruta, codigo: Number(codigo), linea: linea.trim() };
}

export class Accesos {
  constructor(private readonly contenedores: Contenedores) {}

  async marcar(): Promise<number> {
    const cuenta = Number((await this.contenedores.dentroDe("backend", `cat ${ARCHIVOS} | wc -l`)).trim());
    if (!Number.isInteger(cuenta) || cuenta === 0) {
      throw new Error("El registro de accesos de la API está vacío. Monte otra vez el ensayo con preparar-ensayo.ps1.");
    }
    return cuenta;
  }

  async desde(marca: number): Promise<Acceso[]> {
    const texto = await this.contenedores.dentroDe("backend", `cat ${ARCHIVOS} | tail -n +${marca + 1}`);
    return texto.split("\n").map(leerLinea).filter((acceso) => acceso !== null);
  }

  async esperar(marca: number, metodo: string, ruta: string | RegExp): Promise<Acceso[]> {
    const limite = Date.now() + PLAZO;
    for (;;) {
      const encontrados = (await this.desde(marca)).filter(
        (acceso) => acceso.metodo === metodo && (typeof ruta === "string" ? acceso.ruta === ruta : ruta.test(acceso.ruta)),
      );
      if (encontrados.length > 0 || Date.now() > limite) {
        return encontrados;
      }
      await esperarUnMomento(PAUSA);
    }
  }

  async ultimo(metodo: string, ruta: string): Promise<Acceso | undefined> {
    return (await this.desde(0)).filter((acceso) => acceso.metodo === metodo && acceso.ruta === ruta).at(-1);
  }
}
