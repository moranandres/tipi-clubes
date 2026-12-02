import { CampoSeleccion } from "@/components/ui/CampoSeleccion";
import { ETIQUETA_CONTROL } from "@/components/ui/estilos-control";
import type { OpcionDeFormulario } from "@/lib/portal/opciones";

export type ClubesDelAlcance =
  | { tipo: "lista"; opciones: OpcionDeFormulario[]; hayMas: boolean }
  | { tipo: "elige-institucion" }
  | { tipo: "no-disponible" };

const LIMITE_VISIBLE = 50;

const TEXTOS_SIN_LISTA = {
  "elige-institucion": "Todos los clubes. Elige una institución para ver sus clubes.",
  "no-disponible": "Todos los clubes. La lista de clubes no está disponible ahora.",
} as const;

export function SelectorDeClub({ clubes }: { clubes: ClubesDelAlcance }) {
  if (clubes.tipo !== "lista") {
    return (
      <div className="min-w-0">
        <p className={ETIQUETA_CONTROL}>Club</p>
        <p className="mt-2 text-[0.9375rem] text-tenue">{TEXTOS_SIN_LISTA[clubes.tipo]}</p>
      </div>
    );
  }

  if (clubes.opciones.length === 0) {
    return (
      <div className="min-w-0">
        <p className={ETIQUETA_CONTROL}>Club</p>
        <p className="mt-2 text-[0.9375rem] text-tenue">
          Todos los clubes. No hay clubes en este período dentro de tu alcance.
        </p>
      </div>
    );
  }

  return (
    <CampoSeleccion
      name="club"
      etiqueta="Club"
      opciones={clubes.opciones}
      textoSinEleccion="Todos los clubes del alcance"
      defaultValue=""
      ayuda={
        clubes.hayMas
          ? `Solo se muestran los primeros ${LIMITE_VISIBLE} clubes del período.`
          : "Elige un club para descargar solo su detalle."
      }
    />
  );
}
