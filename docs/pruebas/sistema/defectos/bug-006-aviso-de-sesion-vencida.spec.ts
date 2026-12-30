import { ASUNTO_DE_RECUPERACION, enlaceDe } from "../apoyo/buzon.ts";
import type { Caso } from "../apoyo/caso.ts";
import { crearCuenta } from "../apoyo/datos.ts";
import type { Ventana } from "../apoyo/portal/ventana.ts";
import { reservar } from "../apoyo/reserva.ts";
import { defecto } from "./defecto.ts";

const AVISO = "Tu sesión terminó. Entra de nuevo para continuar.";
const SESION = "tipi_sesion";
const SENAL = "tipi_aviso_sesion";
const DOCE_HORAS = 12 * 60 * 60;

async function cookiesDe(v: Ventana) {
  return (await v.pagina.context().cookies()).filter(({ name }) => name === SESION || name === SENAL);
}

async function vencerSesion(v: Ventana): Promise<void> {
  await v.pagina.context().clearCookies({ name: SESION });
}

async function enElIngreso(e: Caso, v: Ventana, destino: string | null): Promise<void> {
  await v.pagina.waitForURL((direccion) => direccion.pathname === "/login");
  await v.muestra("página de ingreso", v.pagina.getByRole("form", { name: "Acceso al portal" }));
  e.igual("destino que conserva el ingreso", new URL(v.pagina.url()).searchParams.get("destino"), destino);
}

async function sinAviso(v: Ventana): Promise<void> {
  await v.noMuestra("aviso de sesión terminada", v.pagina.getByText(AVISO, { exact: true }));
}

async function ingresar(v: Ventana, usuario: string, clave: string): Promise<void> {
  await v.escribir("Usuario o correo", usuario);
  await v.escribir("Contraseña", clave);
  await v.pulsar(v.boton("Entrar al portal"));
  await v.pagina.waitForURL((direccion) => direccion.pathname !== "/login");
}

defecto(
  "BUG-006-A",
  "Al vencer la sesión, el ingreso explica por qué se pide entrar de nuevo y conserva el destino",
  [
    { cuenta: "lucia", texto: "Con la sesión vencida, abre «Estudiantes» desde el menú" },
    { cuenta: "lucia", texto: "Entra de nuevo" },
    { cuenta: "lucia", texto: "Con la sesión vencida, abre la dirección de una lista con filtro" },
    { cuenta: "lucia", texto: "Con la sesión vencida, abre la descarga de un reporte" },
  ],
  async (e) => {
    await e.enPantalla(1, "lucia", async (v) => {
      await v.ir("/portal");
      await vencerSesion(v);
      await v.pulsar(v.enlace("Estudiantes", v.menu));
      await enElIngreso(e, v, "/portal/estudiantes");
      await v.aviso(AVISO);
    });
    await e.enPantalla(2, "lucia", async (v) => {
      await ingresar(v, e.usuarioDe("lucia"), e.claveDe("lucia"));
      e.igual("página después de entrar", new URL(v.pagina.url()).pathname, "/portal/estudiantes");
    });
    await e.enPantalla(3, "lucia", async (v) => {
      await vencerSesion(v);
      await v.ir("/portal/estudiantes?q=Mora");
      await enElIngreso(e, v, "/portal/estudiantes?q=Mora");
      await v.aviso(AVISO);
    });
    await e.enPantalla(4, "lucia", async (v) => {
      await v.ir("/portal/reportes/matricula/descarga?formato=pdf");
      await enElIngreso(e, v, "/portal/reportes");
      await v.aviso(AVISO);
    });
  },
);

defecto(
  "BUG-006-B",
  "Al salir o sin haber entrado, el ingreso no avisa de una sesión terminada",
  [
    { cuenta: "nadia", texto: "Sin haber entrado nunca, abre el portal y la descarga de un reporte" },
    { cuenta: "propia", texto: "Pulsa «Salir» y vuelve a abrir el portal" },
    { cuenta: "propia", texto: "Entra, deja vencer la sesión, pulsa «Salir» y vuelve a abrir el portal" },
  ],
  async (e) => {
    const cuenta = await crearCuenta(e, "lucia", e.usuario("lcordero.bug006b"));
    const salir = async (v: Ventana) => {
      await v.pulsar(v.boton("Salir"));
      await enElIngreso(e, v, null);
      await sinAviso(v);
      e.igual("cookies de la sesión después de salir", await cookiesDe(v), []);
      await v.ir("/portal/clubes");
      await enElIngreso(e, v, "/portal/clubes");
      await sinAviso(v);
    };

    await e.enPantalla(1, "nadia", async (v) => {
      await v.ir("/portal/clubes");
      await enElIngreso(e, v, "/portal/clubes");
      await sinAviso(v);
      await v.ir("/portal/reportes/matricula/descarga?formato=pdf");
      await enElIngreso(e, v, "/portal/reportes");
      await sinAviso(v);
    });
    await e.enPantalla(2, cuenta, async (v) => {
      await v.ir("/portal");
      await salir(v);
    });
    await e.enPantalla(3, cuenta, async (v) => {
      await ingresar(v, cuenta.usuario, cuenta.clave);
      await v.boton("Salir").waitFor();
      await vencerSesion(v);
      await salir(v);
    });
  },
);

defecto(
  "BUG-006-C",
  "La cookie de aviso no lleva datos, dura 12 horas y se borra al restablecer la contraseña",
  [
    { cuenta: "propia", texto: "Entra al portal" },
    { cuenta: "propia", texto: "Cambia la contraseña" },
    { cuenta: "propia", texto: "Restablece la contraseña con el enlace del correo y vuelve al portal" },
  ],
  async (e) => {
    const cuenta = await crearCuenta(e, "lucia", e.usuario("lcordero.bug006c"));
    const [segunda, tercera] = ["Renovada0061", "Renovada0062"] as const;
    reservar(segunda, tercera);
    const revisar = async (v: Ventana) => {
      const vigentes = await cookiesDe(v);
      const sesion = vigentes.find(({ name }) => name === SESION);
      const senal = vigentes.find(({ name }) => name === SENAL);
      e.igual("valor de la cookie de aviso", senal?.value, "1");
      e.igual(
        "atributos de la cookie de aviso",
        [senal?.httpOnly, senal?.sameSite, senal?.path, senal?.secure],
        [true, "Lax", "/", sesion?.secure],
      );
      const vigencia = (senal?.expires ?? 0) - Date.now() / 1000;
      e.igual("la cookie de aviso dura 12 horas desde ahora", Math.abs(vigencia - DOCE_HORAS) < 60, true);
      return senal?.expires ?? 0;
    };
    let anterior = 0;

    await e.enPantalla(
      1,
      cuenta,
      async (v) => {
        await v.ir("/login");
        await ingresar(v, cuenta.usuario, cuenta.clave);
        anterior = await revisar(v);
      },
      { sesionNueva: true },
    );
    await e.enPantalla(2, cuenta, async (v) => {
      await v.ir("/cambiar-clave");
      await v.escribir("Contraseña actual", cuenta.clave);
      await v.escribir("Contraseña nueva", segunda);
      await v.escribir("Repite la contraseña nueva", segunda);
      await v.pulsar(v.boton("Guardar contraseña nueva"));
      await v.pagina.waitForURL((direccion) => direccion.pathname === "/portal");
      e.igual("la cookie de aviso se renovó", (await revisar(v)) > anterior, true);
    });

    await e.previo(null, "POST", "/api/auth/recuperar", { cuerpo: { identificador: cuenta.usuario } });
    const [correo] = await e.buzon.esperar(cuenta.email, ASUNTO_DE_RECUPERACION, e.inicio);
    e.exigir(correo !== undefined, "el enlace llegó al buzón de pruebas");
    const { enlace } = enlaceDe(correo!);

    await e.enPantalla(3, cuenta, async (v) => {
      await v.ir(enlace);
      await v.escribir("Contraseña nueva", tercera);
      await v.escribir("Repite la contraseña nueva", tercera);
      await v.pulsar(v.boton("Guardar contraseña nueva"));
      await v.aviso("Tu contraseña quedó restablecida. Ya puedes entrar al portal con ella.");
      e.igual("cookies de la sesión después de restablecer", await cookiesDe(v), []);
      await v.ir("/portal/clubes");
      await enElIngreso(e, v, "/portal/clubes");
      await sinAviso(v);
    });
  },
);
