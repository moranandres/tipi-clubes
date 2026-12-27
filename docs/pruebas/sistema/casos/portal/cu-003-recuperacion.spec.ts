import { ASUNTO_DE_RECUPERACION, enlaceDe } from "../../apoyo/buzon.ts";
import { caso } from "../../apoyo/caso.ts";
import { crearCuenta } from "../../apoyo/datos.ts";
import { reservar } from "../../apoyo/reserva.ts";

caso("CU-003-EE-1-PP-1", async (e) => {
  const cuenta = await crearCuenta(e, "elena", e.usuario("ecardenas.cp003-1-1"));
  const [primera, segunda] = ["Recuperada311", "Recuperada312"] as const;
  reservar(primera, segunda);
  const cuerpo = { identificador: cuenta.usuario };

  const solicitud = await e.paso(1, cuenta, "POST", "/api/auth/recuperar", { cuerpo });
  e.igual("tamaño del contenido", solicitud.bytes.length, 0);

  let enlace = "";
  await e.pasoManual(2, async () => {
    const correos = await e.buzon.esperar(cuenta.email, ASUNTO_DE_RECUPERACION, e.inicio);
    e.igual("correos de la cuenta", correos.length, 1);
    const [correo] = correos;
    e.igual("destinatario del correo", correo?.destinatarios, [cuenta.email]);
    e.contiene("saludo del correo", correo?.texto, cuenta.nombres);
    if (correo) {
      enlace = enlaceDe(correo).enlace;
    }
    const direccion = new URL(enlace);
    e.igual("página del enlace", `${direccion.origin}${direccion.pathname}`, `${e.ensayo.portal}/restablecer`);
  });

  await e.enPantalla(
    3,
    cuenta,
    async (v) => {
      await v.ir(enlace);
      await v.escribir("Contraseña nueva", primera);
      await v.escribir("Repite la contraseña nueva", primera);
      await v.pulsar(v.boton("Guardar contraseña nueva"));
      await v.aviso("Tu contraseña quedó restablecida. Ya puedes entrar al portal con ella.");
    },
    { sesionNueva: true },
  );

  const ingreso = await e.paso(4, cuenta, "POST", "/api/auth/login", { cuerpo: { identificador: cuenta.usuario, password: primera } });
  e.igual("usuario de la sesión", ingreso.datos.usuario?.username, cuenta.usuario);

  await e.paso(5, cuenta, "POST", "/api/auth/recuperar", { cuerpo });
  const correos = await e.buzon.esperar(cuenta.email, ASUNTO_DE_RECUPERACION, e.inicio, 2);
  e.exigir(correos.length === 2, "el segundo enlace llegó al buzón de pruebas");
  const { token } = enlaceDe(correos[1]!);

  const cambio = await e.paso(6, cuenta, "POST", "/api/auth/restablecer", { cuerpo: { token, passwordNueva: segunda } });
  e.igual("tamaño del contenido", cambio.bytes.length, 0);

  const auditoria = await e.paso(7, "marina", "GET", "/api/auditoria", { consulta: { usuario: cuenta.usuario, tamano: 100 } });
  for (const accion of ["RECUPERACION_SOLICITADA", "PASSWORD_RECUPERADA"]) {
    e.igual(`registros ${accion}`, auditoria.datos.contenido?.filter((asiento) => asiento.accion === accion).length, 2);
  }

  const ultima = await e.consultar(null, "POST", "/api/auth/login", { cuerpo: { identificador: cuenta.usuario, password: segunda } });
  e.igual("código al ingresar con la segunda contraseña", ultima.codigo, 200);
});
