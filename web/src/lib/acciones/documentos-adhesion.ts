"use server";

import { api } from "@/lib/api/cliente";
import { conSesion, intentar, tokenDeSesion } from "@/lib/api/con-sesion";
import {
  LONGITUD_DE_FIRMA,
  errorDeArchivo,
  formatoPorFirma,
} from "@/lib/portal/reglas-autorizaciones";
import {
  CAMPOS_DE_DOCUMENTO_DE_ADHESION,
  LIMITES_DE_DOCUMENTO_DE_ADHESION,
  validarDocumentoDeAdhesion,
  type DatosDeDocumentoDeAdhesion,
} from "@/lib/portal/reglas-documentos-adhesion";
import { hoyEnGuayaquil } from "@/lib/portal/tiempo";
import { hayErrores, idDe, textoDe } from "@/lib/portal/validacion";
import { falloConDatosAlDia, falloDeApi, revalidarPortal, type PistaDeCampo } from "./fallo";
import {
  accionCorrecta,
  accionFallida,
  camposInvalidos,
  type ResultadoDeAccion,
} from "./resultado";

const LONGITUD_MAXIMA_DE_ENTRADA = 400;
const CAMPO_DE_ARCHIVO = "archivo";
const MENSAJE_SIN_INSTITUCION = "No se reconoce la institución a la que quieres adjuntar el documento.";
const MENSAJE_SIN_DOCUMENTO = "No se reconoce el documento que intentas retirar.";
const MENSAJE_FIRMA_INVALIDA =
  "El contenido del archivo no corresponde a un PDF, JPG o PNG. Vuelve a exportarlo o escanearlo.";

const PISTAS: readonly PistaDeCampo[] = [
  { patron: /archivo|PDF|imagen|formato|tamaño/i, campo: CAMPO_DE_ARCHIVO },
  { patron: /fecha/i, campo: "fechaDocumento" },
];

function leerDatos(formulario: FormData): DatosDeDocumentoDeAdhesion {
  return Object.fromEntries(
    CAMPOS_DE_DOCUMENTO_DE_ADHESION.map((campo) => [
      campo,
      textoDe(formulario.get(campo), LONGITUD_MAXIMA_DE_ENTRADA),
    ]),
  ) as DatosDeDocumentoDeAdhesion;
}

async function errorDelArchivo(archivo: File): Promise<string | undefined> {
  const error = errorDeArchivo({ nombre: archivo.name, tipo: archivo.type, tamano: archivo.size });
  if (error) {
    return error;
  }
  const firma = new Uint8Array(await archivo.slice(0, LONGITUD_DE_FIRMA).arrayBuffer());
  return formatoPorFirma(firma) ? undefined : MENSAJE_FIRMA_INVALIDA;
}

export async function registrarDocumentoDeAdhesion(
  identificador: unknown,
  formulario: unknown,
): Promise<ResultadoDeAccion> {
  const institucionId = idDe(identificador);
  if (!institucionId || !(formulario instanceof FormData)) {
    return accionFallida(MENSAJE_SIN_INSTITUCION);
  }

  const datos = leerDatos(formulario);
  const valor = formulario.get(CAMPO_DE_ARCHIVO);
  const archivo = valor instanceof File ? valor : null;
  const errores = validarDocumentoDeAdhesion(datos, archivo !== null, hoyEnGuayaquil());
  if (archivo) {
    errores.archivo = await errorDelArchivo(archivo);
  }
  if (hayErrores(errores) || !archivo) {
    return camposInvalidos(errores);
  }

  const referencia = datos.referencia.trim();
  const cuerpo = new FormData();
  cuerpo.append("tipo", datos.tipo);
  cuerpo.append("referencia", referencia);
  cuerpo.append("fechaDocumento", datos.fechaDocumento);
  cuerpo.append(CAMPO_DE_ARCHIVO, archivo, archivo.name);

  const token = await tokenDeSesion();
  const respuesta = await intentar(
    api.POST("/api/instituciones/{id}/documentos-adhesion", {
      ...conSesion(token),
      params: { path: { id: institucionId } },
      body: {
        tipo: datos.tipo,
        referencia,
        fechaDocumento: datos.fechaDocumento,
        archivo: archivo.name,
      },
      bodySerializer: () => cuerpo,
    }),
  );

  if (!respuesta.datos?.id) {
    return falloConDatosAlDia(respuesta, PISTAS);
  }

  revalidarPortal();
  return accionCorrecta("El documento de respaldo quedó registrado.");
}

export async function retirarDocumentoDeAdhesion(
  identificadorDeInstitucion: unknown,
  identificadorDeDocumento: unknown,
  motivoEscrito: unknown,
): Promise<ResultadoDeAccion> {
  const institucionId = idDe(identificadorDeInstitucion);
  const documentoId = idDe(identificadorDeDocumento);
  if (!institucionId || !documentoId) {
    return accionFallida(MENSAJE_SIN_DOCUMENTO);
  }

  const maximo = LIMITES_DE_DOCUMENTO_DE_ADHESION.motivo;
  const motivo = textoDe(motivoEscrito, maximo + 1).trim();
  if (!motivo) {
    return camposInvalidos({ motivo: "Escribe el motivo del retiro." });
  }
  if (motivo.length > maximo) {
    return camposInvalidos({ motivo: `Admite hasta ${maximo} caracteres.` });
  }

  const token = await tokenDeSesion();
  const respuesta = await intentar(
    api.POST("/api/instituciones/{id}/documentos-adhesion/{documentoId}/retiro", {
      ...conSesion(token),
      params: { path: { id: institucionId, documentoId } },
      body: { motivo },
    }),
  );

  if (!respuesta.datos) {
    return falloDeApi(respuesta, [{ patron: /motivo/i, campo: "motivo" }]);
  }

  revalidarPortal();
  return accionCorrecta("El documento se retiró y su archivo se eliminó.");
}
