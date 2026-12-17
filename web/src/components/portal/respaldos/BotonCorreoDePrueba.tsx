"use client";

import { Send } from "lucide-react";
import { useId } from "react";
import { useEnvio } from "@/components/portal/formularios/ganchos";
import { ZonaDeAviso } from "@/components/portal/formularios/ZonaDeAviso";
import { Boton } from "@/components/ui/Boton";
import { enviarCorreoDePrueba } from "@/lib/acciones/respaldos";

type Props = {
  destino: string | null;
  limite: string;
};

export function BotonCorreoDePrueba({ destino, limite }: Props) {
  const idDescripcion = useId();
  const { pendiente, aviso, enviar, avisar, limpiarAviso } = useEnvio();

  function alPulsar() {
    limpiarAviso();
    enviar(enviarCorreoDePrueba, (resultado) => {
      avisar(resultado.ok ? "exito" : "error", resultado.mensaje);
    });
  }

  return (
    <div className="min-w-0">
      <Boton
        avisoSinJavaScript
        variante="elevado"
        tamano="normal"
        cargando={pendiente}
        textoCargando="Enviando"
        disabled={!destino}
        aria-describedby={idDescripcion}
        className="w-full"
        onClick={alPulsar}
      >
        <Send aria-hidden="true" size={16} />
        Enviar correo de prueba
      </Boton>
      <p id={idDescripcion} className="mt-2 text-sm text-tenue">
        {destino ? (
          <>
            Llegará a <span className="text-tinta wrap-anywhere">{destino}</span>, tu dirección registrada.{" "}
            {limite}
          </>
        ) : (
          "Tu cuenta no tiene una dirección de correo registrada."
        )}
      </p>
      <ZonaDeAviso aviso={aviso} className={aviso ? "mt-3" : ""} />
    </div>
  );
}
