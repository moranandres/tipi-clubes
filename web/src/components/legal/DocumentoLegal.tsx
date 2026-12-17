import type { ReactNode } from "react";
import { PieLegal } from "@/components/legal/PieLegal";
import { Marca } from "@/components/ui/Marca";
import { SelectorTema } from "@/components/ui/SelectorTema";
import { VIGENCIA_LEGAL } from "@/lib/legal";

export type SeccionLegal = {
  id: string;
  titulo: string;
  contenido: ReactNode;
};

type Props = {
  titulo: string;
  presentacion: ReactNode;
  secciones: SeccionLegal[];
};

const ESTILO_TEXTO =
  "flex flex-col gap-4 text-[1.0625rem] leading-[1.65] [&_a]:font-medium [&_a]:text-acento [&_a]:underline [&_a]:decoration-1 [&_a]:underline-offset-4 [&_li]:pl-1 [&_li]:text-pretty [&_li]:marker:text-tenue [&_strong]:font-medium [&_ul]:flex [&_ul]:list-disc [&_ul]:flex-col [&_ul]:gap-2 [&_ul]:pl-5";

export function DocumentoLegal({ titulo, presentacion, secciones }: Props) {
  return (
    <>
      <header className="border-b border-linea">
        <div className="contenedor flex h-16 items-center justify-between gap-6">
          <Marca />
          <SelectorTema />
        </div>
      </header>
      <main id="contenido" className="flex-1 py-16 lg:py-24">
        <div className="contenedor grid gap-12 lg:grid-cols-12 lg:gap-6">
          <div className="lg:col-span-4">
            <div className="lg:sticky lg:top-10">
              <h1 className="text-seccion">{titulo}</h1>
              <p className="mt-4 text-sm text-tenue">
                Vigente desde el{" "}
                <time dateTime={VIGENCIA_LEGAL.fecha} className="text-tinta">
                  {VIGENCIA_LEGAL.texto}
                </time>
              </p>
              <nav aria-labelledby="titulo-indice" className="mt-10">
                <h2 id="titulo-indice" className="text-sm font-medium text-tenue">
                  En esta página
                </h2>
                <ol className="mt-3 flex flex-col gap-1 border-l border-linea text-[0.9375rem]">
                  {secciones.map((seccion) => (
                    <li key={seccion.id}>
                      <a
                        href={`#${seccion.id}`}
                        className="-ml-px flex min-h-11 items-center lg:min-h-8 border-l border-transparent pl-4 text-tenue transition-colors duration-150 ease-salida hover:border-tinta hover:text-tinta"
                      >
                        {seccion.titulo}
                      </a>
                    </li>
                  ))}
                </ol>
              </nav>
            </div>
          </div>
          <article className="lg:col-span-7 lg:col-start-6">
            <div className={`max-w-[60ch] rounded-pieza bg-superficie p-6 sm:p-8 ${ESTILO_TEXTO}`}>
              {presentacion}
            </div>
            <div className="mt-14 flex max-w-[60ch] flex-col gap-14">
              {secciones.map((seccion) => (
                <section
                  key={seccion.id}
                  id={seccion.id}
                  aria-labelledby={`titulo-${seccion.id}`}
                  className="scroll-mt-10"
                >
                  <h2
                    id={`titulo-${seccion.id}`}
                    className="text-2xl font-medium tracking-tight [font-stretch:96%]"
                  >
                    {seccion.titulo}
                  </h2>
                  <div className={`mt-5 ${ESTILO_TEXTO}`}>{seccion.contenido}</div>
                </section>
              ))}
            </div>
          </article>
        </div>
      </main>
      <PieLegal />
    </>
  );
}
