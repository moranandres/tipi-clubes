import type { Locator, Route } from "@playwright/test";
import type { Caso } from "../apoyo/caso.ts";
import { esperarUnMomento } from "../apoyo/contenedores.ts";
import { crearClub, crearCurso, crearEjecutada, crearEstudiante, crearIntegrante, type Estudiante } from "../apoyo/datos.ts";
import { Teclado } from "../apoyo/portal/teclado.ts";
import type { Ventana } from "../apoyo/portal/ventana.ts";
import { defecto } from "./defecto.ts";

const REPOSO = 1_000;
const DEMORA = 2_500;
const PARADAS_MAXIMAS = 250;
const PULSACIONES = 40;
const RED_LENTA = { offline: false, latency: 300, downloadThroughput: 8_000, uploadThroughput: 50_000 };
const RED_NORMAL = { offline: false, latency: 0, downloadThroughput: -1, uploadThroughput: -1 };
const FALTAN = "Presentes los que faltan";
const ESTADO_DEL_CURSO = "El estado del curso se actualizó.";
const ESTUDIANTE_GUARDADO = "Los datos del estudiante se guardaron.";

type Contador = typeof globalThis & { anuncios?: number };

async function comprobarFoco(e: Caso, v: Ventana, momento: string, objetivo: Locator, esperado: string): Promise<void> {
  await esperarUnMomento(REPOSO);
  const visible = objetivo.filter({ visible: true });
  const enfocado = (await visible.count()) === 1 && (await visible.evaluate((nodo) => nodo === document.activeElement));
  const obtenido = await v.pagina.evaluate(() => {
    const activo = document.activeElement;
    if (!activo || activo === document.body) {
      return "en el cuerpo de la página";
    }
    const copia = activo.cloneNode(true) as Element;
    copia.querySelectorAll('[aria-hidden="true"]').forEach((oculto) => oculto.remove());
    return `en ${activo.tagName.toLowerCase()} «${(copia.textContent ?? "").replace(/\s+/g, " ").trim().slice(0, 80)}»`;
  });
  e.comprobar(`foco ${momento}`, enfocado, `en ${esperado}`, enfocado ? `en ${esperado}` : obtenido);
}

async function comprobarSinFoco(e: Caso, momento: string, v: Ventana): Promise<void> {
  await esperarUnMomento(REPOSO);
  const dentro = await v.contenido.filter({ visible: true }).evaluate((nodo) => nodo.contains(document.activeElement));
  e.comprobar(`foco ${momento}`, !dentro, "fuera del contenido", dentro ? "dentro del contenido" : "fuera del contenido");
}

async function llegarA(v: Ventana, objetivo: Locator): Promise<void> {
  await objetivo.waitFor();
  for (let paradas = 0; !(await objetivo.evaluate((nodo) => nodo === document.activeElement)); paradas += 1) {
    if (paradas === PARADAS_MAXIMAS) {
      throw new Error("No se llegó al elemento con el teclado.");
    }
    await v.pagina.keyboard.press("Tab");
  }
}

async function mantenerIntro(v: Ventana, boton: Locator): Promise<void> {
  const teclado = v.pagina.keyboard;
  await llegarA(v, boton);
  for (let pulsacion = 0; pulsacion < PULSACIONES; pulsacion += 1) {
    await teclado.down("Enter");
    await esperarUnMomento(40);
  }
  await teclado.up("Enter");
}

async function reemplazar(v: Ventana, campo: Locator, texto: string): Promise<void> {
  await llegarA(v, campo);
  await v.pagina.keyboard.press("Control+A");
  await v.pagina.keyboard.type(texto);
}

async function conDemora(v: Ventana, accion: () => Promise<void>): Promise<void> {
  const demorar = async (ruta: Route) => {
    if (ruta.request().method() === "POST") {
      await esperarUnMomento(DEMORA);
    }
    await ruta.fallback();
  };
  await v.pagina.route("**/portal/**", demorar);
  try {
    await accion();
  } finally {
    await v.pagina.unroute("**/portal/**", demorar);
  }
}

async function conRedLenta(v: Ventana, accion: () => Promise<void>): Promise<void> {
  const conexion = await v.pagina.context().newCDPSession(v.pagina);
  await conexion.send("Network.enable");
  await conexion.send("Network.emulateNetworkConditions", RED_LENTA);
  try {
    await accion();
  } finally {
    await conexion.send("Network.emulateNetworkConditions", RED_NORMAL);
    await conexion.detach();
  }
}

function contarEnvios(v: Ventana): () => number {
  let envios = 0;
  v.pagina.on("request", (peticion) => {
    envios += peticion.method() === "POST" ? 1 : 0;
  });
  return () => envios;
}

async function contarAnuncios(v: Ventana, aviso: string): Promise<void> {
  await v.pagina.evaluate((texto) => {
    const contador = globalThis as Contador;
    contador.anuncios = 0;
    new MutationObserver((cambios) => {
      for (const { target, addedNodes } of cambios) {
        for (const nodo of Array.from(addedNodes)) {
          const region = (nodo instanceof Element ? nodo : target instanceof Element ? target : target.parentElement)?.closest('[role="status"], [role="alert"], [aria-live]');
          const interior = nodo instanceof Element ? nodo.querySelector('[role="status"], [role="alert"], [aria-live]') : null;
          if ((region || interior) && nodo.textContent?.includes(texto)) {
            contador.anuncios = (contador.anuncios ?? 0) + 1;
          }
        }
      }
    }).observe(document.body, { subtree: true, childList: true });
  }, aviso);
}

function anuncios(v: Ventana): Promise<number | undefined> {
  return v.pagina.evaluate(() => (globalThis as Contador).anuncios);
}

async function volverAtras(v: Ventana, ruta: string, listo: Locator): Promise<void> {
  await v.pagina.goBack();
  await v.pagina.waitForURL((direccion) => direccion.pathname === ruta);
  await listo.waitFor();
}

defecto(
  "BUG-025-A",
  "Después de «Presentes los que faltan» el foco se queda en ese botón",
  [
    { cuenta: "lucia", texto: "Mantiene pulsada la tecla Intro en «Presentes los que faltan»" },
    { cuenta: "lucia", texto: "Vuelve a pulsar el botón con Intro y con la barra espaciadora" },
    { cuenta: "lucia", texto: "Sale por el menú y vuelve" },
    { cuenta: "lucia", texto: "Guarda la asistencia" },
  ],
  async (e) => {
    const club = await crearClub(e, e.nombre("Club de ensayo BUG-025 A"));
    await crearIntegrante(e, club, "Mateo", "Villón Cárdenas");
    await crearIntegrante(e, club, "Amelia", "Rosales Pincay");
    const { id } = await crearEjecutada(e, club, e.nombre("Sesión de ensayo BUG-025 A"));
    const ruta = `/portal/asistencia/${id}`;
    const faltan = (v: Ventana) => v.boton(FALTAN).filter({ visible: true });
    const guardada = async () => {
      const { datos } = await e.consultar("lucia", "GET", "/api/actividades/{id}/asistencia", { ruta: { id } });
      return datos.estudiantes?.map(({ estado }) => estado ?? null);
    };
    let envios = () => 0;

    await e.enPantalla(
      1,
      "lucia",
      async (v) => {
        await v.ir(ruta);
        envios = contarEnvios(v);
        await mantenerIntro(v, faltan(v));
        await comprobarFoco(e, v, "después de mantener pulsada la tecla Intro", faltan(v), `«${FALTAN}»`);
        e.igual("peticiones de guardado", envios(), 0);
        e.igual("asistencia guardada", await guardada(), [null, null]);
      },
      { mano: new Teclado() },
    );

    await e.enPantalla(2, "lucia", async (v) => {
      await v.pagina.keyboard.press("Enter");
      await v.pagina.keyboard.press("Space");
      await comprobarFoco(e, v, "al volver a pulsar el botón", faltan(v), `«${FALTAN}»`);
      e.igual("opacidad del botón", await faltan(v).evaluate((nodo) => getComputedStyle(nodo).opacity), "0.5");
      e.igual("peticiones de guardado", envios(), 0);
    });

    await e.enPantalla(3, "lucia", async (v) => {
      await v.abrirDelMenu("Evidencias");
      await volverAtras(v, ruta, faltan(v));
      await comprobarSinFoco(e, "al volver por el historial", v);
    });

    await e.enPantalla(4, "lucia", async (v) => {
      await conDemora(v, async () => {
        await v.pulsar(v.boton("Guardar asistencia"));
        await esperarUnMomento(REPOSO);
        e.igual("el botón se desactiva mientras se guarda", await faltan(v).evaluate((nodo) => nodo.matches(":disabled")), true);
        await v.avisoQueEmpieza("La asistencia quedó guardada: 2 presentes");
      });
      e.igual("asistencia guardada", await guardada(), ["PRESENTE", "PRESENTE"]);
    });
  },
);

defecto(
  "BUG-025-B",
  "Cuando ya no quedan estados posibles el foco va al título de la sección",
  [
    { cuenta: "elena", texto: "Inicia un curso, que todavía puede cambiar de estado" },
    { cuenta: "elena", texto: "Cancela el curso con una conexión lenta" },
    { cuenta: "elena", texto: "Cierra el club" },
    { cuenta: "elena", texto: "Sale por el menú mientras se cancela otro curso y vuelve" },
  ],
  async (e) => {
    const club = await crearClub(e, e.nombre("Club de ensayo BUG-025 B"));
    const otroClub = await crearClub(e, e.nombre("Club de ensayo BUG-025 B2"));
    const curso = await crearCurso(e, club, e.nombre("Curso de ensayo BUG-025 B"), { estado: "PLANIFICADO" });
    const otroCurso = await crearCurso(e, club, e.nombre("Curso de ensayo BUG-025 B2"));
    const seccion = (v: Ventana, titulo: string) => v.pagina.getByRole("region", { name: titulo, exact: true }).filter({ visible: true });
    const tituloDe = (v: Ventana, titulo: string) => seccion(v, titulo).getByRole("heading", { name: titulo, exact: true });
    const confirmar = (v: Ventana, titulo: string) => v.boton("Confirmar cambio", seccion(v, titulo));
    const cambiar = async (v: Ventana, titulo: string, opcion: RegExp, motivo?: string) => {
      await v.pulsar(seccion(v, titulo).getByRole("button", { name: opcion }));
      if (motivo) {
        await v.escribir(v.campo("Motivo", seccion(v, titulo)), motivo);
      }
      await v.pulsar(confirmar(v, titulo));
    };

    await e.enPantalla(
      1,
      "elena",
      async (v) => {
        await v.ir(`/portal/cursos/${curso.id}`);
        await cambiar(v, "Estado del curso", /^Iniciar/);
        await v.aviso(ESTADO_DEL_CURSO);
        await v.muestra("estado del curso", seccion(v, "Estado del curso").getByText("En curso", { exact: true }));
        await comprobarFoco(e, v, "cuando quedan opciones", confirmar(v, "Estado del curso"), "«Confirmar cambio»");
      },
      { mano: new Teclado() },
    );

    await e.enPantalla(2, "elena", async (v) => {
      await contarAnuncios(v, ESTADO_DEL_CURSO);
      await conRedLenta(v, async () => {
        await cambiar(v, "Estado del curso", /^Cancelar el curso/, "El laboratorio cierra por mantenimiento");
        await v.muestra("curso sin más estados", seccion(v, "Estado del curso").getByText("Un curso finalizado o cancelado ya no cambia de estado."));
      });
      await comprobarFoco(e, v, "cuando no quedan opciones", tituloDe(v, "Estado del curso"), "el título «Estado del curso»");
      e.igual("veces que se anuncia el aviso", await anuncios(v), 1);
    });

    await e.enPantalla(3, "elena", async (v) => {
      await v.ir(`/portal/clubes/${otroClub.id}`);
      await cambiar(v, "Estado del club", /^Cerrar/, "El club terminó sus actividades");
      await v.muestra("club sin más estados", seccion(v, "Estado del club").getByText("El club está cerrado. Solo un administrador puede reabrirlo."));
      await comprobarFoco(e, v, "al cerrar el club", tituloDe(v, "Estado del club"), "el título «Estado del club»");
    });

    await e.enPantalla(4, "elena", async (v) => {
      const ruta = `/portal/cursos/${otroCurso.id}`;
      await v.ir(ruta);
      await conDemora(v, async () => {
        await cambiar(v, "Estado del curso", /^Cancelar el curso/, "El laboratorio cierra por mantenimiento");
        await v.abrirDelMenu("Competencias");
        await esperarUnMomento(DEMORA + REPOSO);
      });
      await volverAtras(v, ruta, tituloDe(v, "Estado del curso"));
      await v.muestra("curso sin más estados", seccion(v, "Estado del curso").getByText("Un curso finalizado o cancelado ya no cambia de estado."));
      await comprobarSinFoco(e, "al volver por el historial", v);
    });
  },
);

defecto(
  "BUG-025-C",
  "Al confirmar que es otro estudiante el foco va a «Guardar cambios»",
  [
    { cuenta: "elena", texto: "Cambia el nombre por el de otro estudiante y mantiene pulsada la tecla Intro en «Es otro estudiante, guardar»" },
    { cuenta: "elena", texto: "Pone el nombre de otra estudiante y elige «Revisar los datos»" },
    { cuenta: "elena", texto: "Sale por el menú mientras se guarda y vuelve" },
    { cuenta: "elena", texto: "Registra un estudiante nuevo con el mismo nombre" },
  ],
  async (e) => {
    const conocido = await crearEstudiante(e, "Homero", "Baque Lindao");
    const conocida = await crearEstudiante(e, "Dalila", "Suco Merchán");
    const estudiante = await crearEstudiante(e, "Joel", "Mite Salazar");
    const ruta = `/portal/estudiantes/${estudiante.id}`;
    const guardar = (v: Ventana) => v.boton("Guardar cambios", v.pagina.getByRole("form", { name: "Datos del estudiante", exact: true }).filter({ visible: true }));
    const confirmar = (v: Ventana) => v.boton("Es otro estudiante, guardar");
    const renombrar = async (v: Ventana, { nombres, apellidos }: Pick<Estudiante, "nombres" | "apellidos">) => {
      await reemplazar(v, v.campo("Nombres"), nombres);
      await reemplazar(v, v.campo("Apellidos"), apellidos);
    };
    let envios = () => 0;

    await e.enPantalla(
      1,
      "elena",
      async (v) => {
        await v.ir(ruta);
        await contarAnuncios(v, ESTUDIANTE_GUARDADO);
        await renombrar(v, conocido);
        await v.pulsar(guardar(v));
        await confirmar(v).waitFor();
        envios = contarEnvios(v);
        await mantenerIntro(v, confirmar(v));
        await v.aviso(ESTUDIANTE_GUARDADO);
        await comprobarFoco(e, v, "después de confirmar", guardar(v), "«Guardar cambios»");
        e.igual("veces que se guardan los datos", envios(), 1);
        e.igual("veces que se anuncia el aviso", await anuncios(v), 1);
      },
      { mano: new Teclado() },
    );

    await e.enPantalla(2, "elena", async (v) => {
      await renombrar(v, conocida);
      await v.pulsar(guardar(v));
      await v.pulsar(v.boton("Revisar los datos"));
      await comprobarFoco(e, v, "al revisar los datos", v.campo("Nombres"), "«Nombres»");
    });

    await e.enPantalla(3, "elena", async (v) => {
      await v.pulsar(guardar(v));
      await confirmar(v).waitFor();
      await conDemora(v, async () => {
        await v.pulsar(confirmar(v));
        await v.abrirDelMenu("Clubes");
        await esperarUnMomento(DEMORA + REPOSO);
      });
      await volverAtras(v, ruta, guardar(v));
      await comprobarSinFoco(e, "al volver por el historial", v);
    });

    await e.enPantalla(4, "elena", async (v) => {
      await v.ir("/portal/estudiantes/nuevo");
      await v.escribir("Nombres", conocido.nombres);
      await v.escribir("Apellidos", conocido.apellidos);
      await v.elegir("Curso educativo", "10");
      await v.pulsar(v.boton("Registrar estudiante"));
      await v.pulsar(v.boton("Es otro estudiante, registrar"));
      await v.pagina.waitForURL((direccion) => /\/portal\/estudiantes\/\d+$/.test(direccion.pathname));
    });
  },
);
