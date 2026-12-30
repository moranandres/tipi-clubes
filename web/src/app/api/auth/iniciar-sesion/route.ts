import { NextResponse, type NextRequest } from "next/server";
import { guardarSesion } from "@/lib/sesion/cookie";
import { iniciarSesionEnElServidor } from "@/lib/sesion/inicio";
import { esMismoOrigen } from "@/lib/sesion/peticion";

function campoDeTexto(cuerpo: unknown, nombre: string): string {
  if (typeof cuerpo !== "object" || cuerpo === null) {
    return "";
  }
  const valor = (cuerpo as Record<string, unknown>)[nombre];
  return typeof valor === "string" ? valor : "";
}

export async function POST(request: NextRequest) {
  if (!esMismoOrigen(request)) {
    return NextResponse.json({ mensaje: "Origen no permitido." }, { status: 403 });
  }

  const cuerpo: unknown = await request.json().catch(() => null);
  const inicio = await iniciarSesionEnElServidor(
    campoDeTexto(cuerpo, "identificador").trim(),
    campoDeTexto(cuerpo, "password"),
  );

  if (inicio.estado === "rechazada") {
    return NextResponse.json(
      { mensaje: inicio.mensaje },
      {
        status: inicio.codigo,
        headers: inicio.minutosDeEspera
          ? { "Retry-After": String(inicio.minutosDeEspera * 60) }
          : undefined,
      },
    );
  }

  const respuesta = NextResponse.json({ usuario: inicio.usuario });
  guardarSesion(respuesta.cookies, inicio.token, inicio.duracionSegundos);
  return respuesta;
}
