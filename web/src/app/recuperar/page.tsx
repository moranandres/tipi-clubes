import type { Metadata } from "next";
import { FormularioRecuperacion } from "@/components/acceso/FormularioRecuperacion";
import { MarcoDeAcceso } from "@/components/acceso/MarcoDeAcceso";

export const metadata: Metadata = {
  title: "Recuperar contraseña",
  description:
    "Recupera el acceso a tu cuenta del portal TIPI 3.0 con un enlace que llega a tu correo, vence en 30 minutos y sirve una sola vez.",
  robots: { index: false, follow: false },
};

export default function PaginaRecuperar() {
  return (
    <MarcoDeAcceso
      idTitulo="titulo-recuperar"
      titulo="Recuperar contraseña"
      descripcion={
        <p>
          Escribe el usuario o el correo de tu cuenta. Te enviaremos un enlace para definir una
          contraseña nueva; vence en 30 minutos y solo sirve una vez.
        </p>
      }
      vuelta={{ href: "/login", texto: "Volver al acceso" }}
    >
      <FormularioRecuperacion idTitulo="titulo-recuperar" />
    </MarcoDeAcceso>
  );
}
