import { esperarUnMomento } from "./contenedores.ts";
import type { Ensayo } from "./ensayo.ts";
import { reservar } from "./reserva.ts";

export interface Correo {
  id: string;
  asunto: string;
  remitente: string;
  destinatarios: string[];
  fecha: Date;
  texto: string;
  html: string;
}

interface ResumenDeCorreo {
  ID: string;
  Created: string;
  Subject: string;
  To: { Address: string }[] | null;
}

interface CorreoCompleto {
  ID: string;
  Subject: string;
  From: { Address: string };
  To: { Address: string }[] | null;
  Text: string;
  HTML: string;
}

export const ASUNTO_DE_RECUPERACION = "TIPI 3.0 - Recuperación de contraseña";

const PLAZO = 30_000;
const PAUSA = 500;
const MARGEN_DEL_RELOJ = 2_000;
const TOPE_DE_CORREOS = 200;
const TOKEN_DEL_ENLACE = /#token=([\w.~-]+)/;

export class Buzon {
  constructor(private readonly ensayo: Ensayo) {}

  private async leer<T>(ruta: string): Promise<T> {
    const respuesta = await fetch(new URL(ruta, this.ensayo.buzon));
    if (!respuesta.ok) {
      throw new Error(`El buzón de pruebas respondió con el código ${respuesta.status}.`);
    }
    return (await respuesta.json()) as T;
  }

  async correos(destinatario: string, asunto: string, desde: Date): Promise<Correo[]> {
    const consulta = new URLSearchParams({ query: `to:"${destinatario}"`, limit: String(TOPE_DE_CORREOS) });
    const { messages } = await this.leer<{ messages: ResumenDeCorreo[] }>(`/api/v1/search?${consulta}`);
    const elegidos = messages.filter(
      (correo) =>
        correo.Subject === asunto &&
        Date.parse(correo.Created) >= desde.getTime() - MARGEN_DEL_RELOJ &&
        correo.To?.some(({ Address }) => Address.toLowerCase() === destinatario.toLowerCase()),
    );
    const completos = await Promise.all(
      elegidos.map(async ({ ID, Created }) => {
        const correo = await this.leer<CorreoCompleto>(`/api/v1/message/${ID}`);
        reservar(TOKEN_DEL_ENLACE.exec(correo.Text)?.[1], TOKEN_DEL_ENLACE.exec(correo.HTML)?.[1]);
        return {
          id: ID,
          asunto: correo.Subject,
          remitente: correo.From.Address,
          destinatarios: (correo.To ?? []).map(({ Address }) => Address),
          fecha: new Date(Created),
          texto: correo.Text,
          html: correo.HTML,
        };
      }),
    );
    return completos.sort((uno, otro) => uno.fecha.getTime() - otro.fecha.getTime());
  }

  async total(): Promise<number> {
    return (await this.leer<{ total: number }>("/api/v1/messages?limit=1")).total;
  }

  async esperar(destinatario: string, asunto: string, desde: Date, cuantos = 1): Promise<Correo[]> {
    const limite = Date.now() + PLAZO;
    for (;;) {
      const encontrados = await this.correos(destinatario, asunto, desde);
      if (encontrados.length >= cuantos || Date.now() > limite) {
        return encontrados;
      }
      await esperarUnMomento(PAUSA);
    }
  }
}

export function enlaceDe(correo: Correo): { enlace: string; token: string } {
  const enlace = /https?:\/\/\S+#token=[\w.~-]+/.exec(correo.texto)?.[0];
  const token = enlace ? TOKEN_DEL_ENLACE.exec(enlace)?.[1] : undefined;
  if (!enlace || !token) {
    throw new Error("El correo no trae el enlace de recuperación.");
  }
  reservar(token);
  return { enlace, token };
}
