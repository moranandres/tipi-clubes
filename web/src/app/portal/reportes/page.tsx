import type { Metadata } from "next";
import { CalendarX, CircleAlert, Info } from "lucide-react";
import { Suspense } from "react";
import { AvisoDeLista } from "@/components/portal/AvisoDeLista";
import { BotonReintentar, ProveedorDeBusqueda, ZonaDeResultados } from "@/components/portal/Busqueda";
import { EsqueletoFiltros } from "@/components/portal/ControlesDeFiltro";
import { FiltrosDePeriodo } from "@/components/portal/FiltrosDePeriodo";
import { AvisoDeResultado } from "@/components/portal/formularios/PiezasDeGestion";
import { FormulariosDeReportes } from "@/components/portal/reportes/FormulariosDeReportes";
import type { ClubesDelAlcance } from "@/components/portal/reportes/SelectorDeClub";
import { consultarOpcionesDeClubes } from "@/lib/api/actividades";
import { listarInstitucionesParaFiltro, listarPeriodos } from "@/lib/api/clubes";
import {
  MENSAJES_DE_AVISO,
  RUTA_REPORTES,
  comoFiltrosDePeriodo,
  leerAviso,
  leerFiltrosCompartidos,
  type FiltrosCompartidos,
} from "@/lib/portal/filtros-reportes";
import { tieneAlcanceGlobal } from "@/lib/portal/menu";
import { opcionesConNombre } from "@/lib/portal/opciones";
import type { ParametrosDeBusqueda } from "@/lib/portal/parametros";
import { esDocente, soloVeDatosMinimos } from "@/lib/portal/permisos";
import { fechaCorta } from "@/lib/portal/tiempo";
import { exigirSesion } from "@/lib/sesion/usuario";

export const metadata: Metadata = {
  title: "Reportes",
};

type PropsConParametros = {
  parametros: Promise<ParametrosDeBusqueda>;
};

type Registro = { id?: number; nombre?: string };

const NOTA_DATOS_MINIMOS = "Los reportes que incluyen estudiantes muestran solo su código, sin nombres.";
const NOTA_DOCENTE = "Solo verás los clubes que coordinas.";
const LIMITE_DE_OPCIONES = 50;

function buscar<T extends Registro>(registros: readonly T[] | null, id: number | null): T | undefined {
  return id === null ? undefined : registros?.find((registro) => registro.id === id);
}

async function Filtros({ parametros }: PropsConParametros) {
  const filtros = leerFiltrosCompartidos(await parametros);
  const usuario = await exigirSesion();
  const [periodos, instituciones] = await Promise.all([
    listarPeriodos(),
    tieneAlcanceGlobal(usuario?.rol) ? listarInstitucionesParaFiltro() : null,
  ]);

  return (
    <FiltrosDePeriodo
      etiqueta="Alcance de los reportes"
      ruta={RUTA_REPORTES}
      filtros={comoFiltrosDePeriodo(filtros)}
      periodos={opcionesConNombre(periodos ?? [])}
      instituciones={instituciones ? opcionesConNombre(instituciones) : null}
      conFechas
    />
  );
}

function rangoLegible({ desde, hasta }: FiltrosCompartidos): string {
  if (desde && hasta) {
    return `del ${fechaCorta(desde)} al ${fechaCorta(hasta)}`;
  }
  if (desde) {
    return `desde el ${fechaCorta(desde)}`;
  }
  return hasta ? `hasta el ${fechaCorta(hasta)}` : "todo el período";
}

function NotaDeRol({ rol }: { rol?: string }) {
  const nota = soloVeDatosMinimos(rol) ? NOTA_DATOS_MINIMOS : esDocente(rol) ? NOTA_DOCENTE : null;
  if (!nota) {
    return null;
  }
  return (
    <p className="flex items-start gap-2.5 text-[0.9375rem]">
      <Info aria-hidden="true" size={18} className="mt-0.5 shrink-0 text-acento" />
      <span className="min-w-0">{nota}</span>
    </p>
  );
}

async function Contenido({ parametros }: PropsConParametros) {
  const consulta = await parametros;
  const leidos = leerFiltrosCompartidos(consulta);
  const { aviso, reporte } = leerAviso(consulta);
  const usuario = await exigirSesion();
  const global = tieneAlcanceGlobal(usuario?.rol);
  const [periodos, instituciones] = await Promise.all([
    listarPeriodos(),
    global && leidos.institucion ? listarInstitucionesParaFiltro() : null,
  ]);

  if (periodos && periodos.length === 0) {
    return (
      <AvisoDeLista icono={<CalendarX size={20} />} titulo="Todavía no hay períodos académicos">
        Los reportes se calculan por período. Cuando el administrador registre el primero, podrás descargarlos aquí.
      </AvisoDeLista>
    );
  }

  const periodoElegido = buscar(periodos, leidos.periodo);
  const institucionElegida = global ? buscar(instituciones, leidos.institucion) : undefined;
  const listaDeInstitucionesCompleta = (instituciones?.length ?? 0) >= LIMITE_DE_OPCIONES;
  const filtros: FiltrosCompartidos = {
    ...leidos,
    periodo: periodoElegido || !periodos ? leidos.periodo : null,
    institucion: global && (institucionElegida || listaDeInstitucionesCompleta) ? leidos.institucion : null,
  };
  const periodoVigente = periodos?.find((periodo) => periodo.activo);
  const periodoDeClubes = filtros.periodo ?? periodoVigente?.id ?? null;
  const necesitaInstitucion = global && !filtros.institucion;

  const respuestaDeClubes =
    periodos && !necesitaInstitucion ? await consultarOpcionesDeClubes(filtros.institucion, periodoDeClubes) : null;
  const clubes: ClubesDelAlcance = necesitaInstitucion
    ? { tipo: "elige-institucion" }
    : respuestaDeClubes
      ? {
          tipo: "lista",
          opciones: opcionesConNombre(respuestaDeClubes.opciones ?? []),
          hayMas: Boolean(respuestaDeClubes.hayMas),
        }
      : { tipo: "no-disponible" };

  const nombreDePeriodo = periodoElegido?.nombre ?? (periodoVigente ? `${periodoVigente.nombre} (vigente)` : null);
  const alcance = [
    nombreDePeriodo ? `Período ${nombreDePeriodo}` : null,
    global
      ? (institucionElegida?.nombre ?? (filtros.institucion ? "La institución elegida" : "Todas las instituciones"))
      : null,
    rangoLegible(filtros),
  ].filter(Boolean);

  return (
    <div className="flex min-w-0 flex-col gap-6">
      {!periodos ? (
        <AvisoDeLista
          urgente
          icono={<CircleAlert size={20} />}
          titulo="No pudimos cargar los períodos"
          accion={<BotonReintentar />}
        >
          El servidor de TIPI 3.0 no respondió. Aún puedes descargar los reportes del período vigente.
        </AvisoDeLista>
      ) : clubes.tipo === "no-disponible" ? (
        <AvisoDeLista icono={<CircleAlert size={20} />} titulo="No pudimos cargar los clubes" accion={<BotonReintentar />}>
          Los reportes consolidados siguen disponibles. Para elegir un club, reintenta en unos segundos.
        </AvisoDeLista>
      ) : null}
      {periodos && !filtros.periodo && !periodoVigente ? (
        <AvisoDeLista icono={<CalendarX size={20} />} titulo="No hay un período vigente">
          Elige un período en la barra de filtros para descargar los reportes.
        </AvisoDeLista>
      ) : null}
      {aviso && !reporte ? (
        <AvisoDeResultado tono="error" className="">
          {MENSAJES_DE_AVISO[aviso]}
        </AvisoDeResultado>
      ) : null}
      <div className="flex flex-col gap-2">
        <p className="text-[0.9375rem] text-tenue">
          <span className="font-medium text-tinta">Se descargará con: </span>
          {alcance.join(" · ")}.
        </p>
        <NotaDeRol rol={usuario?.rol} />
      </div>
      <FormulariosDeReportes filtros={filtros} clubes={clubes} aviso={aviso} reporteConAviso={reporte} />
    </div>
  );
}

function EsqueletoReportes() {
  return (
    <div aria-busy="true">
      <p className="sr-only" role="status">
        Preparando los reportes.
      </p>
      <div aria-hidden="true" className="motion-safe:animate-pulse">
        <div className="flex h-6 items-center">
          <div className="h-3.5 w-80 max-w-full rounded-full bg-superficie" />
        </div>
        <div className="mt-6 grid gap-6 lg:grid-cols-2">
          {[0, 1, 2, 3].map((indice) => (
            <div key={indice} className="h-[22rem] rounded-pieza border border-linea p-5 sm:p-6">
              <div className="h-5 w-48 rounded-full bg-superficie" />
              <div className="mt-3 h-3.5 w-full max-w-sm rounded-full bg-superficie" />
              <div className="mt-8 h-12 rounded-control bg-superficie" />
              <div className="mt-8 h-12 rounded-control bg-superficie" />
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}

export default function PaginaReportes({ searchParams }: PageProps<"/portal/reportes">) {
  return (
    <div className="mx-auto w-full max-w-[78rem] px-4 py-8 sm:px-6 lg:px-10 lg:py-10">
      <h1 className="text-3xl font-medium tracking-tight">Reportes</h1>
      <p className="mt-3 max-w-[70ch] text-tenue">
        Descarga en PDF u hoja de cálculo el seguimiento, la asistencia, la matrícula y los certificados. Cada archivo
        respeta tu alcance: solo incluye las instituciones, los clubes y los datos de estudiantes que tu rol puede ver.
      </p>
      <ProveedorDeBusqueda>
        <Suspense fallback={<EsqueletoFiltros anchos={["md:w-64", "md:w-64", "md:w-44", "md:w-44"]} />}>
          <Filtros parametros={searchParams} />
        </Suspense>
        <div className="mt-8">
          <ZonaDeResultados>
            <Suspense fallback={<EsqueletoReportes />}>
              <Contenido parametros={searchParams} />
            </Suspense>
          </ZonaDeResultados>
        </div>
      </ProveedorDeBusqueda>
    </div>
  );
}
