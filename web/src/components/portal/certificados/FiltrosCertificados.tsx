"use client";

import type { FormEvent } from "react";
import {
  BotonAplicarFiltros,
  BotonQuitarFiltros,
  CamposConservados,
  CampoDeBusqueda,
  Selector,
  SelectorDeFecha,
  useFiltrosEnUrl,
} from "@/components/portal/ControlesDeFiltro";
import {
  FILTROS_DE_CERTIFICADOS_VACIOS,
  OPCIONES_DE_TIPO_DE_CERTIFICADO,
  hayFiltrosDeCertificados,
  rutaDeCertificados,
  type FiltrosCertificados as Filtros,
  type TipoCertificado,
} from "@/lib/portal/filtros-certificados";
import { ayudaDeClubes, type ClubesParaFiltro, type OpcionDeFormulario } from "@/lib/portal/opciones";

type Props = {
  filtros: Filtros;
  instituciones: OpcionDeFormulario[] | null;
  clubes: ClubesParaFiltro;
  minima: boolean;
};

export function FiltrosCertificados({ filtros, instituciones, clubes, minima }: Props) {
  const { texto, alEscribir, cambiar, enviar, quitar, rutaSinFiltros } = useFiltrosEnUrl(
    filtros,
    rutaDeCertificados,
    FILTROS_DE_CERTIFICADOS_VACIOS,
  );

  function alEnviar(evento: FormEvent<HTMLFormElement>) {
    evento.preventDefault();
    enviar();
  }

  return (
    <form
      role="search"
      aria-label="Filtros de certificados"
      onSubmit={alEnviar}
      className="mt-6 flex flex-col gap-4 md:flex-row md:flex-wrap md:items-end"
    >
      <CamposConservados valores={{ estado: filtros.estado }} />
      <CampoDeBusqueda
        etiqueta="Buscar"
        texto={texto}
        alEscribir={alEscribir}
        placeholder={minima ? "Código del estudiante o de verificación" : "Estudiante, título o código TIPI"}
      />
      {instituciones ? (
        <Selector
          nombre="institucion"
          etiqueta="Institución"
          valor={filtros.institucion ? String(filtros.institucion) : ""}
          opciones={instituciones}
          textoDeTodos="Todas"
          className="md:w-56"
          alCambiar={(valor) => cambiar({ institucion: valor ? Number(valor) : null, club: null })}
        />
      ) : null}
      <Selector
        nombre="club"
        etiqueta="Club"
        valor={filtros.club ? String(filtros.club) : ""}
        opciones={clubes.opciones}
        ayuda={ayudaDeClubes(clubes.hayMas, instituciones !== null && !filtros.institucion)}
        textoDeTodos="Todos"
        className="md:w-52"
        alCambiar={(valor) => cambiar({ club: valor ? Number(valor) : null })}
      />
      <Selector
        nombre="tipo"
        etiqueta="Tipo"
        valor={filtros.tipo ?? ""}
        opciones={OPCIONES_DE_TIPO_DE_CERTIFICADO}
        textoDeTodos="Todos"
        className="md:w-60"
        alCambiar={(valor) => cambiar({ tipo: valor ? (valor as TipoCertificado) : null })}
      />
      <div className="grid grid-cols-2 gap-3 md:contents">
        <SelectorDeFecha
          nombre="desde"
          etiqueta="Emitidos desde"
          valor={filtros.desde ?? ""}
          maximo={filtros.hasta ?? undefined}
          alCambiar={(valor) => cambiar({ desde: valor })}
        />
        <SelectorDeFecha
          nombre="hasta"
          etiqueta="Hasta"
          valor={filtros.hasta ?? ""}
          minimo={filtros.desde ?? undefined}
          alCambiar={(valor) => cambiar({ hasta: valor })}
        />
      </div>
      <BotonAplicarFiltros />
      <BotonQuitarFiltros
        visible={hayFiltrosDeCertificados(filtros)}
        alPulsar={quitar}
        href={rutaSinFiltros}
      />
    </form>
  );
}
