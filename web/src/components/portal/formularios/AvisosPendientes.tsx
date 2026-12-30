"use client";

import { CircleCheck, TriangleAlert } from "lucide-react";
import { useEffect, useReducer, useRef, useSyncExternalStore } from "react";
import { avisosPara, escucharAvisos, olvidarAvisos, sinAvisos } from "@/lib/portal/avisos-pendientes";

type Props = {
  destino: string;
  tono?: "exito" | "aviso";
  className?: string;
};

export function AvisosPendientes({ destino, tono = "aviso", className = "mt-3" }: Props) {
  const avisos = useSyncExternalStore(escucharAvisos, () => avisosPara(destino), sinAvisos);
  const [, redibujar] = useReducer((veces: number) => veces + 1, 0);
  const olvido = useRef<number | undefined>(undefined);
  const Icono = tono === "exito" ? CircleCheck : TriangleAlert;

  useEffect(() => {
    window.clearTimeout(olvido.current);
    return () => {
      olvido.current = window.setTimeout(() => {
        olvidarAvisos(destino);
        redibujar();
      });
    };
  }, [destino]);

  return (
    <div role="status">
      {avisos.map((aviso) => (
        <p
          key={aviso}
          className={`entrada-mensaje flex items-start gap-2.5 rounded-control bg-superficie px-4 py-3 text-[0.9375rem] ${className}`}
        >
          <Icono
            aria-hidden="true"
            size={18}
            className={`mt-0.5 shrink-0 ${tono === "exito" ? "text-exito" : "text-aviso"}`}
          />
          <span className="min-w-0 break-words">{aviso}</span>
        </p>
      ))}
    </div>
  );
}
