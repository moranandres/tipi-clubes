"use client";

import { LogOut } from "lucide-react";
import { useState, type FormEvent } from "react";
import { Boton } from "@/components/ui/Boton";
import { RUTA_LOGIN } from "@/lib/sesion/cookie";

const RUTA_CIERRE = "/api/auth/cerrar-sesion";

export function BotonCerrarSesion() {
  const [saliendo, setSaliendo] = useState(false);

  async function cerrarSesion(evento: FormEvent<HTMLFormElement>) {
    evento.preventDefault();
    setSaliendo(true);
    const respuesta = await fetch(RUTA_CIERRE, { method: "POST" }).catch(() => null);
    if (respuesta?.ok) {
      window.location.replace(RUTA_LOGIN);
      return;
    }
    setSaliendo(false);
  }

  return (
    <form method="post" action={RUTA_CIERRE} onSubmit={cerrarSesion}>
      <Boton
        type="submit"
        funcionaSinJavaScript
        variante="secundario"
        cargando={saliendo}
        textoCargando="Saliendo"
      >
        <LogOut aria-hidden="true" size={16} />
        Salir
      </Boton>
    </form>
  );
}
