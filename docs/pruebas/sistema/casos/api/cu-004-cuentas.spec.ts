import type { Esquemas } from "../../apoyo/api.ts";
import { caso, type Caso } from "../../apoyo/caso.ts";
import { crearCuenta, institucionDe, reunir } from "../../apoyo/datos.ts";
import { reservar } from "../../apoyo/reserva.ts";

const PERSONA_DE_ENSAYO = { nombres: "Persona", apellidos: "De Ensayo", rolCodigo: "DOCENTE" };

function correo(e: Caso, inicio: string): string {
  return `${e.usuario(inicio)}@practica.tipi.test`;
}

async function administradoresActivos(e: Caso): Promise<{ id: number; username: string }[]> {
  const cuentas = await reunir(e, "marina", "/api/usuarios", { rol: "ADMIN", activo: true });
  return cuentas.map(({ id, username }) => ({ id: id ?? 0, username: username ?? "" })).sort((una, otra) => una.id - otra.id);
}

async function dejarSoloAMarina(e: Caso): Promise<number> {
  const previos = await administradoresActivos(e);
  const marina = previos.find(({ username }) => username === e.usuarioDe("marina"));
  if (!marina) {
    throw new Error("Marina no aparece entre los administradores activos.");
  }
  e.alTerminar("Comprobar los administradores activos", async () => {
    e.igual("administradores activos", await administradoresActivos(e), previos);
  });
  for (const { id, username } of previos.filter((cuenta) => cuenta.id !== marina.id)) {
    e.alTerminar(`Reactivar la cuenta ${username}`, async () => {
      await e.previo("marina", "PATCH", "/api/usuarios/{id}/estado", { ruta: { id }, cuerpo: { activo: true } });
    });
    await e.previo("marina", "PATCH", "/api/usuarios/{id}/estado", { ruta: { id }, cuerpo: { activo: false } });
  }
  return marina.id;
}

async function rechazarRepetida(e: Caso, cuerpo: Esquemas["UsuarioCrearRequest"], busqueda: string, mensaje: string): Promise<void> {
  const creacion = await e.paso(1, "marina", "POST", "/api/usuarios", { cuerpo });
  e.mensaje(creacion, mensaje);
  const { datos } = await e.paso(2, "marina", "GET", "/api/usuarios", { consulta: { q: busqueda } });
  e.igual("cuentas guardadas", datos.totalElementos, 0);
}

caso("CU-004-EE-1-PP-1", async (e) => {
  const username = e.usuario("iarboleda.cp004-1-1");
  const passwordTemporal = "TemporalCp0411";
  const institucionId = await institucionDe(e);
  const previas = await e.previo("marina", "GET", "/api/usuarios", { consulta: { q: username } });
  e.exigir(previas.totalElementos === 0, `no existe ninguna cuenta con el usuario ${username}`);

  const creacion = await e.paso(1, "marina", "POST", "/api/usuarios", {
    cuerpo: {
      username,
      email: correo(e, "iarboleda.cp004-1-1"),
      nombres: "Iván",
      apellidos: "Arboleda",
      rolCodigo: "DOCENTE",
      institucionId,
      passwordTemporal,
    },
  });
  const id = e.creado(creacion, "/api/usuarios");

  const busqueda = await e.paso(2, "marina", "GET", "/api/usuarios", { consulta: { q: username } });
  e.igual("cuentas con ese usuario", busqueda.datos.totalElementos, 1);
  const cuenta = busqueda.datos.contenido?.[0];
  e.igual("número de la cuenta", cuenta?.id, id);
  e.igual("cuenta activa", cuenta?.activo, true);
  e.igual("rol", cuenta?.rol, "DOCENTE");
  e.igual("institución", cuenta?.institucionId, institucionId);

  const ingreso = await e.paso(3, null, "POST", "/api/auth/login", {
    cuerpo: { identificador: username, password: passwordTemporal },
  });
  e.igual("debeCambiarPassword", ingreso.datos.usuario?.debeCambiarPassword, true);

  const auditoria = await e.paso(4, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "USUARIO_CREADO", entidadId: id },
  });
  e.auditoria(auditoria, "USUARIO_CREADO", "marina");
});

caso("CU-004-EE-2-PP-1", async (e) => {
  const lucia = await e.previo("lucia", "GET", "/api/auth/me", {});
  const antes = await e.previo("marina", "GET", "/api/usuarios/{id}", { ruta: { id: lucia.id ?? 0 } });
  const email = correo(e, "repetido.004-2-1");
  await rechazarRepetida(
    e,
    {
      username: "lcordero",
      email,
      ...PERSONA_DE_ENSAYO,
      institucionId: await institucionDe(e),
      passwordTemporal: "TemporalCp0421",
    },
    email,
    "El nombre de usuario ya está en uso.",
  );
  const despues = await e.consultar("marina", "GET", "/api/usuarios/{id}", { ruta: { id: lucia.id ?? 0 } });
  e.igual("cuenta de Lucía", despues.datos, antes);
});

caso("CU-004-EE-2-PP-2", async (e) => {
  const existente = await crearCuenta(e, "ivan", e.usuario("iarboleda.cp004-2-2"));
  const username = e.usuario("otra.004-2-2");
  await rechazarRepetida(
    e,
    {
      username,
      email: existente.email,
      ...PERSONA_DE_ENSAYO,
      institucionId: await institucionDe(e),
      passwordTemporal: "TemporalCp0422",
    },
    username,
    "El correo electrónico ya está registrado.",
  );
});

caso("CU-004-EE-2-PP-3", async (e) => {
  const email = correo(e, "mayusculas.004-2-3");
  await rechazarRepetida(
    e,
    {
      username: "LCordero",
      email,
      ...PERSONA_DE_ENSAYO,
      institucionId: await institucionDe(e),
      passwordTemporal: "TemporalCp0423",
    },
    email,
    "El nombre de usuario ya está en uso.",
  );
});

caso("CU-004-EE-3-PP-3", async (e) => {
  const cuenta = await crearCuenta(e, "diego", e.usuario("dsalvatierra.cp004-3-3"));

  const cambio = await e.paso(1, "marina", "PUT", "/api/usuarios/{id}", {
    ruta: { id: cuenta.id },
    cuerpo: { nombres: cuenta.nombres, apellidos: cuenta.apellidos, email: cuenta.email, rolCodigo: "DOCENTE" },
  });
  e.mensaje(cambio, "El rol DOCENTE requiere una institución.");

  const { datos } = await e.paso(2, "marina", "GET", "/api/usuarios/{id}", { ruta: { id: cuenta.id } });
  e.igual("rol", datos.rol, "CONSULTA");
  e.igual("institución", datos.institucionId ?? null, null);
});

caso("CU-004-EE-4-PP-1", async (e) => {
  const id = await dejarSoloAMarina(e);

  const recuento = await e.paso(1, "marina", "GET", "/api/usuarios", { consulta: { rol: "ADMIN", activo: true } });
  e.igual("administradores activos", recuento.datos.totalElementos, 1);

  const cambio = await e.paso(2, "marina", "PATCH", "/api/usuarios/{id}/estado", { ruta: { id }, cuerpo: { activo: false } });
  e.mensaje(cambio, "Debe existir al menos un administrador activo.");

  const propia = await e.paso(3, "marina", "GET", "/api/auth/me", {});
  e.igual("cuenta de la sesión", [propia.datos.id, propia.datos.rol], [id, "ADMIN"]);
  const { datos } = await e.consultar("marina", "GET", "/api/usuarios/{id}", { ruta: { id } });
  e.igual("cuenta activa", datos.activo, true);
});

caso("CU-004-EE-4-PP-2", async (e) => {
  const id = await dejarSoloAMarina(e);
  const cuenta = await e.previo("marina", "GET", "/api/usuarios/{id}", { ruta: { id } });

  const cambio = await e.paso(1, "marina", "PUT", "/api/usuarios/{id}", {
    ruta: { id },
    cuerpo: {
      nombres: cuenta.nombres ?? "",
      apellidos: cuenta.apellidos ?? "",
      email: cuenta.email ?? "",
      rolCodigo: "COORDINADOR",
    },
  });
  e.mensaje(cambio, "Debe existir al menos un administrador activo.");

  const { datos } = await e.paso(2, "marina", "GET", "/api/usuarios/{id}", { ruta: { id } });
  e.igual("rol", datos.rol, "ADMIN");
});

caso("CU-004-EE-3-PP-1", async (e) => {
  const cuenta = await crearCuenta(e, "diego", e.usuario("dsalvatierra.cp004-3-1"));
  const { nombres, apellidos, email } = cuenta;

  const cambio = await e.paso(1, "marina", "PUT", "/api/usuarios/{id}", {
    ruta: { id: cuenta.id },
    cuerpo: { nombres, apellidos, email, rolCodigo: "COORDINADOR" },
  });
  e.igual("rol de la cuenta", cambio.datos.rol, "COORDINADOR");
  e.igual("demás datos", [cambio.datos.nombres, cambio.datos.apellidos, cambio.datos.email], [nombres, apellidos, email]);
  e.igual("institución", cambio.datos.institucionId, undefined);

  await e.paso(2, cuenta, "GET", "/api/auth/me", {});

  const ingreso = await e.paso(3, cuenta, "POST", "/api/auth/login", {
    cuerpo: { identificador: cuenta.usuario, password: cuenta.clave },
  });
  e.igual("rol de la sesión", ingreso.datos.usuario?.rol, "COORDINADOR");

  const auditoria = await e.paso(4, "marina", "GET", "/api/auditoria", {
    consulta: { entidad: "USUARIO", entidadId: cuenta.id, tamano: 100 },
  });
  const deMarina = auditoria.datos.contenido?.filter(({ identificador }) => identificador === e.usuarioDe("marina")) ?? [];
  for (const accion of ["USUARIO_ACTUALIZADO", "SESIONES_CERRADAS"]) {
    const asientos = deMarina.filter((asiento) => asiento.accion === accion);
    e.igual(`registros ${accion}`, asientos.length, 1);
    e.igual("dirección IP del registro", asientos[0]?.ip, e.ip);
  }
});

caso("CU-004-EE-3-PP-2", async (e) => {
  const cuenta = await crearCuenta(e, "diego", e.usuario("dsalvatierra.cp004-3-2"));
  const ruta = { id: cuenta.id };
  const previa = await e.previo("marina", "GET", "/api/usuarios/{id}", { ruta });
  e.exigir(previa.activo === true, `la cuenta ${cuenta.usuario} está activa`);

  const cambio = await e.paso(1, "marina", "PATCH", "/api/usuarios/{id}/estado", { ruta, cuerpo: { activo: false } });
  e.igual("cuenta activa", cambio.datos.activo, false);

  const ingreso = await e.paso(2, cuenta, "POST", "/api/auth/login", {
    cuerpo: { identificador: cuenta.usuario, password: cuenta.clave },
  });
  e.igual("sesión abierta", ingreso.datos?.accessToken !== undefined, false);

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "USUARIO_DESACTIVADO", entidadId: cuenta.id },
  });
  e.auditoria(auditoria, "USUARIO_DESACTIVADO", "marina");

  const { datos } = await e.consultar("marina", "GET", "/api/usuarios/{id}", { ruta });
  e.igual(
    "datos de la cuenta",
    [datos.nombres, datos.apellidos, datos.email, datos.rol, datos.activo],
    [previa.nombres, previa.apellidos, previa.email, previa.rol, false],
  );
});

caso("CU-004-EE-5-PP-1", async (e) => {
  const passwordTemporal = "TemporalCp0451";
  reservar(passwordTemporal);
  const cuenta = await crearCuenta(e, "ivan", e.usuario("iarboleda.cp004-5-1"));

  const entrega = await e.paso(1, "marina", "POST", "/api/usuarios/{id}/restablecer-password", {
    ruta: { id: cuenta.id },
    cuerpo: { passwordTemporal },
  });
  e.igual("tamaño del contenido", entrega.bytes.length, 0);

  await e.paso(2, cuenta, "GET", "/api/auth/me", {});

  const ingreso = await e.paso(3, cuenta, "POST", "/api/auth/login", {
    cuerpo: { identificador: cuenta.usuario, password: passwordTemporal },
  });
  e.igual("debe cambiar la contraseña", ingreso.datos.usuario?.debeCambiarPassword, true);

  const auditoria = await e.paso(4, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "PASSWORD_RESTABLECIDA", entidadId: cuenta.id },
  });
  e.auditoria(auditoria, "PASSWORD_RESTABLECIDA", "marina");

  const anterior = await e.consultar(null, "POST", "/api/auth/login", {
    cuerpo: { identificador: cuenta.usuario, password: cuenta.clave },
  });
  e.igual("código al ingresar con la contraseña anterior", anterior.codigo, 401);
});
