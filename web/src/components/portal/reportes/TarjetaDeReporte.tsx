import { Download } from "lucide-react";
import Link from "next/link";
import type { ReactNode } from "react";
import { AvisoDeResultado } from "@/components/portal/formularios/PiezasDeGestion";
import { BASE_BOTON, TAMANOS_BOTON, VARIANTES_BOTON } from "@/components/ui/estilos-boton";
import {
  MENSAJES_DE_AVISO,
  PARAMETRO_DE_DESCARGA,
  TITULOS_DE_REPORTE,
  idDeTarjeta,
  nombreParaDescargar,
  rutaDeDescarga,
  rutaDeReportes,
  type AvisoDeReporte,
  type FiltrosCompartidos,
  type Reporte,
} from "@/lib/portal/filtros-reportes";
import { SelectorDeFormato } from "./SelectorDeFormato";

type Props = {
  reporte: Reporte;
  descripcion: string;
  filtros: FiltrosCompartidos;
  aviso: AvisoDeReporte | null;
  ancha?: boolean;
  children?: ReactNode;
};

const ESTADO_SOLO_CON_CLUB = "[&:has(select[name=club]>option:first-child:checked)_[data-solo-con-club]]:hidden";

function CampoOculto({ nombre, valor }: { nombre: string; valor: string | number | null }) {
  return valor === null ? null : <input type="hidden" name={nombre} value={valor} />;
}

export function TarjetaDeReporte({ reporte, descripcion, filtros, aviso, ancha = false, children }: Props) {
  const id = idDeTarjeta(reporte);
  const idTitulo = `${id}-titulo`;
  const titulo = TITULOS_DE_REPORTE[reporte];

  return (
    <section
      id={id}
      aria-labelledby={idTitulo}
      className={`flex min-w-0 scroll-mt-24 flex-col rounded-pieza border border-linea p-5 sm:p-6 ${ancha ? "lg:col-span-2" : ""}`}
    >
      <h3 id={idTitulo} className="text-lg font-medium text-balance">
        {titulo}
      </h3>
      <p className={`mt-1.5 text-[0.9375rem] text-pretty text-tenue ${ancha ? "max-w-[75ch]" : "max-w-[60ch]"}`}>
        {descripcion}
      </p>
      {aviso ? (
        <AvisoDeResultado tono="error" className="mt-4">
          {MENSAJES_DE_AVISO[aviso]}{" "}
          <Link
            href={rutaDeReportes(filtros)}
            scroll={false}
            className="font-medium text-acento underline underline-offset-4"
          >
            Ocultar aviso
          </Link>
        </AvisoDeResultado>
      ) : null}
      <form
        method="get"
        action={rutaDeDescarga(reporte)}
        aria-labelledby={idTitulo}
        className={`mt-5 flex flex-1 flex-col gap-3 ${ESTADO_SOLO_CON_CLUB}`}
      >
        <CampoOculto nombre="periodo" valor={filtros.periodo} />
        <CampoOculto nombre="institucion" valor={filtros.institucion} />
        <CampoOculto nombre="desde" valor={filtros.desde} />
        <CampoOculto nombre="hasta" valor={filtros.hasta} />
        <input type="hidden" name={PARAMETRO_DE_DESCARGA} value="1" />
        {ancha ? (
          <>
            <div className="grid gap-3 lg:grid-cols-3 lg:gap-x-6">{children}</div>
            <div className="lg:max-w-[28rem]">
              <SelectorDeFormato />
            </div>
          </>
        ) : (
          <>
            {children}
            <SelectorDeFormato />
          </>
        )}
        <div className="mt-auto pt-4">
          <button
            type="submit"
            className={`${BASE_BOTON} ${TAMANOS_BOTON.normal} ${VARIANTES_BOTON.primario} w-full sm:w-auto`}
          >
            <Download aria-hidden="true" size={18} />
            Descargar
            <span className="sr-only"> {nombreParaDescargar(reporte)}</span>
          </button>
        </div>
      </form>
    </section>
  );
}
