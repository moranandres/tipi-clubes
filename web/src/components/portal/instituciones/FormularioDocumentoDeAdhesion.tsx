"use client";

import { Paperclip, Save } from "lucide-react";
import { useRef, useState, type FormEvent } from "react";
import { SelectorDeDocumento } from "@/components/portal/autorizaciones/SelectorDeDocumento";
import {
  enfocarPrimerInvalido,
  repartirErrores,
  useAlOcultar,
  useCampos,
  useEnfoque,
  useEnvio,
} from "@/components/portal/formularios/ganchos";
import { ZonaDeAviso } from "@/components/portal/formularios/ZonaDeAviso";
import { Boton } from "@/components/ui/Boton";
import { Campo } from "@/components/ui/Campo";
import { CampoSeleccion } from "@/components/ui/CampoSeleccion";
import { registrarDocumentoDeAdhesion } from "@/lib/acciones/documentos-adhesion";
import { MENSAJE_REVISAR_CAMPOS } from "@/lib/acciones/resultado";
import { dejarAvisos, olvidarAvisos } from "@/lib/portal/avisos-pendientes";
import {
  CAMPOS_CON_ERROR_DE_DOCUMENTO,
  CAMPOS_DE_DOCUMENTO_DE_ADHESION,
  LIMITES_DE_DOCUMENTO_DE_ADHESION,
  OPCIONES_DE_DOCUMENTO_DE_ADHESION,
  destinoDeAvisosDeDocumentos,
  validarDocumentoDeAdhesion,
  type CampoDeDocumentoDeAdhesion,
  type DatosDeDocumentoDeAdhesion,
} from "@/lib/portal/reglas-documentos-adhesion";
import { hoyEnGuayaquil } from "@/lib/portal/tiempo";
import { hayErrores } from "@/lib/portal/validacion";

type Props = {
  institucionId: number;
};

const INICIALES: DatosDeDocumentoDeAdhesion = { tipo: "", referencia: "", fechaDocumento: "" };

export function FormularioDocumentoDeAdhesion({ institucionId }: Props) {
  const formulario = useRef<HTMLFormElement>(null);
  const [abierto, setAbierto] = useState(false);
  const [archivo, setArchivo] = useState<File | null>(null);
  const [errorDeArchivo, setErrorDeArchivo] = useState<string | undefined>();
  const { valores, errores, cambiar, setValores, setErrores } = useCampos(INICIALES);
  const { pendiente, aviso, enviar, avisar, limpiarAviso } = useEnvio();
  const { contenedor, enfocar } = useEnfoque<HTMLDivElement>();
  const destino = destinoDeAvisosDeDocumentos(institucionId);

  function restablecer() {
    setAbierto(false);
    setValores(INICIALES);
    setErrores({});
    setArchivo(null);
    setErrorDeArchivo(undefined);
  }

  useAlOcultar(restablecer);

  function abrir() {
    limpiarAviso();
    olvidarAvisos(destino);
    setAbierto(true);
    requestAnimationFrame(() => formulario.current?.querySelector<HTMLElement>("select")?.focus());
  }

  function cerrar() {
    limpiarAviso();
    restablecer();
    enfocar("[data-abrir]");
  }

  function alEnviar(evento: FormEvent<HTMLFormElement>) {
    evento.preventDefault();
    if (pendiente) {
      return;
    }

    const { archivo: problemaDeArchivo, ...encontrados } = validarDocumentoDeAdhesion(
      valores,
      archivo !== null,
      hoyEnGuayaquil(),
    );
    if (hayErrores(encontrados) || problemaDeArchivo) {
      setErrores(encontrados);
      setErrorDeArchivo(errorDeArchivo ?? problemaDeArchivo);
      avisar("error", MENSAJE_REVISAR_CAMPOS);
      enfocarPrimerInvalido(formulario.current);
      return;
    }

    const datos = new FormData();
    for (const campo of CAMPOS_DE_DOCUMENTO_DE_ADHESION) {
      datos.set(campo, valores[campo]);
    }
    if (archivo) {
      datos.set("archivo", archivo, archivo.name);
    }

    limpiarAviso();
    enviar(
      () => registrarDocumentoDeAdhesion(institucionId, datos),
      (resultado) => {
        if (resultado.ok) {
          cerrar();
          dejarAvisos(destino, [resultado.mensaje]);
          return;
        }
        const { deCampos, ajenos } = repartirErrores<CampoDeDocumentoDeAdhesion>(
          resultado.errores,
          CAMPOS_CON_ERROR_DE_DOCUMENTO,
        );
        const { archivo: problema, ...deTexto } = deCampos;
        setErrores(deTexto);
        setErrorDeArchivo(problema);
        avisar("error", resultado.mensaje, ajenos);
        enfocarPrimerInvalido(formulario.current);
      },
    );
  }

  if (!abierto) {
    return (
      <div ref={contenedor} className="mt-4">
        <Boton avisoSinJavaScript data-abrir="" variante="secundario" textoCargando="" onClick={abrir}>
          <Paperclip aria-hidden="true" size={16} />
          Adjuntar documento
        </Boton>
      </div>
    );
  }

  return (
    <div ref={contenedor} className="mt-4 rounded-pieza border border-linea p-4 sm:p-5">
      <form
        method="post"
        ref={formulario}
        onSubmit={alEnviar}
        noValidate
        aria-label="Nuevo documento de respaldo"
      >
        <fieldset disabled={pendiente} className="min-w-0">
          <div className="grid gap-x-5 gap-y-3 sm:grid-cols-2">
            <CampoSeleccion
              etiqueta="Tipo de documento"
              name="tipo"
              required
              opciones={OPCIONES_DE_DOCUMENTO_DE_ADHESION}
              textoSinEleccion="Elige el tipo"
              value={valores.tipo}
              error={errores.tipo}
              onChange={(evento) => cambiar("tipo", evento.target.value)}
            />
            <Campo
              etiqueta="Fecha del documento"
              name="fechaDocumento"
              type="date"
              required
              className="cifras"
              max={hoyEnGuayaquil()}
              value={valores.fechaDocumento}
              error={errores.fechaDocumento}
              ayuda="La que consta en el documento. No puede ser futura."
              onChange={(evento) => cambiar("fechaDocumento", evento.target.value)}
            />
            <div className="min-w-0 sm:col-span-2">
              <Campo
                etiqueta="Referencia"
                name="referencia"
                type="text"
                autoComplete="off"
                required
                maxLength={LIMITES_DE_DOCUMENTO_DE_ADHESION.referencia}
                placeholder="Convenio N.º 012-2026"
                value={valores.referencia}
                error={errores.referencia}
                ayuda="El número o título con el que se identifica. La ven también la coordinación y consulta."
                onChange={(evento) => cambiar("referencia", evento.target.value)}
              />
            </div>
          </div>
          <div className="mt-3">
            <SelectorDeDocumento
              etiqueta="Archivo del documento"
              archivo={archivo}
              error={errorDeArchivo}
              reemplaza={false}
              deshabilitado={pendiente}
              alElegir={(elegido, problema) => {
                setArchivo(elegido);
                setErrorDeArchivo(problema);
              }}
            />
          </div>
        </fieldset>
        <div className="mt-2 flex flex-col gap-3 sm:flex-row sm:items-center">
          <Boton type="submit" cargando={pendiente} textoCargando="Cargando documento">
            <Save aria-hidden="true" size={16} />
            Registrar documento
          </Boton>
          <Boton variante="secundario" textoCargando="" disabled={pendiente} onClick={cerrar}>
            Cancelar
          </Boton>
        </div>
        <ZonaDeAviso aviso={aviso} className="mt-3" />
      </form>
    </div>
  );
}
