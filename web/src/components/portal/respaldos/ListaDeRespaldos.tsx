import Link from "next/link";
import type { Respaldo } from "@/lib/api/respaldos";
import {
  duracionLegible,
  rutaDeRespaldo,
  sePuedeVerificar,
  tamanoLegible,
  textoDeArchivos,
  textoDeOrigen,
} from "@/lib/portal/reglas-respaldos";
import { momentoCorto } from "@/lib/portal/tiempo";
import { BotonVerificar } from "./AccionesDeRespaldo";
import { EstadoDelRespaldo, VerificacionDelRespaldo, versionDeEsquema } from "./PiezasDeRespaldo";

type Props = {
  respaldos: Respaldo[];
  ocupado: boolean;
  verificandoId: number | null;
  idMotivo: string;
};

const CELDA = "px-4 py-3 align-top";
const ENCABEZADO = "px-4 py-3 text-left text-sm font-medium text-tenue";
const SIN_DATO = "—";
export const MOTIVO_DE_BLOQUEO_EN_LISTA =
  "Mientras haya un respaldo o una verificación en curso no se puede verificar otro respaldo.";

function duracion(respaldo: Respaldo): string {
  if (respaldo.estado === "EN_CURSO") {
    return "En curso";
  }
  return duracionLegible(respaldo.inicio, respaldo.fin) || SIN_DATO;
}

function DuracionBreve({ respaldo }: { respaldo: Respaldo }) {
  const texto = respaldo.estado === "EN_CURSO" ? null : duracionLegible(respaldo.inicio, respaldo.fin);
  return texto ? <span className="cifras mt-0.5 block text-sm text-tenue">Duró {texto}</span> : null;
}

function Fecha({ respaldo }: { respaldo: Respaldo }) {
  return (
    <Link href={rutaDeRespaldo(respaldo.id ?? 0)} className="cifras -my-3 inline-flex min-h-11 items-center font-medium text-acento">
      {momentoCorto(respaldo.inicio) || `Respaldo n.º ${respaldo.id}`}
    </Link>
  );
}

function Verificacion({ respaldo, verificandoId }: { respaldo: Respaldo; verificandoId: number | null }) {
  if (respaldo.estado !== "COMPLETADO") {
    return <span className="text-tenue">{SIN_DATO}</span>;
  }
  return (
    <VerificacionDelRespaldo verificacion={respaldo.verificacion} enCurso={verificandoId === respaldo.id} />
  );
}

function Accion({
  respaldo,
  ocupado,
  compacto,
  idMotivo,
}: {
  respaldo: Respaldo;
  ocupado: boolean;
  compacto: boolean;
  idMotivo: string;
}) {
  if (!sePuedeVerificar(respaldo.estado) || !respaldo.id) {
    return null;
  }
  return (
    <BotonVerificar
      id={respaldo.id}
      descripcion={`el respaldo del ${momentoCorto(respaldo.inicio)}`}
      bloqueo={ocupado ? MOTIVO_DE_BLOQUEO_EN_LISTA : null}
      marca={`${respaldo.verificacion ?? ""}|${respaldo.verificadoEn ?? ""}`}
      motivoExterno={idMotivo}
      compacto={compacto}
    />
  );
}

export function ListaDeRespaldos({ respaldos, ocupado, verificandoId, idMotivo }: Props) {
  return (
    <>
      <div className="hidden overflow-x-auto rounded-pieza bg-superficie xl:block">
        <table className="w-full border-collapse text-[0.9375rem]">
          <caption className="sr-only">Historial de respaldos, del más reciente al más antiguo</caption>
          <thead>
            <tr className="border-b border-linea">
              <th scope="col" className={ENCABEZADO}>
                Inicio
              </th>
              <th scope="col" className={ENCABEZADO}>
                Origen
              </th>
              <th scope="col" className={ENCABEZADO}>
                Estado
              </th>
              <th scope="col" className={`${ENCABEZADO} text-right`}>
                Contenido
              </th>
              <th scope="col" className={ENCABEZADO}>
                Esquema
              </th>
              <th scope="col" className={ENCABEZADO}>
                Verificación
              </th>
              <th scope="col" className={`${ENCABEZADO} w-[8.5rem]`}>
                <span className="sr-only">Acción</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {respaldos.map((respaldo) => (
              <tr key={respaldo.id} className="border-b border-linea last:border-b-0">
                <th scope="row" className={`${CELDA} whitespace-nowrap text-left font-normal`}>
                  <Fecha respaldo={respaldo} />
                </th>
                <td className={`${CELDA} min-w-[9.5rem] max-w-[13rem] break-words`}>
                  {textoDeOrigen(respaldo.origen, respaldo.solicitadoPor)}
                </td>
                <td className={`${CELDA} whitespace-nowrap`}>
                  <EstadoDelRespaldo estado={respaldo.estado} />
                  <DuracionBreve respaldo={respaldo} />
                </td>
                <td className={`${CELDA} cifras whitespace-nowrap text-right`}>
                  {respaldo.tamanoBytes != null ? (
                    <>
                      {tamanoLegible(respaldo.tamanoBytes)}
                      <span className="block text-sm text-tenue">{textoDeArchivos(respaldo.cantidadArchivos)}</span>
                    </>
                  ) : (
                    <span className="text-tenue">{SIN_DATO}</span>
                  )}
                </td>
                <td className={`${CELDA} cifras`}>{versionDeEsquema(respaldo.versionEsquema) || SIN_DATO}</td>
                <td className={CELDA}>
                  <Verificacion respaldo={respaldo} verificandoId={verificandoId} />
                </td>
                <td className="px-4 py-2.5 align-top">
                  <Accion respaldo={respaldo} ocupado={ocupado} idMotivo={idMotivo} compacto />
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <ul className="flex flex-col gap-3 xl:hidden">
        {respaldos.map((respaldo) => (
          <li key={respaldo.id} className="rounded-pieza bg-superficie p-4">
            <div className="flex flex-wrap items-start justify-between gap-x-4 gap-y-1">
              <p className="min-w-0">
                <Fecha respaldo={respaldo} />
              </p>
              <span className="text-[0.9375rem]">
                <EstadoDelRespaldo estado={respaldo.estado} />
              </span>
            </div>
            <dl className="mt-3 grid grid-cols-[auto_minmax(0,1fr)] gap-x-4 gap-y-1.5 text-[0.9375rem]">
              <dt className="text-tenue">Origen</dt>
              <dd className="min-w-0 break-words">{textoDeOrigen(respaldo.origen, respaldo.solicitadoPor)}</dd>
              <dt className="text-tenue">Duración</dt>
              <dd className="cifras">{duracion(respaldo)}</dd>
              {respaldo.tamanoBytes != null ? (
                <>
                  <dt className="text-tenue">Tamaño</dt>
                  <dd className="cifras">{tamanoLegible(respaldo.tamanoBytes)}</dd>
                </>
              ) : null}
              {respaldo.cantidadArchivos != null ? (
                <>
                  <dt className="text-tenue">Archivos</dt>
                  <dd className="cifras">{textoDeArchivos(respaldo.cantidadArchivos)}</dd>
                </>
              ) : null}
              {respaldo.versionEsquema ? (
                <>
                  <dt className="text-tenue">Esquema</dt>
                  <dd className="cifras">{versionDeEsquema(respaldo.versionEsquema)}</dd>
                </>
              ) : null}
              {respaldo.estado === "COMPLETADO" ? (
                <>
                  <dt className="text-tenue">Verificación</dt>
                  <dd>
                    <Verificacion respaldo={respaldo} verificandoId={verificandoId} />
                  </dd>
                </>
              ) : null}
            </dl>
            {sePuedeVerificar(respaldo.estado) ? (
              <div className="mt-4">
                <Accion respaldo={respaldo} ocupado={ocupado} idMotivo={idMotivo} compacto={false} />
              </div>
            ) : null}
          </li>
        ))}
      </ul>
    </>
  );
}
