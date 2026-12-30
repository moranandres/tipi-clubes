"use client";

import { unstable_rethrow, useRouter } from "next/navigation";
import { useEffect, useLayoutEffect, useRef, useState, useTransition, type KeyboardEvent } from "react";
import {
  MENSAJE_SIN_CONEXION,
  accionFallida,
  type ErroresDeCampos,
  type ResultadoDeAccion,
} from "@/lib/acciones/resultado";
import { anunciarCambioAjeno } from "@/lib/portal/cambios-ajenos";
import { mismoTexto, ponerCamposAlDia, type GruposDeCampos } from "@/lib/portal/campos-al-dia";

export type Aviso = {
  tipo: "exito" | "error";
  texto: string;
  detalles: string[];
  clave: number;
};

export function useAlOcultar(limpiar: () => void) {
  const vigente = useRef(limpiar);

  useEffect(() => {
    vigente.current = limpiar;
  });

  useLayoutEffect(() => {
    return () => {
      vigente.current();
    };
  }, []);
}

function useAnuncioDeCambioAjeno(hayConflicto: boolean) {
  useEffect(() => (hayConflicto ? anunciarCambioAjeno() : undefined), [hayConflicto]);
}

export function useCampos<D extends Record<string, string>>(
  iniciales: D,
  vinculados: GruposDeCampos<D> = [],
  dependientes: GruposDeCampos<D> = vinculados,
) {
  const [valores, setValores] = useState(iniciales);
  const [conocidos, setConocidos] = useState(iniciales);
  const [enConflicto, setEnConflicto] = useState<readonly (keyof D)[]>([]);
  const [errores, setErrores] = useState<Partial<Record<keyof D, string>>>({});

  if (Object.keys(iniciales).some((campo) => iniciales[campo] !== conocidos[campo])) {
    const alDia = ponerCamposAlDia(valores, conocidos, iniciales, dependientes, enConflicto);
    setConocidos(iniciales);
    setValores(alDia.valores);
    setEnConflicto(alDia.enConflicto);
    setErrores((previos) => {
      const siguientes = { ...previos };
      for (const campo of Object.keys(previos) as (keyof D)[]) {
        if (alDia.valores[campo] !== valores[campo]) {
          siguientes[campo] = undefined;
        }
      }
      return siguientes;
    });
  }

  useAnuncioDeCambioAjeno(enConflicto.some((campo) => !mismoTexto(valores[campo], conocidos[campo])));

  function cambiar(campo: keyof D, valor: string) {
    const afectados = [
      campo,
      ...vinculados.filter((grupo) => grupo.includes(campo)).flat(),
    ];
    setValores((previos) => ({ ...previos, [campo]: valor }));
    setErrores((previos) => {
      if (!afectados.some((afectado) => previos[afectado])) {
        return previos;
      }
      const siguientes = { ...previos };
      for (const afectado of afectados) {
        siguientes[afectado] = undefined;
      }
      return siguientes;
    });
  }

  return { valores, errores, cambiar, setValores, setErrores };
}

export function useValorGuardado<T>(guardado: T, claveDe: (valor: T) => string) {
  const [valor, setValor] = useState(guardado);
  const [conocido, setConocido] = useState(guardado);
  const [enConflicto, setEnConflicto] = useState(false);

  if (claveDe(guardado) !== claveDe(conocido)) {
    const seConserva = claveDe(valor) !== claveDe(conocido) && claveDe(valor) !== claveDe(guardado);
    setConocido(guardado);
    setEnConflicto(seConserva);
    if (!seConserva) {
      setValor(guardado);
    }
  }

  useAnuncioDeCambioAjeno(enConflicto && claveDe(valor) !== claveDe(conocido));

  return [valor, setValor] as const;
}

export function claveDeLista(ids: readonly number[]): string {
  return [...ids].sort((uno, otro) => uno - otro).join(",");
}

export function useEnvio() {
  const router = useRouter();
  const [pendiente, iniciar] = useTransition();
  const [aviso, setAviso] = useState<Aviso | null>(null);

  useAlOcultar(() => setAviso(null));

  function enviar(
    tarea: () => Promise<ResultadoDeAccion>,
    alTerminar: (resultado: ResultadoDeAccion) => void,
  ) {
    iniciar(async () => {
      let resultado: ResultadoDeAccion;
      try {
        resultado = await tarea();
      } catch (error) {
        unstable_rethrow(error);
        resultado = accionFallida(MENSAJE_SIN_CONEXION);
      }
      alTerminar(resultado);
    });
  }

  function navegar(destino: string) {
    iniciar(() => {
      router.push(destino);
    });
  }

  function avisar(tipo: Aviso["tipo"], texto: string, detalles: string[] = []) {
    setAviso({ tipo, texto, detalles, clave: Date.now() });
  }

  function limpiarAviso() {
    setAviso(null);
  }

  return { pendiente, aviso, enviar, navegar, avisar, limpiarAviso };
}

export function useReinicioTrasCrear(reiniciar: () => void) {
  const marcado = useRef(false);

  useAlOcultar(() => {
    if (marcado.current) {
      marcado.current = false;
      reiniciar();
    }
  });

  return function marcar() {
    marcado.current = true;
  };
}

export function useEnfoque<E extends HTMLElement>() {
  const contenedor = useRef<E>(null);
  const pedido = useRef<string | null>(null);

  useLayoutEffect(() => {
    pedido.current = null;
  }, []);

  useEffect(() => {
    const destino = pedido.current ? contenedor.current?.querySelector<HTMLElement>(pedido.current) : null;
    if (!destino || destino.matches(":disabled")) {
      return;
    }
    pedido.current = null;
    if (document.activeElement === document.body) {
      destino.focus();
    }
  });

  function enfocar(selector: string) {
    pedido.current = selector;
  }

  return { contenedor, enfocar };
}

export function ignorarIntroMantenida(evento: KeyboardEvent) {
  if (evento.key === "Enter" && evento.repeat) {
    evento.preventDefault();
  }
}

export function repartirErrores<C extends string>(
  errores: ErroresDeCampos,
  camposVisibles: readonly C[],
): { deCampos: Partial<Record<C, string>>; ajenos: string[] } {
  const deCampos: Partial<Record<C, string>> = {};
  const ajenos: string[] = [];

  for (const [campo, mensaje] of Object.entries(errores)) {
    if (camposVisibles.includes(campo as C)) {
      deCampos[campo as C] = mensaje;
    } else {
      ajenos.push(mensaje);
    }
  }

  return { deCampos, ajenos };
}

export function enfocarPrimerInvalido(contenedor: HTMLElement | null) {
  requestAnimationFrame(() => {
    contenedor?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus();
  });
}
