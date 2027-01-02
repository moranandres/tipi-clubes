"use client";

import { useId, useRef, useState, type FormEvent, type ReactNode } from "react";
import { Boton } from "@/components/ui/Boton";
import { CampoTextoLargo } from "@/components/ui/CampoTextoLargo";
import type { VarianteBoton } from "@/components/ui/estilos-boton";
import type { AccionCorrecta, ResultadoDeAccion } from "@/lib/acciones/resultado";
import { LIMITES_DE_SOLICITUD, errorDeMotivo } from "@/lib/portal/reglas-solicitudes";
import { enfocarPrimerInvalido, useAlOcultar, useEnfoque, useEnvio } from "./ganchos";
import { ZonaDeAviso } from "./ZonaDeAviso";

type Props = {
  titulo: string;
  descripcion: ReactNode;
  etiqueta: ReactNode;
  confirmar: string;
  textoCargando: string;
  icono?: ReactNode;
  variante?: VarianteBoton;
  minimo?: number;
  maximo?: number;
  detalle?: ReactNode;
  destino?: string;
  compacto?: boolean;
  ayuda?: string;
  alResolver?: (resultado: AccionCorrecta) => void;
  resolver: (motivo: string) => Promise<ResultadoDeAccion>;
};

export function ResolverConMotivo({
  titulo,
  descripcion,
  etiqueta,
  confirmar,
  textoCargando,
  icono,
  variante = "peligro",
  minimo = LIMITES_DE_SOLICITUD.motivoMinimo,
  maximo = LIMITES_DE_SOLICITUD.motivoMaximo,
  detalle,
  destino,
  compacto = false,
  ayuda,
  alResolver,
  resolver,
}: Props) {
  const idTitulo = useId();
  const formulario = useRef<HTMLFormElement>(null);
  const [abierto, setAbierto] = useState(false);
  const [motivo, setMotivo] = useState("");
  const [error, setError] = useState<string | undefined>();
  const { pendiente, aviso, enviar, navegar, avisar, limpiarAviso } = useEnvio();
  const { contenedor, enfocar } = useEnfoque<HTMLElement>();

  useAlOcultar(restablecer);

  function abrir() {
    setAbierto(true);
    limpiarAviso();
    requestAnimationFrame(() => formulario.current?.querySelector("textarea")?.focus());
  }

  function restablecer() {
    setAbierto(false);
    setMotivo("");
    setError(undefined);
  }

  function cerrar() {
    restablecer();
    enfocar("[data-abrir]");
  }

  function alEnviar(evento: FormEvent<HTMLFormElement>) {
    evento.preventDefault();
    if (pendiente) {
      return;
    }

    const encontrado = errorDeMotivo(motivo, minimo, maximo);
    if (encontrado) {
      setError(encontrado);
      enfocarPrimerInvalido(formulario.current);
      return;
    }

    limpiarAviso();
    enviar(
      () => resolver(motivo.trim()),
      (resultado) => {
        if (resultado.ok) {
          if (destino) {
            navegar(resultado.destino ?? destino);
            return;
          }
          if (alResolver) {
            restablecer();
            alResolver(resultado);
            return;
          }
          cerrar();
          avisar("exito", resultado.mensaje, resultado.avisos);
          return;
        }
        if (resultado.errores.motivo) {
          setError(resultado.errores.motivo);
          enfocarPrimerInvalido(formulario.current);
        }
        avisar("error", resultado.mensaje);
      },
    );
  }

  const longitud = motivo.trim().length;

  return (
    <section
      ref={contenedor}
      role={compacto ? "group" : undefined}
      aria-label={compacto ? titulo : undefined}
      aria-labelledby={compacto ? undefined : idTitulo}
      className={compacto ? `min-w-0 ${abierto ? "w-full" : ""}` : "rounded-pieza border border-linea p-5"}
    >
      {compacto ? null : (
        <h2 id={idTitulo} className="text-lg font-medium">
          {titulo}
        </h2>
      )}
      {compacto && !abierto ? null : (
        <p className={`text-[0.9375rem] text-tenue ${compacto ? "" : "mt-2"}`}>{descripcion}</p>
      )}
      {abierto ? (
        <form method="post" ref={formulario} onSubmit={alEnviar} noValidate className="mt-4">
          {detalle ? <div className="mb-4">{detalle}</div> : null}
          <CampoTextoLargo
            etiqueta="Motivo"
            name="motivo"
            rows={3}
            required
            maxLength={maximo}
            value={motivo}
            error={error}
            ayuda={ayuda ?? `${longitud} de ${maximo} caracteres, mínimo ${minimo}. Queda guardado en este registro.`}
            onChange={(evento) => {
              setMotivo(evento.target.value);
              setError(undefined);
            }}
          />
          <div className="mt-2 flex gap-2">
            <Boton
              type="submit"
              variante={variante}
              cargando={pendiente}
              textoCargando={textoCargando}
              className="flex-1"
            >
              {confirmar}
            </Boton>
            <Boton
              variante="secundario"
              textoCargando=""
              disabled={pendiente}
              className="flex-1"
              onClick={cerrar}
            >
              Volver
            </Boton>
          </div>
        </form>
      ) : (
        <Boton
          avisoSinJavaScript={!compacto}
          data-abrir=""
          variante={variante}
          tamano={compacto ? "compacto" : "normal"}
          textoCargando=""
          className={compacto ? "sin-js:hidden" : "mt-4 w-full"}
          onClick={abrir}
        >
          {icono}
          {etiqueta}
        </Boton>
      )}
      {compacto && !aviso ? null : <ZonaDeAviso aviso={aviso} className="mt-3" />}
    </section>
  );
}
