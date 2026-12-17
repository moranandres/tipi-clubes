import { PuntoDeEstado } from "@/components/portal/PuntoDeEstado";
import { momentoCorto } from "@/lib/portal/tiempo";

export type CambioDelHistorial = {
  id?: number;
  estadoAnterior?: string;
  estadoNuevo?: string;
  motivo?: string;
  registradoPorNombre?: string;
  fecha?: string;
};

type Props = {
  identificador: string;
  cambios: CambioDelHistorial[] | null;
  nombres: Record<string, string>;
  puntos: Record<string, string>;
  minima: boolean;
  sinCambios: string;
  enRecuadro?: boolean;
};

function nombreDe(nombres: Record<string, string>, estado?: string): string {
  return estado ? (nombres[estado] ?? estado) : "Sin estado";
}

export function HistorialDeEstado({
  identificador,
  cambios,
  nombres,
  puntos,
  minima,
  sinCambios,
  enRecuadro = false,
}: Props) {
  return (
    <section
      aria-labelledby={identificador}
      className={enRecuadro ? "rounded-pieza border border-linea p-5" : undefined}
    >
      <h2 id={identificador} className="text-lg font-medium">
        Historial de estado
      </h2>
      {cambios === null ? (
        <p className="mt-2 text-[0.9375rem] text-tenue">
          No pudimos cargar el historial. Recarga la página para intentarlo de nuevo.
        </p>
      ) : cambios.length === 0 ? (
        <p className="mt-2 text-[0.9375rem] text-tenue">{sinCambios}</p>
      ) : (
        <>
          {minima ? (
            <p className="mt-2 text-sm text-tenue">
              Tu rol ve los cambios y sus fechas; los motivos quedan reservados.
            </p>
          ) : null}
          <ol className="mt-4 flex flex-col gap-3">
            {cambios.toReversed().map((cambio, posicion) => (
              <li
                key={cambio.id ?? posicion}
                className="min-w-0 rounded-pieza bg-superficie p-4 text-[0.9375rem]"
              >
                <p className="flex flex-wrap items-center gap-x-2 gap-y-1">
                  <span className="text-tenue">{nombreDe(nombres, cambio.estadoAnterior)}</span>
                  <span aria-hidden="true" className="text-tenue">
                    →
                  </span>
                  <span className="sr-only">pasó a</span>
                  <span className="font-medium">
                    {cambio.estadoNuevo && puntos[cambio.estadoNuevo] ? (
                      <PuntoDeEstado punto={puntos[cambio.estadoNuevo]}>
                        {nombreDe(nombres, cambio.estadoNuevo)}
                      </PuntoDeEstado>
                    ) : (
                      nombreDe(nombres, cambio.estadoNuevo)
                    )}
                  </span>
                </p>
                {!minima && cambio.motivo ? (
                  <p className="mt-1.5 max-w-[70ch] whitespace-pre-line break-words">{cambio.motivo}</p>
                ) : null}
                <p className="cifras mt-1 text-sm text-tenue">
                  {[
                    momentoCorto(cambio.fecha),
                    !minima && cambio.registradoPorNombre ? `por ${cambio.registradoPorNombre}` : null,
                  ]
                    .filter(Boolean)
                    .join(", ")}
                </p>
              </li>
            ))}
          </ol>
        </>
      )}
    </section>
  );
}
