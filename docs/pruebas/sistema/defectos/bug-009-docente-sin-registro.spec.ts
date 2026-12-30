import { crearCuenta } from "../apoyo/datos.ts";
import { defecto } from "./defecto.ts";

const SIN_REGISTRO = "Su usuario no está vinculado a un registro de docente.";
const SIN_SERVIDOR = /El servidor de TIPI 3\.0 no responde/;

defecto(
  "BUG-009-A",
  "El panel explica que el docente no tiene registro",
  [{ cuenta: "propia", texto: "Entra con una cuenta de docente sin registro y lee el panel" }],
  async (e) => {
    const cuenta = await crearCuenta(e, "ivan", e.usuario("iarboleda.bug009"));

    await e.enPantalla(1, cuenta, async (v) => {
      await v.ir("/portal");
      const mensaje = v.contenido.getByText(SIN_REGISTRO, { exact: true }).filter({ visible: true });
      await v.muestra("mensaje de la API", mensaje);
      e.igual("veces que aparece el mensaje", await mensaje.count(), 1);
      await v.noMuestra("aviso de caída", v.contenido.getByText(SIN_SERVIDOR));
      e.igual("secciones del panel", (await v.contenido.getByRole("heading", { level: 2 }).allInnerTexts()).filter((titulo) => /^(Pendientes|Actividad|Indicadores|Seguimiento)/.test(titulo)), []);
    });
  },
);

defecto(
  "BUG-009-B",
  "El panel sigue avisando cuando el servidor no responde",
  [{ cuenta: "lucia", texto: "Abre el panel con el servidor detenido" }],
  async (e) => {
    e.alTerminar("Iniciar otra vez el servidor", () => e.contenedores.restablecer());
    await e.enPantalla(1, "lucia", async (v) => {
      await v.ir("/portal/clubes");
      await e.contenedores.detener("backend");
      await v.abrirDelMenu("Panel principal");
      await v.muestra("aviso de caída", v.contenido.getByRole("alert").filter({ hasText: SIN_SERVIDOR }));
      await v.noMuestra("mensaje de cuenta sin registro", v.contenido.getByText(SIN_REGISTRO, { exact: true }));
    });
  },
  6,
);
