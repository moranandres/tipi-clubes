import Link from "next/link";
import type { ReactNode } from "react";
import { PuntoDeEstado } from "@/components/portal/PuntoDeEstado";
import type { AvisoDeCorreo, EstadoDeCorreo } from "@/lib/api/respaldos";
import {
  HORAS_MAXIMAS_SIN_RESPALDO,
  NOMBRES_DE_ESTADO_DE_AVISO,
  NOMBRES_DE_SEGURIDAD,
  NOMBRES_DE_TIPO_DE_AVISO,
  PUNTOS_DE_ESTADO_DE_AVISO,
  PUNTOS_DE_SALUD_DE_CORREO,
  detalleDeDestinatarios,
  diagnosticarCorreo,
  rutaDeAuditoriaDeCertificado,
  rutaDeRespaldo,
  textoDeDestinatarios,
  textoDeEnvios,
} from "@/lib/portal/reglas-respaldos";
import { momentoCorto } from "@/lib/portal/tiempo";
import { BotonCorreoDePrueba } from "./BotonCorreoDePrueba";
import { ConVariables } from "./PiezasDeRespaldo";

function Dato({ termino, children }: { termino: string; children: ReactNode }) {
  return (
    <div className="min-w-0">
      <dt className="text-sm text-tenue">{termino}</dt>
      <dd className="mt-1 break-words">{children}</dd>
    </div>
  );
}

function Nota({ children }: { children: ReactNode }) {
  return <span className="mt-0.5 block text-sm text-tenue">{children}</span>;
}

function EstadoDelAviso({ aviso }: { aviso: AvisoDeCorreo }) {
  if (!aviso.estado) {
    return <span className="text-tenue">Sin estado</span>;
  }
  return (
    <PuntoDeEstado punto={PUNTOS_DE_ESTADO_DE_AVISO[aviso.estado]}>
      {NOMBRES_DE_ESTADO_DE_AVISO[aviso.estado]}
    </PuntoDeEstado>
  );
}

function Motivo({ aviso }: { aviso: AvisoDeCorreo }) {
  if (!aviso.mensajeError) {
    return null;
  }
  return (
    <span
      className={`mt-1 block text-sm break-words ${aviso.estado === "FALLIDO" ? "text-error" : "text-tenue"}`}
    >
      <ConVariables texto={aviso.mensajeError} />
    </span>
  );
}

function UltimoEnvio({ aviso, vacio }: { aviso?: AvisoDeCorreo; vacio: string }) {
  if (!aviso?.id) {
    return <span className="text-tenue">{vacio}</span>;
  }
  return (
    <>
      <EstadoDelAviso aviso={aviso} />
      <Nota>
        {aviso.tipo ? NOMBRES_DE_TIPO_DE_AVISO[aviso.tipo] : "Aviso"}
        {aviso.fecha ? (
          <>
            {" · "}
            <span className="cifras">{momentoCorto(aviso.fecha)}</span>
          </>
        ) : null}
      </Nota>
      <Motivo aviso={aviso} />
    </>
  );
}

function Origen({ aviso }: { aviso: AvisoDeCorreo }) {
  if (aviso.respaldoId) {
    return (
      <Link
        href={rutaDeRespaldo(aviso.respaldoId)}
        className="-my-3 inline-flex min-h-11 items-center text-sm text-acento"
      >
        Respaldo n.º {aviso.respaldoId}
      </Link>
    );
  }
  if (aviso.certificadoId) {
    return (
      <Link
        href={rutaDeAuditoriaDeCertificado(aviso.certificadoId, aviso.tipo)}
        className="-my-3 inline-flex min-h-11 items-center text-sm text-acento"
      >
        Certificado n.º {aviso.certificadoId} en la auditoría
      </Link>
    );
  }
  if (aviso.tipo === "PRUEBA" && aviso.solicitadoPor) {
    return <span className="text-sm text-tenue">Pedida por {aviso.solicitadoPor}</span>;
  }
  return null;
}

export function ListaDeAvisosDeCorreo({ avisos }: { avisos: AvisoDeCorreo[] }) {
  if (avisos.length === 0) {
    return (
      <p className="text-[0.9375rem] text-tenue">
        Todavía no se ha enviado ningún aviso ni correo de prueba.
      </p>
    );
  }
  return (
    <ul className="rounded-pieza bg-superficie">
      {avisos.map((aviso) => (
        <li
          key={aviso.id}
          className="grid gap-x-6 gap-y-1 border-b border-linea px-4 py-3 last:border-b-0 sm:grid-cols-[minmax(0,1fr)_11rem] sm:px-5"
        >
          <div className="min-w-0">
            <p className="font-medium">{aviso.tipo ? NOMBRES_DE_TIPO_DE_AVISO[aviso.tipo] : "Aviso"}</p>
            <p className="cifras text-sm text-tenue">{momentoCorto(aviso.fecha)}</p>
            <Origen aviso={aviso} />
            <Motivo aviso={aviso} />
          </div>
          <div className="min-w-0 sm:text-right">
            <EstadoDelAviso aviso={aviso} />
            <span className="block text-sm text-tenue">{textoDeEnvios(aviso)}</span>
          </div>
        </li>
      ))}
    </ul>
  );
}

export function EstadoDeAvisosPorCorreo({ estado }: { estado: EstadoDeCorreo }) {
  const diagnostico = diagnosticarCorreo(estado);
  const limite = `Puedes enviar ${estado.pruebasPermitidas ?? 3} cada ${estado.minutosEntrePruebas ?? 10} minutos.`;
  const servidor = estado.servidor ? `${estado.servidor}:${estado.puerto ?? ""}` : "Sin servidor configurado";

  return (
    <div className="rounded-pieza bg-superficie p-5 sm:p-6">
      <div className="grid gap-8 lg:grid-cols-[minmax(0,1fr)_18rem] lg:gap-10">
        <div className="min-w-0">
          <p className="flex items-start gap-3 text-lg font-medium tracking-tight">
            <span
              aria-hidden="true"
              className={`mt-[0.5rem] size-2.5 shrink-0 rounded-full ${PUNTOS_DE_SALUD_DE_CORREO[diagnostico.salud]}`}
            />
            {diagnostico.titulo}
          </p>
          {diagnostico.motivos.length > 0 ? (
            <ul className="mt-2 flex max-w-[65ch] flex-col gap-1 text-tenue">
              {diagnostico.motivos.map((motivo) => (
                <li key={motivo}>
                  <ConVariables texto={motivo} />
                </li>
              ))}
            </ul>
          ) : (
            <p className="mt-2 max-w-[65ch] text-tenue">
              Si un respaldo o su verificación fallan, si pasan más de {HORAS_MAXIMAS_SIN_RESPALDO} horas sin
              un respaldo completado, si se detecta un certificado alterado o si falta el PDF de un
              certificado, el sistema escribe a cada destinatario por separado.
            </p>
          )}
        </div>
        <div className="min-w-0 lg:border-l lg:border-linea lg:pl-10">
          <BotonCorreoDePrueba destino={estado.correoDePrueba ?? null} limite={limite} />
        </div>
      </div>

      <dl className="mt-8 grid gap-x-8 gap-y-5 border-t border-linea pt-6 sm:grid-cols-2 xl:grid-cols-3">
        <Dato termino="Servidor SMTP">
          <span className="font-mono text-[0.875rem] wrap-anywhere">{servidor}</span>
          <Nota>
            {estado.seguridad ? NOMBRES_DE_SEGURIDAD[estado.seguridad] : "Seguridad desconocida"}
            {estado.autenticacion ? " · con usuario y contraseña" : " · sin autenticación"}
          </Nota>
        </Dato>
        <Dato termino="Remitente">
          <span className="wrap-anywhere">{estado.remitente || "Sin remitente configurado"}</span>
        </Dato>
        <Dato termino="Destinatarios">
          <span className={estado.destinatarios ? "" : "text-error"}>
            {textoDeDestinatarios(estado.destinatarios)}
          </span>
          <Nota>
            <ConVariables texto={detalleDeDestinatarios(estado.administradores, estado.adicionales)} />
          </Nota>
        </Dato>
        <Dato termino="Último aviso">
          <UltimoEnvio aviso={estado.ultimoAviso} vacio="Ninguno todavía" />
        </Dato>
        <Dato termino="Última prueba">
          <UltimoEnvio aviso={estado.ultimaPrueba} vacio="Ninguna todavía" />
        </Dato>
      </dl>
    </div>
  );
}
