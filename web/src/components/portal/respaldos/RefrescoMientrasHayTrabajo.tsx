"use client";

import { RotateCw } from "lucide-react";
import { useRouter } from "next/navigation";
import { startTransition, useEffect, useRef, useState, useTransition } from "react";
import { Boton } from "@/components/ui/Boton";
import { MINUTOS_MAXIMOS_DE_REFRESCO, SEGUNDOS_ENTRE_REFRESCOS } from "@/lib/portal/reglas-respaldos";

const INTERVALO_MS = SEGUNDOS_ENTRE_REFRESCOS * 1000;
const LIMITE_MS = MINUTOS_MAXIMOS_DE_REFRESCO * 60 * 1000;

export function RefrescoMientrasHayTrabajo() {
  const router = useRouter();
  const [pendiente, iniciar] = useTransition();
  const [agotado, setAgotado] = useState(false);
  const [vuelta, setVuelta] = useState(0);
  const inicio = useRef<number | null>(null);

  useEffect(() => {
    if (agotado) {
      return;
    }
    if (inicio.current === null) {
      inicio.current = Date.now();
    }
    const desde = inicio.current;
    const reloj = setInterval(() => {
      if (Date.now() - desde >= LIMITE_MS) {
        clearInterval(reloj);
        setAgotado(true);
        return;
      }
      startTransition(() => router.refresh());
    }, INTERVALO_MS);
    return () => clearInterval(reloj);
  }, [agotado, vuelta, router]);

  function actualizar() {
    inicio.current = Date.now();
    setAgotado(false);
    setVuelta((anterior) => anterior + 1);
    iniciar(() => router.refresh());
  }

  return (
    <div className="mt-3 flex flex-wrap items-center gap-x-4 gap-y-2">
      <p role="status" className="text-[0.9375rem] text-tenue">
        {agotado
          ? `Dejó de actualizarse sola después de ${MINUTOS_MAXIMOS_DE_REFRESCO} minutos. Pulsa Actualizar para ver el avance.`
          : `La página se actualiza sola cada ${SEGUNDOS_ENTRE_REFRESCOS} segundos mientras dure.`}
      </p>
      <Boton variante="secundario" tamano="normal" cargando={pendiente} textoCargando="Actualizando" onClick={actualizar}>
        <RotateCw aria-hidden="true" size={16} />
        Actualizar
      </Boton>
    </div>
  );
}
