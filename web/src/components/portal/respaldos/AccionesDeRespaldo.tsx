"use client";

import { DatabaseBackup, ShieldCheck } from "lucide-react";
import { useId, useRef, useState, type ReactNode } from "react";
import { useAlOcultar, useEnvio } from "@/components/portal/formularios/ganchos";
import { ZonaDeAviso } from "@/components/portal/formularios/ZonaDeAviso";
import { Boton } from "@/components/ui/Boton";
import type { TamanoBoton, VarianteBoton } from "@/components/ui/estilos-boton";
import { respaldarAhora, verificarRespaldo } from "@/lib/acciones/respaldos";
import type { ResultadoDeAccion } from "@/lib/acciones/resultado";
import { EXPLICACION_DE_VERIFICACION } from "@/lib/portal/reglas-respaldos";

type PropsDeAccion = {
  etiqueta: ReactNode;
  pregunta: string;
  confirmar: string;
  textoCargando: string;
  bloqueo: string | null;
  marca: string;
  motivoExterno?: string;
  variante: VarianteBoton;
  tamano: TamanoBoton;
  ancho?: boolean;
  ejecutar: () => Promise<ResultadoDeAccion>;
};

function AccionConfirmada({
  etiqueta,
  pregunta,
  confirmar,
  textoCargando,
  bloqueo,
  marca,
  motivoExterno,
  variante,
  tamano,
  ancho = false,
  ejecutar,
}: PropsDeAccion) {
  const idPregunta = useId();
  const idMotivo = useId();
  const [confirmando, setConfirmando] = useState(false);
  const firma = `${bloqueo ?? ""}|${marca}`;
  const [firmaPrevia, setFirmaPrevia] = useState(firma);
  const contenedor = useRef<HTMLDivElement>(null);
  const { pendiente, aviso, enviar, avisar, limpiarAviso } = useEnvio();

  if (firma !== firmaPrevia) {
    setFirmaPrevia(firma);
    if (!bloqueo && aviso?.tipo === "exito") {
      limpiarAviso();
    }
  }

  useAlOcultar(() => setConfirmando(false));

  function abrir() {
    limpiarAviso();
    setConfirmando(true);
    enfocar("[data-afirmativo]");
  }

  function enfocar(selector: string) {
    requestAnimationFrame(() => contenedor.current?.querySelector<HTMLButtonElement>(selector)?.focus());
  }

  function cancelar() {
    setConfirmando(false);
    enfocar("[data-principal]");
  }

  function alConfirmar() {
    enviar(ejecutar, (resultado) => {
      setConfirmando(false);
      avisar(resultado.ok ? "exito" : "error", resultado.mensaje);
      enfocar("[data-principal]");
    });
  }

  const anchoDeBoton = ancho ? "w-full" : "";

  return (
    <div ref={contenedor} className="min-w-0">
      {confirmando ? (
        <div role="group" aria-labelledby={idPregunta}>
          <p id={idPregunta} className="text-[0.9375rem]">
            {pregunta}
          </p>
          <div className="mt-3 flex flex-wrap gap-2">
            <Boton
              data-afirmativo=""
              variante="primario"
              tamano={tamano}
              cargando={pendiente}
              textoCargando={textoCargando}
              className={ancho ? "flex-1" : ""}
              onClick={alConfirmar}
            >
              {confirmar}
            </Boton>
            <Boton
              variante="secundario"
              tamano={tamano}
              disabled={pendiente}
              textoCargando=""
              className={ancho ? "flex-1" : ""}
              onClick={cancelar}
            >
              Cancelar
            </Boton>
          </div>
        </div>
      ) : (
        <>
          <Boton
            avisoSinJavaScript
            data-principal=""
            variante={variante}
            tamano={tamano}
            textoCargando=""
            disabled={Boolean(bloqueo)}
            aria-describedby={bloqueo ? (motivoExterno ?? idMotivo) : undefined}
            className={anchoDeBoton}
            onClick={abrir}
          >
            {etiqueta}
          </Boton>
          {bloqueo && !motivoExterno ? (
            <p id={idMotivo} className="mt-2 text-sm text-tenue">
              {bloqueo}
            </p>
          ) : null}
        </>
      )}
      <ZonaDeAviso aviso={aviso} className={aviso ? "mt-3" : ""} />
    </div>
  );
}

export function BotonRespaldarAhora({ bloqueo, marca }: { bloqueo: string | null; marca: string }) {
  return (
    <AccionConfirmada
      etiqueta={
        <>
          <DatabaseBackup aria-hidden="true" size={16} />
          Respaldar ahora
        </>
      }
      pregunta="Se generará un respaldo completo; puede tardar unos minutos y solo puede haber uno a la vez."
      confirmar="Sí, respaldar"
      textoCargando="Iniciando"
      bloqueo={bloqueo}
      marca={marca}
      variante="primario"
      tamano="normal"
      ancho
      ejecutar={respaldarAhora}
    />
  );
}

export function BotonVerificar({
  id,
  descripcion,
  bloqueo = null,
  marca,
  motivoExterno,
  compacto = false,
}: {
  id: number;
  descripcion: string;
  bloqueo?: string | null;
  marca: string;
  motivoExterno?: string;
  compacto?: boolean;
}) {
  return (
    <AccionConfirmada
      etiqueta={
        <>
          <ShieldCheck aria-hidden="true" size={16} />
          Verificar
          <span className="sr-only"> {descripcion}</span>
        </>
      }
      pregunta={`${EXPLICACION_DE_VERIFICACION} Puede tardar unos minutos.`}
      confirmar="Sí, verificar"
      textoCargando="Iniciando"
      bloqueo={bloqueo}
      marca={marca}
      motivoExterno={motivoExterno}
      variante="elevado"
      tamano={compacto ? "compacto" : "normal"}
      ancho={!compacto}
      ejecutar={() => verificarRespaldo(id)}
    />
  );
}
