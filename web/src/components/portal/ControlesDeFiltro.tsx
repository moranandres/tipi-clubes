"use client";

import Link from "next/link";
import { ChevronDown, Filter, LoaderCircle, Search, X } from "lucide-react";
import { useEffect, useId, useRef, useState, type MouseEvent, type ReactNode } from "react";
import { Boton } from "@/components/ui/Boton";
import { CONTROL, ETIQUETA_CONTROL } from "@/components/ui/estilos-control";
import { useBusqueda } from "./Busqueda";

const ESPERA_AL_ESCRIBIR_MS = 350;
const LONGITUD_MAXIMA = 80;
const ICONO_EN_CAMPO = "pointer-events-none absolute top-1/2 -translate-y-1/2 text-tenue";
const FECHA_COMPLETA = /^\d{4}-\d{2}-\d{2}$/;

type FiltrosBasicos = { q: string; pagina: number };

export function useFiltrosEnUrl<F extends FiltrosBasicos>(
  filtros: F,
  rutaDe: (filtros: F) => string,
  vacios: F,
) {
  const { navegar } = useBusqueda();
  const [texto, setTexto] = useState(filtros.q);
  const [busquedaVista, setBusquedaVista] = useState(filtros.q);
  const [escribiendo, setEscribiendo] = useState(false);
  const deseados = useRef(filtros);
  const temporizador = useRef<ReturnType<typeof setTimeout> | null>(null);

  if (filtros.q !== busquedaVista) {
    setBusquedaVista(filtros.q);
    if (!escribiendo) {
      setTexto(filtros.q);
    }
  }

  useEffect(() => {
    deseados.current = filtros;
  }, [filtros]);

  useEffect(() => {
    return () => {
      if (temporizador.current) {
        clearTimeout(temporizador.current);
      }
    };
  }, []);

  function cancelarEspera() {
    if (temporizador.current) {
      clearTimeout(temporizador.current);
      temporizador.current = null;
    }
    setEscribiendo(false);
  }

  function aplicar(cambios: Partial<F>, reemplazar: boolean) {
    const siguientes = { ...deseados.current, ...cambios, pagina: 1 };
    deseados.current = siguientes;
    navegar(rutaDe(siguientes), { reemplazar, conservarPosicion: true });
  }

  function alEscribir(valor: string) {
    setTexto(valor);
    setEscribiendo(true);
    if (temporizador.current) {
      clearTimeout(temporizador.current);
    }
    temporizador.current = setTimeout(() => {
      temporizador.current = null;
      setEscribiendo(false);
      aplicar({ q: valor.trim() } as Partial<F>, true);
    }, ESPERA_AL_ESCRIBIR_MS);
  }

  function cambiar(cambios: Partial<F>) {
    cancelarEspera();
    aplicar({ ...cambios, q: texto.trim() }, false);
  }

  function enviar() {
    cancelarEspera();
    aplicar({ q: texto.trim() } as Partial<F>, true);
  }

  function quitar() {
    cancelarEspera();
    setTexto("");
    deseados.current = vacios;
    navegar(rutaDe(vacios), { conservarPosicion: true });
  }

  return { texto, alEscribir, cambiar, enviar, quitar, rutaSinFiltros: rutaDe(vacios) };
}

export function CampoDeBusqueda({
  etiqueta,
  texto,
  alEscribir,
  placeholder,
}: {
  etiqueta: string;
  texto: string;
  alEscribir: (valor: string) => void;
  placeholder?: string;
}) {
  const id = useId();
  const { pendiente } = useBusqueda();

  return (
    <div className="min-w-0 md:min-w-[16rem] md:flex-1">
      <label htmlFor={id} className={ETIQUETA_CONTROL}>
        {etiqueta}
      </label>
      <div className="relative mt-2">
        <Search aria-hidden="true" size={18} className={`${ICONO_EN_CAMPO} left-3.5`} />
        <input
          id={id}
          type="search"
          name="q"
          value={texto}
          onChange={(evento) => alEscribir(evento.target.value)}
          maxLength={LONGITUD_MAXIMA}
          autoComplete="off"
          spellCheck={false}
          placeholder={placeholder}
          className={`${CONTROL} h-11 pl-11 pr-11 [&::-webkit-search-cancel-button]:hidden`}
        />
        {pendiente ? (
          <LoaderCircle
            aria-hidden="true"
            size={18}
            className={`${ICONO_EN_CAMPO} right-3.5 animate-spin [animation-duration:600ms]`}
          />
        ) : null}
      </div>
    </div>
  );
}

export function Selector({
  nombre,
  etiqueta,
  valor,
  opciones,
  alCambiar,
  textoDeTodos,
  ayuda,
  className = "md:w-48",
}: {
  nombre: string;
  etiqueta: string;
  valor: string;
  opciones: { valor: string; texto: string }[];
  alCambiar: (valor: string) => void;
  textoDeTodos: string;
  ayuda?: string;
  className?: string;
}) {
  const id = useId();
  const idAyuda = `${id}-ayuda`;

  return (
    <>
      <div className={className}>
        <label htmlFor={id} className={ETIQUETA_CONTROL}>
          {etiqueta}
        </label>
        <div className="relative mt-2">
          <select
            id={id}
            name={nombre}
            value={valor}
            onChange={(evento) => alCambiar(evento.target.value)}
            aria-describedby={ayuda ? idAyuda : undefined}
            className={`${CONTROL} h-11 appearance-none truncate pr-10`}
          >
            <option value="">{textoDeTodos}</option>
            {opciones.map((opcion) => (
              <option key={opcion.valor} value={opcion.valor}>
                {opcion.texto}
              </option>
            ))}
          </select>
          <ChevronDown aria-hidden="true" size={18} className={`${ICONO_EN_CAMPO} right-3`} />
        </div>
      </div>
      {ayuda ? (
        <p id={idAyuda} className="-mt-2 text-sm text-tenue md:order-last md:basis-[calc(100%-10rem)] md:self-center">
          {ayuda}
        </p>
      ) : null}
    </>
  );
}

function esClicSimple(evento: MouseEvent<HTMLAnchorElement>): boolean {
  return (
    evento.button === 0 && !evento.metaKey && !evento.ctrlKey && !evento.shiftKey && !evento.altKey
  );
}

export function EnlaceDeFiltro({
  href,
  alPulsar,
  className,
  oculto = false,
  actual = false,
  children,
}: {
  href: string;
  alPulsar: () => void;
  className: string;
  oculto?: boolean;
  actual?: boolean;
  children: ReactNode;
}) {
  function alPulsarEnlace(evento: MouseEvent<HTMLAnchorElement>) {
    if (!esClicSimple(evento)) {
      return;
    }
    evento.preventDefault();
    alPulsar();
  }

  return (
    <Link
      href={href}
      prefetch={false}
      onClick={alPulsarEnlace}
      aria-current={actual || undefined}
      aria-hidden={oculto || undefined}
      tabIndex={oculto ? -1 : undefined}
      className={className}
    >
      {children}
    </Link>
  );
}

export function CamposConservados({
  valores,
}: {
  valores: Record<string, string | number | null | undefined>;
}) {
  return Object.entries(valores).map(([nombre, valor]) =>
    valor === null || valor === undefined || valor === "" ? null : (
      <input key={nombre} type="hidden" name={nombre} value={valor} />
    ),
  );
}

export function BotonAplicarFiltros() {
  return (
    <noscript>
      <Boton type="submit" variante="secundario" funcionaSinJavaScript className="w-full shrink-0 md:w-auto">
        <Filter aria-hidden="true" size={16} />
        Aplicar filtros
      </Boton>
    </noscript>
  );
}

export function BotonQuitarFiltros({
  visible,
  alPulsar,
  href,
}: {
  visible: boolean;
  alPulsar: () => void;
  href: string;
}) {
  return (
    <EnlaceDeFiltro
      href={href}
      alPulsar={alPulsar}
      oculto={!visible}
      className={`inline-flex h-11 shrink-0 select-none items-center justify-center gap-2 rounded-control px-3 text-[0.9375rem] font-medium text-tenue transition-[transform,background-color,color,opacity] duration-150 ease-salida hover:bg-superficie hover:text-tinta active:scale-[0.97] md:order-last ${visible ? "" : "pointer-events-none opacity-0"}`}
    >
      <X aria-hidden="true" size={16} />
      Quitar filtros
    </EnlaceDeFiltro>
  );
}

export function SelectorDeFecha({
  nombre,
  etiqueta,
  valor,
  minimo,
  maximo,
  alCambiar,
  className = "min-w-0 md:w-44",
}: {
  nombre: string;
  etiqueta: string;
  valor: string;
  minimo?: string;
  maximo?: string;
  alCambiar: (valor: string | null) => void;
  className?: string;
}) {
  const id = useId();
  const [texto, setTexto] = useState(valor);
  const [valorVisto, setValorVisto] = useState(valor);

  if (valor !== valorVisto) {
    setValorVisto(valor);
    setTexto(valor);
  }

  function alEscribir(siguiente: string) {
    setTexto(siguiente);
    if (siguiente === "" || FECHA_COMPLETA.test(siguiente)) {
      alCambiar(siguiente || null);
    }
  }

  return (
    <div className={className}>
      <label htmlFor={id} className={ETIQUETA_CONTROL}>
        {etiqueta}
      </label>
      <input
        id={id}
        type="date"
        name={nombre}
        value={texto}
        min={minimo}
        max={maximo}
        onChange={(evento) => alEscribir(evento.target.value)}
        className={`${CONTROL} cifras mt-2 h-11`}
      />
    </div>
  );
}
