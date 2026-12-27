import { caso } from "../../apoyo/caso.ts";
import { esperarHasta } from "../../apoyo/contenedores.ts";
import { abrirSesion, crearCuenta } from "../../apoyo/datos.ts";
import { enGuayaquil } from "../../apoyo/fechas.ts";
import { entrar } from "../../apoyo/portal/portal.ts";

const MINUTO = 60_000;

caso("CU-002-EE-4-PP-1", async (e) => {
  const cuenta = await crearCuenta(e, "lucia", e.usuario("lcordero.cp002-4-1"));
  const sesionB = await abrirSesion(e, cuenta);
  const sesionA = await abrirSesion(e, cuenta);

  await e.enPantalla(1, cuenta, async (v) => {
    await v.pulsar(v.boton("Salir"));
    await v.pagina.waitForURL((direccion) => direccion.pathname === "/login");
    await v.muestra("página de ingreso", v.pagina.getByRole("form", { name: "Acceso al portal" }));
    await v.ir("/portal");
    e.igual("página al volver a /portal", new URL(v.pagina.url()).pathname, "/login");
  });

  e.recordarSesion(cuenta.usuario, sesionA);
  const cierre = await e.paso(2, cuenta, "POST", "/api/auth/logout", {});
  e.igual("tamaño del contenido", cierre.bytes.length, 0);
  await e.paso(3, cuenta, "GET", "/api/auth/me", {});

  e.recordarSesion(cuenta.usuario, sesionB);
  const propia = await e.paso(4, cuenta, "GET", "/api/auth/me", {});
  e.igual("usuario de la sesión", propia.datos.username, cuenta.usuario);

  const cierres = await e.consultar("marina", "GET", "/api/auditoria", {
    consulta: { accion: "LOGOUT", usuario: cuenta.usuario },
  });
  e.igual("registros LOGOUT", cierres.datos.totalElementos, 2);
});

caso("CU-002-EE-4-PP-2", async (e) => {
  const inicio = Date.now();
  await abrirSesion(e, "lucia");
  const v = await e.ventana("lucia", { sesionNueva: true });
  await entrar(v, e.usuarioDe("lucia"), e.claveDe("lucia"));
  await v.pagina.waitForURL((direccion) => direccion.pathname === "/portal");
  const ingreso = Date.now();
  e.exigir(ingreso - inicio < MINUTO, "los dos ingresos se hicieron en el mismo minuto");
  e.anotarHecho(`Lucía ingresó en la API y en el portal entre las ${enGuayaquil(new Date(inicio))} y las ${enGuayaquil(new Date(ingreso))}.`);

  await esperarHasta(inicio + 29 * MINUTO);
  const antes = await e.paso(1, "lucia", "GET", "/api/auth/me", {});
  e.igual("usuario de la sesión", antes.datos.username, e.usuarioDe("lucia"));

  await e.pasoManual(2, () => esperarHasta(ingreso + 31 * MINUTO));
  const despues = await e.paso(3, "lucia", "GET", "/api/auth/me", {});
  e.igual("tamaño del contenido", despues.bytes.length, 0);

  await e.enPantalla(4, "lucia", async (ventana) => {
    await ventana.pulsar(ventana.enlace("Mis clubes", ventana.menu));
    await ventana.pagina.waitForURL((direccion) => direccion.pathname === "/login");
    await ventana.aviso("Tu sesión terminó. Entra de nuevo para continuar.");
  });
});
