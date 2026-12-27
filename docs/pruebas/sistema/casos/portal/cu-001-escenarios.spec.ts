import { caso, type Caso } from "../../apoyo/caso.ts";
import {
  contrasteInsuficiente,
  contrasteMasBajo,
  infraccionesGraves,
  nombresAccesibles,
  revisarEnLosDosTemas,
  SinDecidir,
  type PantallaRevisada,
} from "../../apoyo/portal/accesibilidad.ts";
import type { AjustesDeVentana } from "../../apoyo/portal/portal.ts";
import { prepararRecorrido, Recorrido, type DatosDelRecorrido, type Persona } from "../../apoyo/portal/recorrido.ts";
import { Teclado } from "../../apoyo/portal/teclado.ts";
import type { Ventana } from "../../apoyo/portal/ventana.ts";

const MINUTOS = 6;
const MINUTOS_CON_AXE = 12;
const ANCHO_DE_PORTATIL = 1280;

async function recorrerEnNavegador(e: Caso, recorrido: Recorrido, ajustes: AjustesDeVentana): Promise<void> {
  const nueva = { ...ajustes, sesionNueva: true };
  await e.pasoManual(1, async () => {
    await e.ventana("nadia", nueva);
  });
  await e.enPantalla(2, "lucia", (v) => recorrido.deLucia(v), nueva);
  await e.enPantalla(3, "marina", (v) => recorrido.deMarina(v), nueva);
  await recorrido.verificarCertificado(await e.ventana("nadia", nueva));
  await e.enPantalla(4, "elena", (v) => recorrido.deElena(v), nueva);
  await e.enPantalla(2, "lucia", (v) => recorrido.repetirSolicitud(v), nueva);
  await recorrido.comprobarLoGuardado();
}

async function sobranteDe(v: Ventana): Promise<number> {
  return v.pagina.evaluate(() => {
    const { scrollWidth, clientWidth } = document.scrollingElement ?? document.documentElement;
    return Math.max(scrollWidth, document.body.scrollWidth) - clientWidth;
  });
}

async function recorrerConAncho(e: Caso, datos: DatosDelRecorrido, ancho: number): Promise<void> {
  const ajustes = { ancho, sesionNueva: true };
  const sobrantes = new Map<string, number>();
  const recorrido = new Recorrido(e, datos, async (pantalla, v) => {
    sobrantes.set(pantalla, await sobranteDe(v));
    if (v.cuenta !== "sin sesión" && (await v.desplegarMenu())) {
      await v.quieta();
      sobrantes.set(`${pantalla}, con el menú abierto`, await sobranteDe(v));
      await v.pagina.keyboard.press("Escape");
    }
  });

  await e.pasoManual(1, async () => {
    const v = await e.ventana("nadia", ajustes);
    e.igual("ancho de la ventana", await v.pagina.evaluate(() => innerWidth), ancho);
  });
  await e.enPantalla(2, "nadia", (v) => recorrido.publicas(v), ajustes);
  await e.enPantalla(3, "lucia", (v) => recorrido.deLucia(v), ajustes);
  await e.enPantalla(4, "marina", async (v) => {
    await recorrido.deMarina(v);
    if (ancho === ANCHO_DE_PORTATIL) {
      await recorrido.abrirCertificados(v);
    }
  }, ajustes);
  await recorrido.verificarCertificado(await e.ventana("nadia", ajustes));
  await e.enPantalla(5, "elena", (v) => recorrido.deElena(v), ajustes);
  await e.enPantalla(3, "lucia", (v) => recorrido.repetirSolicitud(v), ajustes);
  await recorrido.comprobarLoGuardado();

  await e.pasoManual(6, async () => {
    for (const [pantalla, sobrante] of sobrantes) {
      e.igual(`píxeles que sobran en ${pantalla}`, sobrante, 0);
    }
  });
}

async function recorrerRevisando(
  e: Caso,
  datos: DatosDelRecorrido,
  alRevisar: (v: Ventana, pantalla: string, persona: Persona) => Promise<void>,
): Promise<void> {
  const personas = new Map<string, Persona>((["lucia", "marina", "elena"] as const).map((persona) => [e.usuarioDe(persona), persona]));
  const recorrido = new Recorrido(e, datos, (pantalla, v) => alRevisar(v, pantalla, personas.get(v.cuenta) ?? "nadia"));
  const ventana = (persona: Persona) => e.ventana(persona, { sesionNueva: true });
  await recorrido.publicas(await ventana("nadia"));
  await recorrido.deLucia(await ventana("lucia"));
  await recorrido.deMarina(await ventana("marina"));
  await recorrido.verificarCertificado(await ventana("nadia"));
  await recorrido.deElena(await ventana("elena"));
  await recorrido.repetirSolicitud(await ventana("lucia"));
  await recorrido.comprobarLoGuardado();
}

caso(
  "CU-001-EE-1-PP-20",
  async (e) => {
    const datos = await prepararRecorrido(e, ["Eliana", "Wong Ordóñez"], ["Fausto", "Carpio Robalino"], "09H99817");
    await recorrerEnNavegador(e, new Recorrido(e, datos), { canal: "chrome" });
  },
  MINUTOS,
);

caso(
  "CU-001-EE-1-PP-21",
  async (e) => {
    const datos = await prepararRecorrido(e, ["Bruno", "Balseca Bermeo"], ["Carlota", "Guaranda Echeverría"], "09H99818");
    await recorrerEnNavegador(e, new Recorrido(e, datos), { canal: "msedge" });
  },
  MINUTOS,
);

caso(
  "CU-001-EE-1-PP-5",
  async (e) => {
    const datos = await prepararRecorrido(e, ["Alondra", "Andrade Oleas"], ["Bastián", "Figueroa Santana"], "09H99811");
    await recorrerConAncho(e, datos, 360);
  },
  MINUTOS,
);

caso(
  "CU-001-EE-1-PP-6",
  async (e) => {
    const datos = await prepararRecorrido(e, ["Ximena", "Erazo Burneo"], ["Yadira", "Jurado Estrella"], "09H99812");
    await recorrerConAncho(e, datos, 768);
  },
  MINUTOS,
);

caso(
  "CU-001-EE-1-PP-7",
  async (e) => {
    const datos = await prepararRecorrido(e, ["Patricio", "Jurado Lozano"], ["Quetzal", "Barzola Ordóñez"], "09H99813");
    await recorrerConAncho(e, datos, ANCHO_DE_PORTATIL);
  },
  MINUTOS,
);

caso(
  "CU-001-EE-1-PP-10",
  async (e) => {
    const datos = await prepararRecorrido(e, ["Wilmer", "Loor Pazmiño"], ["Ximena", "Quimí Segarra"], "09H99814");
    const revisadas: (PantallaRevisada & { persona: Persona })[] = [];

    const revisar = (persona: Persona | null) => {
      const delPaso = revisadas.filter((revisada) => (persona === null ? revisada.tema === "light" : revisada.tema === "dark" && revisada.persona === persona));
      e.comprobar("pantallas revisadas", delPaso.length > 0, "al menos una", delPaso.length);
      e.igual("infracciones de impacto crítico o grave", delPaso.flatMap(infraccionesGraves), []);
    };

    await e.pasoManual(1, async () => {
      await recorrerRevisando(e, datos, (v, pantalla, persona) =>
        revisarEnLosDosTemas(v, pantalla, false, async (revisada) => {
          revisadas.push({ ...revisada, persona });
          e.guardarArchivo(`axe-${String(revisadas.length).padStart(3, "0")}.json`, JSON.stringify({ pantalla, tema: revisada.tema, ...revisada.informe }));
        }),
      );
      revisar(null);
    });
    for (const [paso, persona] of [
      [2, "lucia"],
      [3, "marina"],
      [4, "elena"],
    ] as const) {
      await e.enPantalla(paso, persona, async () => revisar(persona));
    }

    await e.pasoManual(5, async () => {
      const nombres = revisadas.map(nombresAccesibles);
      const revisados = nombres.reduce((suma, nombre) => suma + nombre.revisados, 0);
      e.comprobar("campos, botones e imágenes revisados", revisados > 0, "al menos uno", revisados);
      e.igual("campos, botones e imágenes sin nombre accesible", nombres.flatMap(({ sinNombre }) => sinNombre), []);
      e.igual("infracciones de impacto crítico o grave en los dos temas", revisadas.flatMap(infraccionesGraves), []);
    });
  },
  MINUTOS_CON_AXE,
);

caso(
  "CU-001-EE-1-PP-11",
  async (e) => {
    const datos = await prepararRecorrido(e, ["Odalys", "Quimí Cañarte"], ["Patricio", "Valarezo Falcones"], "09H99815");
    const revisadas: PantallaRevisada[] = [];
    const sinDecidir = new SinDecidir(e);

    await e.pasoManual(1, async () => {
      await recorrerRevisando(e, datos, (v, pantalla) =>
        revisarEnLosDosTemas(v, pantalla, true, async (revisada) => {
          revisadas.push(revisada);
          await sinDecidir.anotar(v, revisada);
        }),
      );
      e.guardarArchivo("contraste-mas-bajo.json", JSON.stringify(revisadas.map(contrasteMasBajo), null, 2));
      e.igual("textos con poco contraste en el tema claro", revisadas.filter(({ tema }) => tema === "light").flatMap(contrasteInsuficiente), []);
    });
    await e.pasoManual(2, async () => {
      e.igual("textos con poco contraste en el tema oscuro", revisadas.filter(({ tema }) => tema === "dark").flatMap(contrasteInsuficiente), []);
    });
    await e.pasoManual(3, async () => {
      const textos = [...sinDecidir.textos.values()];
      e.anotarHecho(`axe-core dejó ${textos.length} textos sin decidir.`);
      if (textos.length > 0) {
        e.guardarArchivo("contraste-sin-decidir.json", JSON.stringify(textos, null, 2));
        e.dejarPendiente(
          `Falta medir a mano ${textos.length} textos que axe-core dejó sin decidir. La lista, con la pantalla, el texto y la captura de cada uno, está en contraste-sin-decidir.json.`,
        );
      }
    });
  },
  MINUTOS_CON_AXE,
);

caso(
  "CU-001-EE-1-PP-12",
  async (e) => {
    const datos = await prepararRecorrido(e, ["Greta", "Valarezo Iturralde"], ["Horacio", "Balseca Montalvo"], "09H99816");
    const teclado = new Teclado();
    const ajustes = { mano: teclado, sesionNueva: true };
    const ventanasAbiertas: string[] = [];
    const recorrido = new Recorrido(e, datos, async (pantalla, v) => {
      if ((await v.pagina.locator("dialog[open]").count()) > 0) {
        ventanasAbiertas.push(pantalla);
      }
    });

    e.alTerminar("Anotar las paradas del teclado", async () => {
      e.guardarArchivo("paradas-del-teclado.json", JSON.stringify({ paradas: teclado.paradas, problemas: teclado.problemas }, null, 2));
    });

    await e.pasoManual(1, async () => {
      e.anotarHecho("El guion solo usa Tab, Mayús + Tab, Intro, Espacio, Escape, las flechas y la escritura.");
    });
    await e.enPantalla(2, "lucia", (v) => recorrido.deLucia(v), ajustes);
    await e.enPantalla(3, "marina", (v) => recorrido.deMarina(v), ajustes);
    await recorrido.verificarCertificado(await e.ventana("nadia", ajustes));
    await e.enPantalla(4, "elena", (v) => recorrido.deElena(v), ajustes);
    await e.enPantalla(2, "lucia", (v) => recorrido.repetirSolicitud(v), ajustes);
    await recorrido.comprobarLoGuardado();

    await e.pasoManual(5, async () => {
      e.anotarHecho(`El teclado hizo ${teclado.paradas} paradas.`);
      e.igual("paradas en las que no se ve el elemento activo", teclado.problemas, []);
      e.igual("ventanas que no se cerraron", ventanasAbiertas, []);
    });
  },
  MINUTOS_CON_AXE,
);
