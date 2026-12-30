"use client";

import { useEffect, useRef, useState, useTransition } from "react";

export type ListaConsultada<T> = { ok: true; lista: T } | { ok: false; mensaje: string };

type Lista<T> = { de: string; lista: T };

type Opciones<T> = {
  elegido: string;
  inicial: Lista<T>;
  vacia: T;
  consultar: (elegido: string) => Promise<ListaConsultada<T>>;
  mensajeDeFallo: string;
};

function useAlMostrar(accion: () => void) {
  const vigente = useRef(accion);

  useEffect(() => {
    vigente.current = accion;
  });

  useEffect(() => {
    vigente.current();
  }, []);
}

export function useListaDeEleccion<T>({ elegido, inicial, vacia, consultar, mensajeDeFallo }: Opciones<T>) {
  const turno = useRef(0);
  const [consultada, setConsultada] = useState<Lista<T> | null>(null);
  const [aviso, setAviso] = useState<string | undefined>();
  const [cargando, iniciarCarga] = useTransition();

  const propia = consultada?.de === elegido ? consultada : null;
  const delServidor = inicial.de === elegido ? inicial : null;

  async function traer(eleccion: string, enSilencio: boolean) {
    turno.current += 1;
    const actual = turno.current;
    const resultado = await consultar(eleccion).catch(() => null);
    if (actual !== turno.current) {
      return;
    }
    if (resultado?.ok) {
      setConsultada({ de: eleccion, lista: resultado.lista });
      setAviso(undefined);
      return;
    }
    if (!enSilencio) {
      setAviso(resultado?.mensaje ?? mensajeDeFallo);
    }
  }

  function vaciar() {
    turno.current += 1;
    setConsultada(null);
    setAviso(undefined);
  }

  function elegir(eleccion: string) {
    vaciar();
    if (eleccion) {
      iniciarCarga(() => traer(eleccion, false));
    }
  }

  useAlMostrar(() => {
    if (!elegido || (delServidor && !propia)) {
      return;
    }
    if (propia) {
      void traer(elegido, true);
      return;
    }
    iniciarCarga(() => traer(elegido, false));
  });

  return { lista: (propia ?? delServidor)?.lista ?? vacia, aviso, cargando, elegir, vaciar };
}
