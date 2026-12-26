import { caso } from "../../apoyo/caso.ts";
import { crearCuenta } from "../../apoyo/datos.ts";

caso("CU-002-EE-3-PP-1", async (e) => {
  const cuenta = await crearCuenta(e, "lucia", e.usuario("lcordero.cp002-3-1"));

  const cambio = await e.paso(1, cuenta, "POST", "/api/auth/cambiar-password", {
    cuerpo: { passwordActual: cuenta.clave, passwordNueva: cuenta.clave },
  });
  e.mensaje(cambio, "La contraseña nueva debe ser distinta de la actual.");

  const propia = await e.paso(2, cuenta, "GET", "/api/auth/me", {});
  e.igual("usuario de la sesión", propia.datos.username, cuenta.usuario);

  const ingreso = await e.consultar(null, "POST", "/api/auth/login", {
    cuerpo: { identificador: cuenta.usuario, password: cuenta.clave },
  });
  e.igual("código al ingresar con la misma contraseña", ingreso.codigo, 200);
});
