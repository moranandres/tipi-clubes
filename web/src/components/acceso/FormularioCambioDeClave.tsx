"use client";

import { KeyRound } from "lucide-react";
import { useActionState, useRef, useState, type FormEvent } from "react";
import {
  enfocarPrimerInvalido,
  useCampos,
  useEnvio,
} from "@/components/portal/formularios/ganchos";
import { ZonaDeAviso } from "@/components/portal/formularios/ZonaDeAviso";
import { Boton } from "@/components/ui/Boton";
import { cambiarClavePropia, cambiarClavePropiaSinJavaScript } from "@/lib/acciones/acceso";
import { MENSAJE_REVISAR_CAMPOS } from "@/lib/acciones/resultado";
import { AYUDA_DE_CLAVE, erroresDeClaveNueva } from "@/lib/acceso/reglas-clave";
import { RUTA_PORTAL } from "@/lib/sesion/cookie";
import { CampoDeContrasena } from "./CampoDeContrasena";

type Props = {
  idTitulo: string;
  usuario: string;
};

const INICIALES = { actual: "", nueva: "", confirmacion: "" };
const VINCULADOS = [["nueva", "confirmacion"]] as const;

export function FormularioCambioDeClave({ idTitulo, usuario }: Props) {
  const formulario = useRef<HTMLFormElement>(null);
  const [estadoDelServidor, accionSinJavaScript] = useActionState(
    cambiarClavePropiaSinJavaScript,
    null,
  );
  const [estadoDelServidorVisto, setEstadoDelServidorVisto] = useState(false);
  const { valores, errores, cambiar, setErrores } = useCampos(INICIALES, VINCULADOS);
  const { pendiente, aviso, enviar, avisar, limpiarAviso } = useEnvio();
  const delServidor = estadoDelServidor && !estadoDelServidorVisto ? estadoDelServidor : null;
  const erroresVisibles = delServidor ? { ...delServidor.errores, ...errores } : errores;
  const avisoVisible =
    aviso ??
    (delServidor
      ? { tipo: delServidor.tipo, texto: delServidor.mensaje, detalles: [], clave: 0 }
      : null);

  function cambiarCampo(campo: keyof typeof INICIALES, valor: string) {
    setEstadoDelServidorVisto(true);
    cambiar(campo, valor);
  }

  function alEnviar(evento: FormEvent<HTMLFormElement>) {
    evento.preventDefault();
    if (pendiente) {
      return;
    }
    setEstadoDelServidorVisto(true);

    const encontrados = {
      actual: valores.actual ? undefined : "Escribe tu contraseña actual.",
      ...erroresDeClaveNueva(valores),
    };
    if (encontrados.actual || encontrados.nueva || encontrados.confirmacion) {
      setErrores(encontrados);
      avisar("error", MENSAJE_REVISAR_CAMPOS);
      enfocarPrimerInvalido(formulario.current);
      return;
    }

    limpiarAviso();
    enviar(
      () => cambiarClavePropia(valores),
      (resultado) => {
        if (resultado.ok) {
          avisar("exito", resultado.mensaje);
          window.location.replace(resultado.destino ?? RUTA_PORTAL);
          return;
        }
        setErrores(resultado.errores);
        avisar("error", resultado.mensaje);
        enfocarPrimerInvalido(formulario.current);
      },
    );
  }

  return (
    <form action={accionSinJavaScript} ref={formulario} onSubmit={alEnviar} noValidate aria-labelledby={idTitulo} className="w-full">
      <input type="text" name="username" autoComplete="username" hidden readOnly value={usuario} />
      <div className="flex flex-col gap-3">
        <CampoDeContrasena
          etiqueta="Contraseña actual"
          nombre="actual"
          autocompletar="current-password"
          valor={valores.actual}
          error={erroresVisibles.actual}
          alCambiar={(valor) => cambiarCampo("actual", valor)}
        />
        <CampoDeContrasena
          etiqueta="Contraseña nueva"
          nombre="nueva"
          autocompletar="new-password"
          valor={valores.nueva}
          error={erroresVisibles.nueva}
          ayuda={AYUDA_DE_CLAVE}
          alCambiar={(valor) => cambiarCampo("nueva", valor)}
        />
        <CampoDeContrasena
          etiqueta="Repite la contraseña nueva"
          nombre="confirmacion"
          autocompletar="new-password"
          valor={valores.confirmacion}
          error={erroresVisibles.confirmacion}
          alCambiar={(valor) => cambiarCampo("confirmacion", valor)}
        />
      </div>
      <Boton type="submit" funcionaSinJavaScript cargando={pendiente} textoCargando="Guardando" className="mt-3 h-12 w-full text-base">
        <KeyRound aria-hidden="true" size={18} />
        Guardar contraseña nueva
      </Boton>
      <ZonaDeAviso aviso={avisoVisible} className="mt-4 min-h-12" />
    </form>
  );
}
