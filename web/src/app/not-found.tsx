import type { Metadata } from "next";
import Link from "next/link";
import { PieLegal } from "@/components/legal/PieLegal";
import { EnlaceBoton } from "@/components/ui/EnlaceBoton";
import { Marca } from "@/components/ui/Marca";
import { SelectorTema } from "@/components/ui/SelectorTema";

export const metadata: Metadata = {
  title: "Página no encontrada",
};

export default function PaginaNoEncontrada() {
  return (
    <>
      <header className="border-b border-linea">
        <div className="contenedor flex h-16 items-center justify-between gap-6">
          <Marca />
          <SelectorTema />
        </div>
      </header>
      <main id="contenido" className="flex flex-1 items-center py-16 lg:py-24">
        <div className="contenedor">
          <p className="font-mono text-sm text-tenue">Error 404</p>
          <h1 className="mt-4 max-w-[20ch] text-seccion">No encontramos esta página</h1>
          <p className="mt-5 max-w-[52ch] text-tenue">
            La dirección puede estar mal escrita o la página ya no existe. Si llegaste desde el
            portal, vuelve a entrar desde su menú.
          </p>
          <div className="mt-10 flex flex-wrap items-center gap-x-8 gap-y-4">
            <EnlaceBoton href="/">Volver al inicio</EnlaceBoton>
            <Link
              href="/verificar"
              className="inline-flex min-h-11 items-center text-[0.9375rem] font-medium text-acento underline decoration-1 underline-offset-4"
            >
              Verificar un certificado
            </Link>
          </div>
        </div>
      </main>
      <PieLegal />
    </>
  );
}
