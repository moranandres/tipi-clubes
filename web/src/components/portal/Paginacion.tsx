"use client";

import Link from "next/link";
import { ArrowLeft, ArrowRight } from "lucide-react";
import type { MouseEvent, ReactNode } from "react";
import { BASE_BOTON, TAMANOS_BOTON, VARIANTES_BOTON } from "@/components/ui/estilos-boton";
import { useBusqueda } from "./Busqueda";

type Props = {
  etiqueta: string;
  pagina: number;
  totalPaginas: number;
  rutaAnterior: string | null;
  rutaSiguiente: string | null;
};

const ESTILO_DE_PASO = `${BASE_BOTON} ${TAMANOS_BOTON.normal} ${VARIANTES_BOTON.secundario}`;

function esClicSimple(evento: MouseEvent<HTMLAnchorElement>): boolean {
  return (
    evento.button === 0 && !evento.metaKey && !evento.ctrlKey && !evento.shiftKey && !evento.altKey
  );
}

function PasoDePagina({
  ruta,
  rel,
  children,
}: {
  ruta: string | null;
  rel: "prev" | "next";
  children: ReactNode;
}) {
  const { navegar } = useBusqueda();

  if (!ruta) {
    return (
      <span aria-disabled="true" className={`${ESTILO_DE_PASO} pointer-events-none opacity-50`}>
        {children}
      </span>
    );
  }

  function alPulsar(evento: MouseEvent<HTMLAnchorElement>) {
    if (!ruta || !esClicSimple(evento)) {
      return;
    }
    evento.preventDefault();
    navegar(ruta);
  }

  return (
    <Link href={ruta} rel={rel} prefetch={false} onClick={alPulsar} className={ESTILO_DE_PASO}>
      {children}
    </Link>
  );
}

export function Paginacion({ etiqueta, pagina, totalPaginas, rutaAnterior, rutaSiguiente }: Props) {
  if (totalPaginas <= 1) {
    return null;
  }

  return (
    <nav
      aria-label={etiqueta}
      className="mt-5 flex flex-wrap items-center justify-between gap-x-4 gap-y-3"
    >
      <p className="cifras text-[0.9375rem] text-tenue">
        Página {pagina} de {totalPaginas}
      </p>
      <div className="flex gap-2">
        <PasoDePagina ruta={rutaAnterior} rel="prev">
          <ArrowLeft aria-hidden="true" size={16} />
          Anterior
        </PasoDePagina>
        <PasoDePagina ruta={rutaSiguiente} rel="next">
          Siguiente
          <ArrowRight aria-hidden="true" size={16} />
        </PasoDePagina>
      </div>
    </nav>
  );
}
