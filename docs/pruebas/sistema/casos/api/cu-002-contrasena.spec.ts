import type { Respuesta } from "../../apoyo/api.ts";
import { caso, type Caso, type CuentaPropia } from "../../apoyo/caso.ts";
import { abrirSesion, crearCuenta } from "../../apoyo/datos.ts";
import { reservar } from "../../apoyo/reserva.ts";

const EQUIVOCADA = "Equivocada2026";
const ACTUAL_INCORRECTA = "La contraseña actual es incorrecta.";
const DEMASIADOS_INTENTOS = "Demasiados intentos con este usuario desde esta conexión. Espera 15 minutos.";
const LARGO_NO_ADMITIDO = "La contraseña debe tener entre 10 y 64 caracteres, con mayúscula, minúscula y número.";
const DEMASIADOS_BYTES = "La contraseña es demasiado larga. Quita algunas tildes o eñes, o acórtala.";
const INTENTOS_ANTES_DEL_BLOQUEO = 4;
const SEGUNDOS_DE_BLOQUEO = 900;

function cambiar(e: Caso, paso: number, cuenta: CuentaPropia, passwordNueva: string, passwordActual = cuenta.clave) {
  return e.paso(paso, cuenta, "POST", "/api/auth/cambiar-password", { cuerpo: { passwordActual, passwordNueva } });
}

function retryAfter(e: Caso, respuesta: Respuesta<unknown>, minimo: number): void {
  const segundos = Number(respuesta.cabeceras["retry-after"]);
  e.comprobar(
    "cabecera Retry-After",
    segundos >= minimo && segundos <= SEGUNDOS_DE_BLOQUEO,
    minimo === SEGUNDOS_DE_BLOQUEO ? "900 segundos" : `entre ${minimo} y 900 segundos`,
    segundos,
  );
}

async function codigoAlIngresar(e: Caso, cuenta: CuentaPropia, password: string): Promise<number> {
  const { codigo } = await e.consultar(null, "POST", "/api/auth/login", { cuerpo: { identificador: cuenta.usuario, password } });
  return codigo;
}

caso("CU-002-EE-1-PP-1", async (e) => {
  const cuenta = await crearCuenta(e, "lucia", e.usuario("lcordero.cp002-1-1"));
  const passwordNueva = "NuevaClave211";
  reservar(passwordNueva);
  const { totalElementos: cambiosPrevios } = await e.previo("marina", "GET", "/api/auditoria", {
    consulta: { accion: "PASSWORD_CAMBIADA", usuario: cuenta.usuario },
  });
  const telefono = await abrirSesion(e, cuenta);
  await abrirSesion(e, cuenta);

  const cambio = await cambiar(e, 1, cuenta, passwordNueva);
  const nueva = e.recordarSesion(cuenta.usuario, cambio.datos.accessToken);

  const propia = await e.paso(2, cuenta, "GET", "/api/auth/me", {});
  e.igual("usuario de la sesión", propia.datos.username, cuenta.usuario);

  e.recordarSesion(cuenta.usuario, telefono);
  await e.paso(3, cuenta, "GET", "/api/auth/me", {});
  e.recordarSesion(cuenta.usuario, nueva);

  const auditoria = await e.paso(4, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "PASSWORD_CAMBIADA", usuario: cuenta.usuario },
  });
  e.igual("registros nuevos PASSWORD_CAMBIADA", (auditoria.datos.totalElementos ?? 0) - (cambiosPrevios ?? 0), 1);
  const [asiento] = auditoria.datos.contenido ?? [];
  e.igual("persona y dirección IP del registro", [asiento?.identificador, asiento?.ip], [cuenta.usuario, e.ip]);

  e.igual("código al ingresar con la contraseña anterior", await codigoAlIngresar(e, cuenta, cuenta.clave), 401);
});

caso("CU-002-EE-1-PP-2", async (e) => {
  const cuenta = await crearCuenta(e, "lucia", e.usuario("lcordero.cp002-1-2"));
  const intentos = [
    { paso: 1, valor: "9 caracteres", nueva: "Abcdefg12", rechazo: LARGO_NO_ADMITIDO },
    { paso: 2, valor: "10 caracteres", nueva: "Abcdefgh12", rechazo: null },
    { paso: 3, valor: "64 caracteres", nueva: `Aa1${"b".repeat(61)}`, rechazo: null },
    { paso: 4, valor: "65 caracteres", nueva: `Aa1${"b".repeat(62)}`, rechazo: LARGO_NO_ADMITIDO },
    { paso: 5, valor: "72 bytes", nueva: `Aa1${"b".repeat(53)}${"ñ".repeat(8)}`, rechazo: null },
    { paso: 6, valor: "73 bytes", nueva: `Aa1${"b".repeat(52)}${"ñ".repeat(9)}`, rechazo: DEMASIADOS_BYTES },
  ];
  reservar(...intentos.map(({ nueva }) => nueva));

  let vigente = cuenta.clave;
  for (const { paso, valor, nueva, rechazo } of intentos) {
    await e.variante(valor, async () => {
      const cambio = await cambiar(e, paso, cuenta, nueva, vigente);
      if (rechazo !== null) {
        e.campoInvalido(cambio, "passwordNueva", rechazo);
        return;
      }
      e.comprobar("sesión nueva", cambio.datos.accessToken !== undefined, "una sesión nueva", cambio.datos.accessToken ?? null);
      e.recordarSesion(cuenta.usuario, cambio.datos.accessToken);
      vigente = nueva;
    });
  }
  e.igual("código al ingresar con la contraseña de 72 bytes", await codigoAlIngresar(e, cuenta, intentos[4]?.nueva ?? ""), 200);
});

caso("CU-002-EE-2-PP-1", async (e) => {
  const cuenta = await crearCuenta(e, "lucia", e.usuario("lcordero.cp002-2-1"));

  const cambio = await cambiar(e, 1, cuenta, "NuevaClave221", EQUIVOCADA);
  e.mensaje(cambio, ACTUAL_INCORRECTA);

  const propia = await e.paso(2, cuenta, "GET", "/api/auth/me", {});
  e.igual("usuario de la sesión", propia.datos.username, cuenta.usuario);

  await e.paso(3, cuenta, "POST", "/api/auth/login", { cuerpo: { identificador: cuenta.usuario, password: cuenta.clave } });

  const auditoria = await e.paso(4, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "CAMBIO_PASSWORD_FALLIDO", usuario: cuenta.usuario },
  });
  e.auditoria(auditoria, "CAMBIO_PASSWORD_FALLIDO", cuenta);
});

caso("CU-002-EE-2-PP-2", async (e) => {
  const cuenta = await crearCuenta(e, "lucia", e.usuario("lcordero.cp002-2-2"));

  for (let intento = 1; intento <= INTENTOS_ANTES_DEL_BLOQUEO; intento += 1) {
    await e.variante(`Intento ${intento}`, async () => {
      e.mensaje(await cambiar(e, 1, cuenta, "NuevaClave222", EQUIVOCADA), ACTUAL_INCORRECTA);
    });
  }

  const quinto = await cambiar(e, 2, cuenta, "NuevaClave222", EQUIVOCADA);
  e.mensaje(quinto, DEMASIADOS_INTENTOS);
  retryAfter(e, quinto, SEGUNDOS_DE_BLOQUEO);

  const ingreso = await e.paso(3, cuenta, "POST", "/api/auth/login", {
    cuerpo: { identificador: cuenta.usuario, password: cuenta.clave },
  });
  e.mensaje(ingreso, DEMASIADOS_INTENTOS);
  retryAfter(e, ingreso, SEGUNDOS_DE_BLOQUEO - 59);

  const cambios = await e.consultar("marina", "GET", "/api/auditoria", {
    consulta: { accion: "PASSWORD_CAMBIADA", usuario: cuenta.usuario },
  });
  e.igual("cambios de contraseña después del definitivo", cambios.datos.totalElementos, 1);
});

caso("CU-002-EE-3-PP-1", async (e) => {
  const cuenta = await crearCuenta(e, "lucia", e.usuario("lcordero.cp002-3-1"));

  const cambio = await cambiar(e, 1, cuenta, cuenta.clave);
  e.mensaje(cambio, "La contraseña nueva debe ser distinta de la actual.");

  const propia = await e.paso(2, cuenta, "GET", "/api/auth/me", {});
  e.igual("usuario de la sesión", propia.datos.username, cuenta.usuario);

  e.igual("código al ingresar con la misma contraseña", await codigoAlIngresar(e, cuenta, cuenta.clave), 200);
});

caso("CU-002-EE-5-PP-1", async (e) => {
  const cuenta = await crearCuenta(e, "lucia", e.usuario("lcordero.cp002-5-1"));
  const telefono = await abrirSesion(e, cuenta);
  const laboratorio = await abrirSesion(e, cuenta);

  const cierre = await e.paso(1, cuenta, "POST", "/api/auth/cerrar-sesiones", {});
  e.igual("tamaño del contenido", cierre.bytes.length, 0);

  e.recordarSesion(cuenta.usuario, telefono);
  await e.paso(2, cuenta, "GET", "/api/auth/me", {});
  e.recordarSesion(cuenta.usuario, laboratorio);
  await e.paso(3, cuenta, "GET", "/api/auth/me", {});

  const ingreso = await e.paso(4, cuenta, "POST", "/api/auth/login", {
    cuerpo: { identificador: cuenta.usuario, password: cuenta.clave },
  });
  e.recordarSesion(cuenta.usuario, ingreso.datos.accessToken);
  const propia = await e.consultar(cuenta, "GET", "/api/auth/me", {});
  e.igual("código al usar la sesión nueva", propia.codigo, 200);

  const auditoria = await e.paso(5, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "SESIONES_CERRADAS", usuario: cuenta.usuario },
  });
  e.auditoria(auditoria, "SESIONES_CERRADAS", cuenta);
});
