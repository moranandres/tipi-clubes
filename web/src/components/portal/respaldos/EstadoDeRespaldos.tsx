import Link from "next/link";
import type { ReactNode } from "react";
import type { EstadoDeRespaldos as Estado } from "@/lib/api/respaldos";
import {
  EXPLICACION_DE_HUELLA,
  PUNTOS_DE_SALUD,
  diagnosticar,
  diaYHora,
  rutaDeRespaldo,
  tamanoLegible,
  textoDeArchivos,
  textoDeCron,
  textoDeMotivo,
  textoDeRetencion,
  textoDeVariables,
  type Diagnostico,
} from "@/lib/portal/reglas-respaldos";
import { momentoCorto } from "@/lib/portal/tiempo";
import { BotonRespaldarAhora } from "./AccionesDeRespaldo";
import { Codigo, ConVariables, VerificacionDelRespaldo } from "./PiezasDeRespaldo";
import { RefrescoMientrasHayTrabajo } from "./RefrescoMientrasHayTrabajo";

type Props = {
  estado: Estado;
  ahora: number;
};

const TITULOS: Record<Diagnostico["salud"], string> = {
  sano: "Los respaldos están al día",
  atencion: "Los respaldos necesitan atención",
  deshabilitado: "Los respaldos están desactivados en este servidor",
  "sin-respaldos": "Todavía no hay respaldos",
};

function resumen(estado: Estado, diagnostico: Diagnostico, ahora: number): ReactNode {
  const completado = estado.ultimoCompletado;
  if (diagnostico.salud === "deshabilitado") {
    return (
      <ConVariables
        texto={`En este servidor no se generan copias cifradas. ${textoDeVariables(diagnostico.variablesFaltantes)}`}
      />
    );
  }
  if (diagnostico.salud === "atencion") {
    return textoDeMotivo(diagnostico.motivos[0], ahora);
  }
  if (diagnostico.salud === "sin-respaldos") {
    const proxima = estado.proximaEjecucion ? diaYHora(estado.proximaEjecucion, ahora) : null;
    return proxima
      ? `El primero se generará el ${proxima}, o antes si pulsas Respaldar ahora.`
      : "El primero se generará cuando pulses Respaldar ahora.";
  }
  const verificacion =
    completado?.verificacion === "CORRECTA"
      ? "su verificación de integridad fue correcta"
      : "todavía no tiene verificación de integridad";
  return `El último se completó el ${diaYHora(completado?.inicio, ahora)} y ${verificacion}.`;
}

function bloqueoDe(estado: Estado, diagnostico: Diagnostico): string | null {
  if (diagnostico.salud === "deshabilitado") {
    return "No disponible: los respaldos están desactivados en este servidor.";
  }
  if (estado.hayEnCurso) {
    return "No disponible: ya hay un respaldo en curso.";
  }
  if (estado.hayVerificacionEnCurso) {
    return "No disponible: hay una verificación en curso.";
  }
  return null;
}

function TrabajoEnCurso({ estado, ahora }: Props) {
  if (!estado.hayEnCurso && !estado.hayVerificacionEnCurso) {
    return null;
  }
  const respaldo = estado.enCurso;
  const verificado = estado.enVerificacion;
  const texto = estado.hayEnCurso
    ? `Hay un respaldo en curso desde el ${diaYHora(respaldo?.inicio, ahora)}.`
    : `Se está verificando la integridad del respaldo del ${diaYHora(verificado?.inicio, ahora)}.`;
  const id = estado.hayEnCurso ? respaldo?.id : verificado?.id;

  return (
    <div className="mt-5 rounded-control bg-superficie-alta px-4 py-3">
      <p className="font-medium">
        {id ? (
          <Link href={rutaDeRespaldo(id)} className="text-acento">
            {texto}
          </Link>
        ) : (
          texto
        )}
      </p>
      <RefrescoMientrasHayTrabajo key={`${estado.hayEnCurso ? "r" : "v"}-${id ?? 0}`} />
    </div>
  );
}

function Dato({ termino, children, ancho = false }: { termino: string; children: ReactNode; ancho?: boolean }) {
  return (
    <div className={`min-w-0 ${ancho ? "sm:col-span-2" : ""}`}>
      <dt className="text-sm text-tenue">{termino}</dt>
      <dd className="mt-1 break-words">{children}</dd>
    </div>
  );
}

function Nota({ children }: { children: ReactNode }) {
  return <span className="mt-0.5 block text-sm text-tenue">{children}</span>;
}

export function EstadoDeRespaldos({ estado, ahora }: Props) {
  const diagnostico = diagnosticar(estado, ahora);
  const completado = estado.ultimoCompletado;
  const fallido = estado.ultimoFallido;
  const verificandoUltimo = Boolean(
    estado.hayVerificacionEnCurso && completado?.id && estado.enVerificacion?.id === completado.id,
  );
  const otrosMotivos = diagnostico.motivos.slice(1);

  return (
    <section aria-labelledby="salud-de-respaldos" className="mt-8 rounded-pieza bg-superficie p-5 sm:p-6">
      <div className="grid gap-8 lg:grid-cols-[minmax(0,1fr)_18rem] lg:gap-10">
        <div className="min-w-0">
          <h2 id="salud-de-respaldos" className="flex items-start gap-3 text-xl font-medium tracking-tight">
            <span
              aria-hidden="true"
              className={`mt-[0.5625rem] size-2.5 shrink-0 rounded-full ${PUNTOS_DE_SALUD[diagnostico.salud]}`}
            />
            {TITULOS[diagnostico.salud]}
          </h2>
          <p className="mt-2 max-w-[65ch] text-tenue">{resumen(estado, diagnostico, ahora)}</p>
          {otrosMotivos.length > 0 ? (
            <ul className="mt-2 flex max-w-[65ch] flex-col gap-1 text-tenue">
              {otrosMotivos.map((motivo) => (
                <li key={motivo.tipo}>{textoDeMotivo(motivo, ahora)}</li>
              ))}
            </ul>
          ) : null}
          <TrabajoEnCurso estado={estado} ahora={ahora} />
        </div>

        <div className="min-w-0 lg:border-l lg:border-linea lg:pl-10">
          <BotonRespaldarAhora
            bloqueo={bloqueoDe(estado, diagnostico)}
            marca={`${estado.enCurso?.id ?? ""}|${completado?.id ?? ""}|${fallido?.id ?? ""}`}
          />
          <p className="mt-1 text-sm text-tenue">
            Genera al momento una copia cifrada completa, además de la diaria programada.
          </p>
        </div>
      </div>

      <dl className="mt-8 grid gap-x-8 gap-y-5 border-t border-linea pt-6 sm:grid-cols-2 xl:grid-cols-3">
        <Dato termino="Último respaldo completado">
          {completado?.id ? (
            <>
              <Link href={rutaDeRespaldo(completado.id)} className="cifras -my-3 inline-flex min-h-11 items-center font-medium text-acento">
                {momentoCorto(completado.inicio)}
              </Link>
              <Nota>
                {[tamanoLegible(completado.tamanoBytes), textoDeArchivos(completado.cantidadArchivos)]
                  .filter(Boolean)
                  .join(" · ")}
              </Nota>
            </>
          ) : (
            <span className="text-tenue">Ninguno todavía</span>
          )}
        </Dato>
        <Dato termino="Verificación de integridad">
          {completado?.id ? (
            <>
              <VerificacionDelRespaldo verificacion={completado.verificacion} enCurso={verificandoUltimo} />
              {completado.verificadoEn && !verificandoUltimo ? (
                <Nota>
                  <span className="cifras">{momentoCorto(completado.verificadoEn)}</span>
                </Nota>
              ) : null}
            </>
          ) : (
            <span className="text-tenue">Sin respaldo que verificar</span>
          )}
        </Dato>
        <Dato termino="Próxima ejecución">
          {estado.proximaEjecucion ? (
            <span className="cifras">{momentoCorto(estado.proximaEjecucion)}</span>
          ) : (
            <span className="text-tenue">Sin programar mientras estén desactivados</span>
          )}
          <Nota>{textoDeCron(estado.cron)}, hora de Guayaquil</Nota>
        </Dato>
        <Dato termino="Retención">{textoDeRetencion(estado.retencionDias, estado.completadosProtegidos)}</Dato>
        <Dato termino="Huella de la clave en uso">
          {estado.huellaClave ? (
            <>
              <Codigo valor={estado.huellaClave} />
              <Nota>{EXPLICACION_DE_HUELLA}</Nota>
            </>
          ) : (
            <span className="text-tenue">Sin clave configurada</span>
          )}
        </Dato>
        {diagnostico.falloMasReciente && fallido?.id ? (
          <Dato termino="Último fallo" ancho>
            <Link href={rutaDeRespaldo(fallido.id)} className="cifras -my-3 inline-flex min-h-11 items-center font-medium text-acento">
              {momentoCorto(fallido.fin ?? fallido.inicio)}
            </Link>
            <span className="mt-1 block whitespace-pre-line text-[0.9375rem] text-error">
              <ConVariables texto={fallido.mensajeError ?? "El servidor no registró el motivo."} />
            </span>
          </Dato>
        ) : null}
      </dl>
    </section>
  );
}
