import { PuntoDeEstado } from "@/components/portal/PuntoDeEstado";
import {
  NOMBRES_DE_ESTADO_DE_RESPALDO,
  NOMBRES_DE_VERIFICACION,
  PUNTOS_DE_ESTADO_DE_RESPALDO,
  PUNTOS_DE_VERIFICACION,
  claveDeVerificacion,
  type EstadoDeRespaldo,
  type ResultadoDeVerificacion,
} from "@/lib/portal/reglas-respaldos";

export function EstadoDelRespaldo({ estado }: { estado?: EstadoDeRespaldo }) {
  if (!estado) {
    return <span className="text-tenue">Sin estado</span>;
  }
  return (
    <PuntoDeEstado punto={PUNTOS_DE_ESTADO_DE_RESPALDO[estado]}>
      {NOMBRES_DE_ESTADO_DE_RESPALDO[estado]}
    </PuntoDeEstado>
  );
}

export function VerificacionDelRespaldo({
  verificacion,
  enCurso = false,
}: {
  verificacion?: ResultadoDeVerificacion;
  enCurso?: boolean;
}) {
  if (enCurso) {
    return <PuntoDeEstado punto="bg-acento">Verificando</PuntoDeEstado>;
  }
  const clave = claveDeVerificacion(verificacion);
  return <PuntoDeEstado punto={PUNTOS_DE_VERIFICACION[clave]}>{NOMBRES_DE_VERIFICACION[clave]}</PuntoDeEstado>;
}

export function Codigo({ valor, className = "" }: { valor?: string; className?: string }) {
  if (!valor) {
    return <span className="text-tenue">No registrado</span>;
  }
  return <span className={`font-mono text-[0.875rem] break-all ${className}`}>{valor}</span>;
}

const VARIABLE_DE_ENTORNO = /((?:RESPALDO|MAIL)_[A-Z_]+(?:=true)?|TIPI_CORREO_AVISOS)/;

export function ConVariables({ texto }: { texto: string }) {
  return (
    <>
      {texto.split(VARIABLE_DE_ENTORNO).map((parte, indice) =>
        indice % 2 === 1 ? (
          <code key={indice} className="font-mono text-[0.875em] text-tinta">
            {parte}
          </code>
        ) : (
          parte
        ),
      )}
    </>
  );
}

export function versionDeEsquema(version?: string): string {
  if (!version) {
    return "";
  }
  return /^\d+(\.\d+)*$/.test(version) ? `V${version}` : version;
}
