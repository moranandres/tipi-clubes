import Link from "next/link";
import { KeyRound } from "lucide-react";
import { BotonCerrarSesion } from "@/components/portal/BotonCerrarSesion";
import { AvisoDeCambioAjeno } from "@/components/portal/formularios/AvisoDeCambioAjeno";
import { MenuLateral } from "@/components/portal/MenuLateral";
import { MenuMovil } from "@/components/portal/MenuMovil";
import { Redireccion } from "@/components/portal/Redireccion";
import { Marca } from "@/components/ui/Marca";
import { SelectorTema } from "@/components/ui/SelectorTema";
import { seccionesParaRol } from "@/lib/portal/menu";
import { RUTA_CAMBIO_DE_CLAVE, RUTA_SESION_EXPIRADA } from "@/lib/sesion/cookie";
import { exigirSesion, leerSesion, nombreDeRol } from "@/lib/sesion/usuario";

export const instant = false;

async function MenuDeEscritorio() {
  const usuario = await exigirSesion();
  return <MenuLateral secciones={seccionesParaRol(usuario?.rol)} identificador="escritorio" />;
}

async function MenuDeTelefono() {
  const usuario = await exigirSesion();
  return <MenuMovil secciones={seccionesParaRol(usuario?.rol)} />;
}

async function UsuarioEnCabecera() {
  const usuario = await exigirSesion();

  if (!usuario) {
    return <p className="hidden text-sm text-aviso sm:block">Sesión sin verificar</p>;
  }

  return (
    <div className="hidden min-w-0 text-right leading-tight sm:block">
      <p className="max-w-[16rem] truncate text-[0.9375rem] font-medium">
        {usuario.nombres} {usuario.apellidos}
      </p>
      <p className="max-w-[16rem] truncate text-sm text-tenue">{nombreDeRol(usuario.rol)}</p>
    </div>
  );
}

export default async function LayoutPortal({ children }: LayoutProps<"/portal">) {
  const sesion = await leerSesion();

  if (sesion.estado === "ausente") {
    return <Redireccion destino={RUTA_SESION_EXPIRADA} />;
  }

  if (sesion.estado === "activa" && sesion.usuario.debeCambiarPassword) {
    return <Redireccion destino={RUTA_CAMBIO_DE_CLAVE} />;
  }

  return (
    <div className="flex min-h-dvh flex-1">
      <aside className="sticky top-0 hidden h-dvh w-[17rem] shrink-0 flex-col border-r border-linea lg:flex">
        <div className="flex h-16 shrink-0 items-center border-b border-linea px-6">
          <Marca href="/portal" etiqueta="Portal" />
        </div>
        <MenuDeEscritorio />
      </aside>
      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-30 border-b border-linea bg-fondo/85 backdrop-blur-md">
          <div className="flex h-16 items-center gap-3 px-3 sm:px-6 lg:px-10">
            <div className="flex items-center gap-2 lg:hidden">
              <MenuDeTelefono />
              <Marca href="/portal" />
            </div>
            <div className="ml-auto flex min-w-0 items-center gap-2">
              <UsuarioEnCabecera />
              <SelectorTema className="sm:ml-2" />
              <Link
                href={RUTA_CAMBIO_DE_CLAVE}
                aria-label="Cambiar contraseña"
                title="Cambiar contraseña"
                className="grid size-11 shrink-0 select-none place-items-center rounded-control text-tenue transition-[transform,background-color,color] duration-150 ease-salida hover:bg-superficie hover:text-tinta active:scale-[0.97]"
              >
                <KeyRound aria-hidden="true" size={18} />
              </Link>
              <BotonCerrarSesion />
            </div>
          </div>
        </header>
        <main id="contenido" className="flex-1">
          <AvisoDeCambioAjeno />
          {children}
        </main>
      </div>
    </div>
  );
}
