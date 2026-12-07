"use server";

import { api } from "@/lib/api/cliente";
import { conSesion, exigirAutenticacion, intentar, tokenDeSesion, type Resultado } from "@/lib/api/con-sesion";
import { idDe } from "@/lib/portal/validacion";
import { falloDeApi, fueCorrecta, revalidarPortal } from "./fallo";
import { accionCorrecta, accionFallida, type ResultadoDeAccion } from "./resultado";

const SIN_RESPUESTA = 0;
const CONFLICTO = 409;
const DEMASIADAS_SOLICITUDES = 429;
const PUERTA_DE_ENLACE = 502;
const NO_DISPONIBLE = 503;
const ESPERA_DE_PRUEBA_MS = 45000;

const MENSAJE_RESPALDO_EN_CURSO =
  "Respaldo en curso. La página se actualizará sola hasta que termine.";
const MENSAJE_VERIFICACION_EN_CURSO =
  "Verificación en curso. La página se actualizará sola hasta que termine.";
const MENSAJE_OCUPADO = "Ya hay un respaldo o una verificación en curso. Espera a que termine.";
const MENSAJE_DESHABILITADO = "Los respaldos están deshabilitados en este servidor.";
const MENSAJE_NO_INICIO =
  "El servidor no pudo iniciar la tarea. Vuelve a intentarlo en unos minutos.";
const MENSAJE_SIN_SERVICIO =
  "El servidor de TIPI 3.0 no responde. Vuelve a intentarlo en unos minutos.";
const MENSAJE_ID_INVALIDO = "El respaldo indicado no es válido. Vuelve a la lista y actualízala.";
const MENSAJE_CLAVE_DISTINTA =
  "Este respaldo se cifró con otra clave. Con la clave que tiene hoy el servidor no se puede verificar.";
const MENSAJE_SIN_ARCHIVO =
  "El archivo de este respaldo ya no está en el servidor, así que no se puede verificar.";
const MENSAJE_NO_COMPLETADO = "Solo se pueden verificar respaldos completados.";

const MENSAJE_PRUEBA_SIN_RESPUESTA =
  "El servidor de TIPI 3.0 no respondió a tiempo. Puede que el servidor de correo esté tardando; revisa el historial de avisos en unos minutos.";
const MENSAJE_PRUEBA_RECHAZADA = "El servidor de correo rechazó la prueba o no respondió.";
const MENSAJE_PRUEBA_LIMITE = "Ya enviaste varias pruebas seguidas. Espera unos minutos antes de enviar otra.";

const NO_PUDO_INICIAR = /coordinar|segundo plano/i;

function conflictoDeVerificacion(detalle: string | null): string {
  const texto = detalle ?? "";
  if (/en curso/i.test(texto)) {
    return MENSAJE_OCUPADO;
  }
  if (/clave/i.test(texto)) {
    return MENSAJE_CLAVE_DISTINTA;
  }
  if (/archivo/i.test(texto)) {
    return MENSAJE_SIN_ARCHIVO;
  }
  if (/solo se verifican/i.test(texto)) {
    return MENSAJE_NO_COMPLETADO;
  }
  return MENSAJE_OCUPADO;
}

function fallo(respuesta: Resultado<unknown>, alConflicto: (detalle: string | null) => string): ResultadoDeAccion {
  exigirAutenticacion(respuesta);
  if (respuesta.estado === SIN_RESPUESTA) {
    return accionFallida(MENSAJE_SIN_SERVICIO);
  }
  if (respuesta.estado === CONFLICTO) {
    revalidarPortal();
    return accionFallida(alConflicto(respuesta.detalle));
  }
  if (respuesta.estado === NO_DISPONIBLE) {
    return accionFallida(
      NO_PUDO_INICIAR.test(respuesta.detalle ?? "") ? MENSAJE_NO_INICIO : MENSAJE_DESHABILITADO,
    );
  }
  return falloDeApi(respuesta);
}

export async function respaldarAhora(): Promise<ResultadoDeAccion> {
  const token = await tokenDeSesion();
  const respuesta = await intentar(api.POST("/api/respaldos", conSesion(token)));

  if (!fueCorrecta(respuesta)) {
    return fallo(respuesta, () => MENSAJE_OCUPADO);
  }

  revalidarPortal();
  return accionCorrecta(MENSAJE_RESPALDO_EN_CURSO);
}

export async function verificarRespaldo(id: number): Promise<ResultadoDeAccion> {
  const respaldo = idDe(id);
  if (!respaldo) {
    return accionFallida(MENSAJE_ID_INVALIDO);
  }

  const token = await tokenDeSesion();
  const respuesta = await intentar(
    api.POST("/api/respaldos/{id}/verificacion", {
      ...conSesion(token),
      params: { path: { id: respaldo } },
    }),
  );

  if (!fueCorrecta(respuesta)) {
    return fallo(respuesta, conflictoDeVerificacion);
  }

  revalidarPortal();
  return accionCorrecta(MENSAJE_VERIFICACION_EN_CURSO);
}

export async function enviarCorreoDePrueba(): Promise<ResultadoDeAccion> {
  const token = await tokenDeSesion();
  const respuesta = await intentar(
    api.POST("/api/correo/prueba", {
      ...conSesion(token),
      signal: AbortSignal.timeout(ESPERA_DE_PRUEBA_MS),
    }),
  );

  if (fueCorrecta(respuesta)) {
    revalidarPortal();
    const destino = respuesta.datos?.destinatario;
    return accionCorrecta(
      destino
        ? `Correo de prueba enviado a ${destino}. Si no aparece en unos minutos, revisa la carpeta de correo no deseado.`
        : "Correo de prueba enviado. Si no aparece en unos minutos, revisa la carpeta de correo no deseado.",
    );
  }

  exigirAutenticacion(respuesta);
  if (respuesta.estado === SIN_RESPUESTA) {
    return accionFallida(MENSAJE_PRUEBA_SIN_RESPUESTA);
  }
  if (respuesta.estado === PUERTA_DE_ENLACE) {
    revalidarPortal();
    return accionFallida(respuesta.detalle ?? MENSAJE_PRUEBA_RECHAZADA);
  }
  if (respuesta.estado === DEMASIADAS_SOLICITUDES) {
    return accionFallida(respuesta.detalle ?? MENSAJE_PRUEBA_LIMITE);
  }
  return falloDeApi(respuesta);
}
