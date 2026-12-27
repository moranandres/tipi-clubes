import type { Respuesta } from "../../apoyo/api.ts";
import { ASUNTO_DE_RECUPERACION, enlaceDe } from "../../apoyo/buzon.ts";
import { caso, type Caso } from "../../apoyo/caso.ts";
import { esperarHasta } from "../../apoyo/contenedores.ts";
import { crearCuenta, type CuentaCreada } from "../../apoyo/datos.ts";
import { reservar } from "../../apoyo/reserva.ts";

const ENLACE_NO_VALIDO = "El enlace no es válido o ya expiró. Solicite uno nuevo.";
const MINUTO = 60_000;
const LARGO_DEL_TOKEN = 43;

function contarCorreos(e: Caso, cuenta: CuentaCreada): Promise<number> {
  return e.buzon.correos(cuenta.email, ASUNTO_DE_RECUPERACION, e.inicio).then((correos) => correos.length);
}

async function pedirEnlace(e: Caso, cuenta: CuentaCreada, anteriores = 0): Promise<string> {
  await e.previo(cuenta, "POST", "/api/auth/recuperar", { cuerpo: { identificador: cuenta.usuario } });
  const correos = await e.buzon.esperar(cuenta.email, ASUNTO_DE_RECUPERACION, e.inicio, anteriores + 1);
  const ultimo = correos.at(-1);
  e.exigir(correos.length === anteriores + 1 && ultimo !== undefined, `el enlace de ${cuenta.usuario} llegó al buzón de pruebas`);
  const { token } = enlaceDe(ultimo!);
  e.exigir(token.length === LARGO_DEL_TOKEN, `el token del enlace tiene ${LARGO_DEL_TOKEN} caracteres`);
  return token;
}

function restablecer(e: Caso, paso: number, cuenta: CuentaCreada, token: string, passwordNueva: string) {
  reservar(token, passwordNueva);
  return e.paso(paso, cuenta, "POST", "/api/auth/restablecer", { cuerpo: { token, passwordNueva } });
}

async function ingresar(e: Caso, paso: number, cuenta: CuentaCreada, password: string): Promise<void> {
  const ingreso = await e.paso(paso, cuenta, "POST", "/api/auth/login", {
    cuerpo: { identificador: cuenta.usuario, password },
  });
  e.igual("usuario de la sesión", ingreso.datos.usuario?.username, cuenta.usuario);
}

async function codigoAlIngresar(e: Caso, cuenta: CuentaCreada, password: string): Promise<number> {
  const { codigo } = await e.consultar(null, "POST", "/api/auth/login", { cuerpo: { identificador: cuenta.usuario, password } });
  return codigo;
}

function sinContenido(e: Caso, respuesta: Respuesta<unknown>): void {
  e.igual("tamaño del contenido", respuesta.bytes.length, 0);
}

caso(
  "CU-003-EE-1-PP-2",
  async (e) => {
    const cuenta = await crearCuenta(e, "elena", e.usuario("ecardenas.cp003-1-2"));
    await pedirEnlace(e, cuenta);
    await pedirEnlace(e, cuenta, 1);
    const cuerpo = { identificador: cuenta.usuario };

    const tercera = await e.paso(1, cuenta, "POST", "/api/auth/recuperar", { cuerpo });
    await e.pasoManual(2, async () => {
      await e.buzon.esperar(cuenta.email, ASUNTO_DE_RECUPERACION, e.inicio, 3);
      e.igual("correos de la cuenta", await contarCorreos(e, cuenta), 3);
    });

    const cuarta = await e.paso(3, cuenta, "POST", "/api/auth/recuperar", { cuerpo });
    const pedido = Date.now();
    e.igual("respuesta de la cuarta solicitud", [cuarta.codigo, cuarta.bytes.toString("utf8")], [tercera.codigo, tercera.bytes.toString("utf8")]);
    await e.pasoManual(4, async () => {
      await esperarHasta(pedido + MINUTO);
      e.igual("correos de la cuenta un minuto después", await contarCorreos(e, cuenta), 3);
    });

    const { datos } = await e.paso(5, "marina", "GET", "/api/auditoria", {
      consulta: { accion: "RECUPERACION_SOLICITADA", usuario: cuenta.usuario },
    });
    e.igual("registros RECUPERACION_SOLICITADA", datos.totalElementos, 4);
    e.igual("detalle del último registro", datos.contenido?.[0]?.detalle, "Límite de solicitudes por cuenta alcanzado; no se envió correo");
    e.igual("código al ingresar con la misma contraseña", await codigoAlIngresar(e, cuenta, cuenta.clave), 200);
  },
  4,
);

caso(
  "CU-003-EE-2-PP-1",
  async (e) => {
    const identificador = e.usuario("nquiroga.003-2-1");
    const previas = await e.previo("marina", "GET", "/api/usuarios", { consulta: { q: identificador } });
    e.exigir(previas.totalElementos === 0, `no existe ninguna cuenta con el usuario ${identificador}`);
    const correosPrevios = await e.buzon.total();

    const solicitud = await e.paso(1, "nadia", "POST", "/api/auth/recuperar", { cuerpo: { identificador } });
    const pedido = Date.now();
    sinContenido(e, solicitud);

    await e.pasoManual(2, async () => {
      await esperarHasta(pedido + MINUTO);
      e.igual("correos del buzón", await e.buzon.total(), correosPrevios);
    });

    const { datos } = await e.paso(3, "marina", "GET", "/api/auditoria", {
      consulta: { accion: "RECUPERACION_SOLICITADA", usuario: identificador },
    });
    e.igual("registros RECUPERACION_SOLICITADA", datos.totalElementos, 1);
    e.igual("detalle del registro", datos.contenido?.[0]?.detalle, "Identificador no registrado; no se envió correo");

    const cuentas = await e.consultar("marina", "GET", "/api/usuarios", { consulta: { q: identificador } });
    e.igual("cuentas con ese usuario", cuentas.datos.totalElementos, 0);
  },
  4,
);

caso("CU-003-EE-3-PP-1", async (e) => {
  const cuenta = await crearCuenta(e, "elena", e.usuario("ecardenas.cp003-3-1"));
  const token = await pedirEnlace(e, cuenta);
  const pedido = Date.now();
  e.anotarHecho("El enlace se pidió y llegó al buzón de pruebas. Desde ahora se cuentan los 31 minutos.");

  await e.pasoManual(1, () => esperarHasta(pedido + 31 * MINUTO));
  e.mensaje(await restablecer(e, 2, cuenta, token, "Recuperada331"), ENLACE_NO_VALIDO);
  await ingresar(e, 3, cuenta, cuenta.clave);
});

caso("CU-003-EE-3-PP-2", async (e) => {
  const cuenta = await crearCuenta(e, "elena", e.usuario("ecardenas.cp003-3-2"));
  const token = await pedirEnlace(e, cuenta);
  reservar("Recuperada332");
  await e.previo(cuenta, "POST", "/api/auth/restablecer", { cuerpo: { token, passwordNueva: "Recuperada332" } });

  e.mensaje(await restablecer(e, 1, cuenta, token, "OtraClave332"), ENLACE_NO_VALIDO);
  await ingresar(e, 2, cuenta, "Recuperada332");
  e.igual("código al ingresar con la contraseña del segundo intento", await codigoAlIngresar(e, cuenta, "OtraClave332"), 401);
});

caso("CU-003-EE-3-PP-3", async (e) => {
  const cuenta = await crearCuenta(e, "elena", e.usuario("ecardenas.cp003-3-3"));
  const token = await pedirEnlace(e, cuenta);
  const cambiado = `${token.startsWith("A") ? "B" : "A"}${token.slice(1)}`;

  await e.variante("Letra cambiada", async () => {
    e.mensaje(await restablecer(e, 1, cuenta, cambiado, "Recuperada333"), ENLACE_NO_VALIDO);
  });
  await e.variante("Token recortado", async () => {
    e.campoInvalido(await restablecer(e, 2, cuenta, token.slice(0, -3), "Recuperada333"), "token", ENLACE_NO_VALIDO);
  });
  await ingresar(e, 3, cuenta, cuenta.clave);

  const validacion = await e.consultar(null, "POST", "/api/auth/restablecer/validar", { cuerpo: { token } });
  e.igual("código al validar el enlace original", validacion.codigo, 204);
});

caso("CU-003-EE-3-PP-4", async (e) => {
  const elena = await crearCuenta(e, "elena", e.usuario("ecardenas.cp003-3-4"));
  const oscar = { ...(await crearCuenta(e, "oscar", e.usuario("omedina.cp003-3-4"))), papel: "otra" as const };
  const inicio = Date.now();
  const deElena = await pedirEnlace(e, elena);
  const deOscar = await pedirEnlace(e, oscar);
  const pedido = Date.now();
  e.exigir(pedido - inicio < MINUTO, "los dos enlaces se pidieron en el mismo minuto");
  e.anotarHecho("Las dos cuentas pidieron su enlace. Desde ahora se cuentan los 29 y los 31 minutos.");

  await esperarHasta(pedido + 29 * MINUTO);
  sinContenido(e, await restablecer(e, 1, elena, deElena, "Recuperada334"));
  await e.pasoManual(2, () => esperarHasta(pedido + 31 * MINUTO));
  e.mensaje(await restablecer(e, 3, oscar, deOscar, "Recuperada335"), ENLACE_NO_VALIDO);

  e.igual("código al ingresar Elena con la contraseña nueva", await codigoAlIngresar(e, elena, "Recuperada334"), 200);
  e.igual("código al ingresar Óscar con la contraseña anterior", await codigoAlIngresar(e, oscar, oscar.clave), 200);
});

caso("CU-003-EE-4-PP-1", async (e) => {
  const cuenta = await crearCuenta(e, "elena", e.usuario("ecardenas.cp003-4-1"));
  const token = await pedirEnlace(e, cuenta);

  await e.variante("Contraseña repetida", async () => {
    e.mensaje(await restablecer(e, 1, cuenta, token, cuenta.clave), "La contraseña nueva debe ser distinta de la actual.");
  });
  await e.variante("Contraseña distinta", async () => {
    sinContenido(e, await restablecer(e, 2, cuenta, token, "Recuperada341"));
  });

  e.igual("código al ingresar con la contraseña nueva", await codigoAlIngresar(e, cuenta, "Recuperada341"), 200);
  const validacion = await e.consultar(null, "POST", "/api/auth/restablecer/validar", { cuerpo: { token } });
  e.igual("código al validar el enlace usado", validacion.codigo, 400);
});
