import { setTimeout as esperar } from "node:timers/promises";
import type { Respuesta } from "../../apoyo/api.ts";
import { caso, type Caso, type CuentaPropia } from "../../apoyo/caso.ts";
import { crearCuenta } from "../../apoyo/datos.ts";
import { hoy } from "../../apoyo/fechas.ts";

const CREDENCIAL_RECHAZADA = "Usuario o contraseña incorrectos, o cuenta temporalmente no disponible.";
const INCORRECTA = "Incorrecta2026";
const TRES_ESPACIOS = "   ";
const MINUTO = 60_000;
const INTENTOS_PARA_BLOQUEAR = 5;
const SEGUNDOS_DE_BLOQUEO = 900;

function sinSesion(e: Caso, respuesta: Respuesta<{ accessToken?: string } | undefined>): void {
  e.igual("sesión abierta", respuesta.datos?.accessToken !== undefined, false);
}

async function fallosDesdeEstaDireccion(e: Caso): Promise<number | undefined> {
  const { datos } = await e.consultar("marina", "GET", "/api/auditoria", {
    consulta: { accion: "LOGIN_FALLIDO", desde: hoy(), hasta: hoy(), tamano: 100 },
  });
  return datos.contenido?.filter(({ ip }) => ip === e.ip).length;
}

async function fallarVeces(e: Caso, paso: number, cuenta: CuentaPropia, veces: number): Promise<void> {
  for (let intento = 1; intento <= veces; intento += 1) {
    await e.variante(`Intento ${intento}`, async () => {
      const respuesta = await e.paso(paso, cuenta, "POST", "/api/auth/login", {
        cuerpo: { identificador: cuenta.usuario, password: INCORRECTA },
      });
      e.mensaje(respuesta, CREDENCIAL_RECHAZADA);
      sinSesion(e, respuesta);
    });
  }
}

async function ingresar(e: Caso, paso: number, cuenta: CuentaPropia): Promise<void> {
  const ingreso = await e.paso(paso, cuenta, "POST", "/api/auth/login", {
    cuerpo: { identificador: cuenta.usuario, password: cuenta.clave },
  });
  e.recordarSesion(cuenta.usuario, ingreso.datos.accessToken);
  e.igual("usuario de la sesión", ingreso.datos.usuario?.username, cuenta.usuario);
  const propia = await e.consultar(cuenta, "GET", "/api/auth/me", {});
  e.igual("código al usar la sesión", propia.codigo, 200);
}

caso("CU-001-EE-2-PP-1", async (e) => {
  const cuenta = await crearCuenta(e, "lucia", e.usuario("lcordero.cp001-2-1"));

  const ingreso = await e.paso(1, cuenta, "POST", "/api/auth/login", {
    cuerpo: { identificador: cuenta.usuario, password: INCORRECTA },
  });
  e.mensaje(ingreso, CREDENCIAL_RECHAZADA);
  sinSesion(e, ingreso);

  const auditoria = await e.paso(2, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "LOGIN_FALLIDO", usuario: cuenta.usuario },
  });
  const asiento = e.auditoria(auditoria, "LOGIN_FALLIDO", cuenta);
  e.igual("detalle del registro", asiento?.detalle, "Contraseña incorrecta");
});

caso("CU-001-EE-2-PP-2", async (e) => {
  const identificador = e.usuario("nadie.001-2-2");
  const cuentas = await e.previo("marina", "GET", "/api/usuarios", {});
  const previas = await e.previo("marina", "GET", "/api/usuarios", { consulta: { q: identificador } });
  e.exigir(previas.totalElementos === 0, `no existe ninguna cuenta con el usuario ${identificador}`);

  const ingreso = await e.paso(1, "nadia", "POST", "/api/auth/login", { cuerpo: { identificador, password: INCORRECTA } });
  e.mensaje(ingreso, CREDENCIAL_RECHAZADA);
  sinSesion(e, ingreso);

  const { datos } = await e.paso(2, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "LOGIN_FALLIDO", usuario: identificador },
  });
  e.igual("registros LOGIN_FALLIDO", datos.totalElementos, 1);
  e.igual("identificador del registro", datos.contenido?.[0]?.identificador, identificador);
  e.igual("detalle del registro", datos.contenido?.[0]?.detalle, "Identificador no registrado");
  e.igual("dirección IP del registro", datos.contenido?.[0]?.ip, e.ip);

  const despues = await e.consultar("marina", "GET", "/api/usuarios", {});
  e.igual("cuentas registradas", despues.datos.totalElementos, cuentas.totalElementos);
});

caso("CU-001-EE-2-PP-3", async (e) => {
  const cuenta = await crearCuenta(e, "ivan", e.usuario("iarboleda.cp001-2-3"));
  await e.previo("marina", "PATCH", "/api/usuarios/{id}/estado", { ruta: { id: cuenta.id }, cuerpo: { activo: false } });

  const ingreso = await e.paso(1, cuenta, "POST", "/api/auth/login", {
    cuerpo: { identificador: cuenta.usuario, password: cuenta.clave },
  });
  e.mensaje(ingreso, CREDENCIAL_RECHAZADA);
  sinSesion(e, ingreso);

  const auditoria = await e.paso(2, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "LOGIN_FALLIDO", usuario: cuenta.usuario },
  });
  const asiento = e.auditoria(auditoria, "LOGIN_FALLIDO", cuenta);
  e.igual("detalle del registro", asiento?.detalle, "Cuenta inactiva");

  const { datos } = await e.consultar("marina", "GET", "/api/usuarios/{id}", { ruta: { id: cuenta.id } });
  e.igual("cuenta activa", datos.activo, false);
});

caso("CU-001-EE-2-PP-4", async (e) => {
  const usuarioObligatorio = "El usuario o correo es obligatorio";
  const claveObligatoria = "La contraseña es obligatoria";
  const intentos = [
    { paso: 1, valor: "Usuario vacío", identificador: "", password: INCORRECTA, campo: "identificador", mensaje: usuarioObligatorio },
    { paso: 2, valor: "Usuario con espacios", identificador: TRES_ESPACIOS, password: INCORRECTA, campo: "identificador", mensaje: usuarioObligatorio },
    { paso: 3, valor: "Contraseña vacía", identificador: "lcordero", password: "", campo: "password", mensaje: claveObligatoria },
    { paso: 4, valor: "Contraseña con espacios", identificador: "lcordero", password: TRES_ESPACIOS, campo: "password", mensaje: claveObligatoria },
    { paso: 5, valor: "Usuario de 151 caracteres", identificador: "a".repeat(151), password: INCORRECTA, campo: "identificador", mensaje: "Máximo 150 caracteres" },
  ];
  for (const { paso, valor, identificador, password, campo, mensaje } of intentos) {
    await e.variante(valor, async () => {
      const respuesta = await e.paso(paso, null, "POST", "/api/auth/login", { cuerpo: { identificador, password } });
      e.campoInvalido(respuesta, campo, mensaje);
      sinSesion(e, respuesta);
    });
  }
  e.igual("intentos fallidos desde esta dirección", await fallosDesdeEstaDireccion(e), 0);
});

caso("CU-001-EE-2-PP-5", async (e) => {
  const cuentas = await e.previo("marina", "GET", "/api/usuarios", {});
  const fallosPrevios = (await fallosDesdeEstaDireccion(e)) ?? 0;
  const intentos = [
    { paso: 1, valor: "Inyección en el usuario", identificador: "' OR '1'='1", password: INCORRECTA },
    { paso: 2, valor: "Inyección que borra", identificador: "x'; DROP TABLE usuarios; --", password: INCORRECTA },
    { paso: 3, valor: "Inyección en la contraseña", identificador: "nadie.001-2-5", password: "' OR '1'='1" },
  ];
  for (const { paso, valor, identificador, password } of intentos) {
    await e.variante(valor, async () => {
      const respuesta = await e.paso(paso, "nadia", "POST", "/api/auth/login", { cuerpo: { identificador, password } });
      e.mensaje(respuesta, CREDENCIAL_RECHAZADA);
      sinSesion(e, respuesta);
    });
  }

  const recuento = await e.paso(4, "marina", "GET", "/api/usuarios", {});
  e.igual("cuentas registradas", recuento.datos.totalElementos, cuentas.totalElementos);
  e.igual("intentos fallidos en la auditoría", await fallosDesdeEstaDireccion(e), fallosPrevios + intentos.length);
});

caso("CU-001-EE-3-PP-1", async (e) => {
  const cuenta = await crearCuenta(e, "lucia", e.usuario("lcordero.cp001-3-1"));
  const ingresarCon = (paso: number, password: string) =>
    e.paso(paso, cuenta, "POST", "/api/auth/login", { cuerpo: { identificador: cuenta.usuario, password } });
  const bloqueado = (respuesta: Respuesta<{ accessToken?: string } | undefined>) => {
    e.mensaje(respuesta, "Demasiados intentos con este usuario desde esta conexión. Espera 15 minutos.");
    sinSesion(e, respuesta);
    return Number(respuesta.cabeceras["retry-after"]);
  };

  for (let paso = 1; paso < INTENTOS_PARA_BLOQUEAR; paso += 1) {
    const respuesta = await ingresarCon(paso, INCORRECTA);
    e.mensaje(respuesta, CREDENCIAL_RECHAZADA);
    sinSesion(e, respuesta);
  }
  e.igual("cabecera Retry-After", bloqueado(await ingresarCon(5, INCORRECTA)), SEGUNDOS_DE_BLOQUEO);
  const restantes = bloqueado(await ingresarCon(6, cuenta.clave));
  e.comprobar(
    "cabecera Retry-After",
    restantes > SEGUNDOS_DE_BLOQUEO - 60 && restantes <= SEGUNDOS_DE_BLOQUEO,
    "entre 841 y 900 segundos",
    restantes,
  );

  const auditoria = await e.paso(7, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "CUENTA_BLOQUEADA", usuario: cuenta.usuario },
  });
  e.auditoria(auditoria, "CUENTA_BLOQUEADA", cuenta);
});

caso("CU-001-EE-3-PP-2", async (e) => {
  const cuenta = await crearCuenta(e, "lucia", e.usuario("lcordero.cp001-3-2"));
  await fallarVeces(e, 1, cuenta, 4);
  await ingresar(e, 2, cuenta);
  await fallarVeces(e, 3, cuenta, 4);
  await ingresar(e, 4, cuenta);
});

caso("CU-001-EE-3-PP-3", async (e) => {
  const cuenta = await crearCuenta(e, "lucia", e.usuario("lcordero.cp001-3-3"));
  for (let intento = 1; intento <= INTENTOS_PARA_BLOQUEAR; intento += 1) {
    const { codigo } = await e.consultar(null, "POST", "/api/auth/login", {
      cuerpo: { identificador: cuenta.usuario, password: INCORRECTA },
    });
    const previsto = intento < INTENTOS_PARA_BLOQUEAR ? 401 : 429;
    e.exigir(codigo === previsto, `el intento ${intento} con la contraseña incorrecta responde con el código ${previsto}`);
  }
  const quintoIntento = Date.now();
  const esperarHasta = (transcurrido: number) => esperar(Math.max(0, quintoIntento + transcurrido - Date.now()));

  await esperarHasta(14 * MINUTO);
  const bloqueado = await e.paso(1, cuenta, "POST", "/api/auth/login", {
    cuerpo: { identificador: cuenta.usuario, password: cuenta.clave },
  });
  e.mensaje(bloqueado, "Demasiados intentos con este usuario desde esta conexión. Espera 1 minuto.");
  sinSesion(e, bloqueado);

  await e.pasoManual(2, () => esperarHasta(15 * MINUTO + 5000));
  await ingresar(e, 3, cuenta);
});
