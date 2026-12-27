import { caso } from "../../apoyo/caso.ts";
import { abrirSesion, crearCuenta } from "../../apoyo/datos.ts";
import { hoy } from "../../apoyo/fechas.ts";
import { entrar } from "../../apoyo/portal/portal.ts";
import { unaLinea } from "../../apoyo/portal/ventana.ts";
import { reservar } from "../../apoyo/reserva.ts";

const MEDIA_HORA_EN_SEGUNDOS = 1800;
const PLAZO_DE_LA_BASE = 90_000;
const DETALLES_TECNICOS = [/\d+\.\d+\.\d+\.\d+/, /localhost|jdbc|postgres|sql|hikari/i, /exception|connection|timeout/i, /\busuarios\b/];

caso("CU-001-EE-1-PP-1", async (e) => {
  const usuario = e.usuarioDe("lucia");
  const { nombres = "" } = await e.previo("lucia", "GET", "/api/auth/me", {});
  const inicio = new Date();
  const sesionNueva = { sesionNueva: true };

  await e.enPantalla(
    1,
    "lucia",
    async (v) => {
      await v.ir("/login");
      await v.muestra("página de ingreso", v.pagina.getByRole("heading", { level: 1, name: "Acceso al portal", exact: true }));
    },
    sesionNueva,
  );

  await e.enPantalla(2, "lucia", async (v) => {
    await v.escribir("Usuario o correo", usuario);
    await v.escribir("Contraseña", e.claveDe("lucia"));
    await v.capturar("Datos escritos");
    await v.pulsar(v.boton("Entrar al portal"));
    await v.pagina.waitForURL((direccion) => direccion.pathname === "/portal");
    await v.muestra("saludo con el nombre", v.contenido.getByRole("heading", { level: 1, name: new RegExp(`, ${nombres}$`) }));
    await v.muestra("opción «Mis clubes»", v.enlace("Mis clubes", v.menu));
    await v.noMuestra("opción «Usuarios»", v.enlace("Usuarios", v.menu));
  });

  const ingreso = await e.paso(3, "lucia", "POST", "/api/auth/login", {
    cuerpo: { identificador: usuario, password: e.claveDe("lucia") },
  });
  e.igual("vigencia de la sesión", ingreso.datos.expiresInSeconds, MEDIA_HORA_EN_SEGUNDOS);
  e.igual("rol", ingreso.datos.usuario?.rol, "DOCENTE");
  e.igual("debe cambiar la contraseña", ingreso.datos.usuario?.debeCambiarPassword, false);

  const auditoria = await e.paso(4, "marina", "GET", "/api/auditoria", {
    consulta: { usuario, accion: "LOGIN_EXITOSO", desde: hoy(), hasta: hoy(), tamano: 100 },
  });
  e.igual("registros nuevos LOGIN_EXITOSO", e.deEsteCaso(auditoria, inicio).datos.totalElementos, 2);

  const v = await e.ventana("lucia");
  await v.pulsar(v.boton("Salir"));
  await v.pagina.waitForURL((direccion) => direccion.pathname === "/login");
});

caso("CU-001-EE-4-PP-1", async (e) => {
  const temporal = "TemporalCp0014";
  const definitiva = "DefinitivaCp0014";
  reservar(definitiva);
  const cuenta = await crearCuenta(e, "ivan", e.usuario("iarboleda.cp001-4-1"), { temporal });

  const ingreso = await e.paso(1, cuenta, "POST", "/api/auth/login", { cuerpo: { identificador: cuenta.usuario, password: temporal } });
  e.igual("debe cambiar la contraseña", ingreso.datos.usuario?.debeCambiarPassword, true);
  e.recordarSesion(cuenta.usuario, ingreso.datos.accessToken);

  const clubes = await e.paso(2, cuenta, "GET", "/api/clubes", {});
  e.mensaje(clubes, "Debe cambiar su contraseña temporal antes de continuar.");

  await e.enPantalla(
    3,
    cuenta,
    async (v) => {
      await entrar(v, cuenta.usuario, temporal);
      await v.pagina.waitForURL((direccion) => direccion.pathname !== "/login");
      e.igual("página que se abre", new URL(v.pagina.url()).pathname, "/cambiar-clave");
      await v.muestra("título de la página", v.pagina.getByRole("heading", { level: 1, name: /contraseña/i }));
    },
    { sesionNueva: true },
  );

  await e.enPantalla(4, cuenta, async (v) => {
    await v.escribir("Contraseña actual", temporal);
    await v.escribir("Contraseña nueva", definitiva);
    await v.escribir("Repite la contraseña nueva", definitiva);
    await v.avisoAlPasar("Tu contraseña quedó actualizada. Entrando al portal…", () => v.pulsar(v.boton("Guardar contraseña nueva")));
    await v.pagina.waitForURL((direccion) => direccion.pathname === "/portal");
    await v.muestra("opción «Mis clubes»", v.enlace("Mis clubes", v.menu));
    await v.noMuestra("opción «Usuarios»", v.enlace("Usuarios", v.menu));
  });

  const nueva = await e.consultar(null, "POST", "/api/auth/login", {
    cuerpo: { identificador: cuenta.usuario, password: definitiva },
  });
  e.recordarSesion(cuenta.usuario, nueva.datos.accessToken);
  const propia = await e.paso(5, cuenta, "GET", "/api/auth/me", {});
  e.igual("debe cambiar la contraseña", propia.datos.debeCambiarPassword, false);

  const anterior = await e.consultar(null, "POST", "/api/auth/login", {
    cuerpo: { identificador: cuenta.usuario, password: temporal },
  });
  e.igual("código al ingresar con la contraseña temporal", anterior.codigo, 401);
});

caso(
  "CU-001-EE-1-PP-2",
  async (e) => {
    const usuario = e.usuarioDe("lucia");
    await abrirSesion(e, "lucia");
    e.alTerminar("Iniciar otra vez la base de datos", () => e.contenedores.restablecer());

    await e.pasoManual(1, () => e.contenedores.detener("db"));

    await e.enPantalla(
      2,
      "lucia",
      async (v) => {
        await entrar(v, usuario, e.claveDe("lucia"));
        await v.muestra("fin del intento", v.contenido.getByRole("alert").filter({ hasText: /\S/ }));
        await v.aviso("El servidor de TIPI 3.0 no responde. Vuelve a intentarlo en unos minutos.");
        const pagina = unaLinea(await v.pagina.locator("body").innerText());
        e.igual("detalles técnicos en la página", DETALLES_TECNICOS.filter((detalle) => detalle.test(pagina)).map(String), []);
      },
      { sesionNueva: true },
    );

    await e.pasoManual(3, async () => {
      await e.contenedores.compose(["start", "db"]);
      await e.contenedores.hasta("la base de datos en estado healthy", PLAZO_DE_LA_BASE, async () =>
        (await e.contenedores.compose(["ps", "db", "--format", "{{.Health}}"])).trim() === "healthy",
      );
    });

    const ingreso = await e.paso(4, "lucia", "POST", "/api/auth/login", { cuerpo: { identificador: usuario, password: e.claveDe("lucia") } });
    e.igual("usuario de la sesión", ingreso.datos.usuario?.username, usuario);
    e.recordarSesion(usuario, ingreso.datos.accessToken);
  },
  6,
);
