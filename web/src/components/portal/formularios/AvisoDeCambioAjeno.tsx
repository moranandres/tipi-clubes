"use client";

import { TriangleAlert } from "lucide-react";
import { useSyncExternalStore } from "react";
import { escucharCambiosAjenos, hayCambioAjeno, sinCambioAjeno } from "@/lib/portal/cambios-ajenos";

const AVISO_DE_CAMBIO_AJENO =
  "Estos datos cambiaron mientras editabas. Tus cambios sin guardar se conservan; revísalos antes de guardar.";

export function AvisoDeCambioAjeno() {
  const visible = useSyncExternalStore(escucharCambiosAjenos, hayCambioAjeno, sinCambioAjeno);

  return (
    <div role="status">
      {visible ? (
        <div className="mx-auto w-full max-w-[78rem] px-4 pt-6 sm:px-6 lg:px-10">
          <p className="entrada-mensaje flex items-start gap-2.5 rounded-control bg-superficie px-4 py-3 text-[0.9375rem] text-aviso">
            <TriangleAlert aria-hidden="true" size={18} className="mt-0.5 shrink-0" />
            <span className="min-w-0">{AVISO_DE_CAMBIO_AJENO}</span>
          </p>
        </div>
      ) : null}
    </div>
  );
}
