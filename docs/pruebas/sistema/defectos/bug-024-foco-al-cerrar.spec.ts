import type { Locator, Route } from "@playwright/test";
import { archivoDeMuestra } from "../apoyo/archivos.ts";
import type { Caso } from "../apoyo/caso.ts";
import { esperarUnMomento } from "../apoyo/contenedores.ts";
import {
  crearActividad,
  crearClub,
  crearCurso,
  crearCursoTerminado,
  crearEjecutada,
  crearEstudiante,
  crearEvidencia,
  crearIntegrante,
  pedirRetiro,
} from "../apoyo/datos.ts";
import { dentroDe } from "../apoyo/fechas.ts";
import { Teclado } from "../apoyo/portal/teclado.ts";
import type { Ventana } from "../apoyo/portal/ventana.ts";
import { defecto } from "./defecto.ts";

const REPOSO = 1_000;
const DEMORA = 2_500;
const PARADAS_MAXIMAS = 250;
const PULSACIONES = 15;
const SIN_CONEXION = "No hay conexión con el portal. Tus datos siguen en el formulario; vuelve a intentarlo.";
const GUARDADA = "Los cambios de la evidencia se guardaron.";
const EVIDENCIA_RETIRADA = "La evidencia se retiró y su archivo se eliminó del repositorio.";
const HORARIO_ELIMINADO = "El horario se eliminó.";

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

async function comprobarSinFoco(e: Caso, momento: string, zona: Locator): Promise<void> {
  await esperarUnMomento(REPOSO);
  const dentro = await zona.evaluate((nodo) => nodo.contains(document.activeElement));
  e.comprobar(`foco ${momento}`, !dentro, "fuera del componente", dentro ? "dentro del componente" : "fuera del componente");
}

async function pulsarIntroSinSoltar(v: Ventana): Promise<void> {
  for (let pulsacion = 0; pulsacion < PULSACIONES; pulsacion += 1) {
    await v.pagina.keyboard.down("Enter");
    await esperarUnMomento(40);
  }
}

async function mantenerIntro(v: Ventana, boton: Locator): Promise<void> {
  const teclado = v.pagina.keyboard;
  await boton.waitFor();
  for (let paradas = 0; !(await boton.evaluate((nodo) => nodo === document.activeElement)); paradas += 1) {
    if (paradas === PARADAS_MAXIMAS) {
      throw new Error("No se llegó con el teclado al botón.");
    }
    await teclado.press("Tab");
  }
  await pulsarIntroSinSoltar(v);
  await teclado.up("Enter");
}

async function sinConexion(v: Ventana, accion: () => Promise<void>): Promise<void> {
  const cortar = (ruta: Route) => (ruta.request().method() === "POST" ? ruta.abort() : ruta.fallback());
  await v.pagina.route("**/portal/**", cortar);
  try {
    await accion();
    await v.aviso(SIN_CONEXION);
  } finally {
    await v.pagina.unroute("**/portal/**", cortar);
  }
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

defecto(
  "BUG-024-A",
  "Al cerrar el formulario de una evidencia el foco vuelve al botón que lo abrió",
  [
    { cuenta: "lucia", texto: "Abre «Editar» y «Retirar» de una evidencia y los cierra con «Volver»" },
    { cuenta: "lucia", texto: "Guarda los cambios de la evidencia" },
    { cuenta: "lucia", texto: "Guarda desde un campo con la tecla Intro mantenida" },
    { cuenta: "lucia", texto: "Sale por el menú con el formulario abierto y vuelve" },
    { cuenta: "lucia", texto: "Sale por el menú mientras se guardan los cambios y vuelve" },
    { cuenta: "lucia", texto: "Retira la evidencia" },
  ],
  async (e) => {
    const club = await crearClub(e, e.nombre("Club de ensayo BUG-024 A"));
    const { id } = await crearEjecutada(e, club, e.nombre("Sesión de ensayo BUG-024 A"));
    const titulo = "Robot en la pista";
    for (const [nombre, archivo] of [
      [titulo, "foto-taller.jpg"],
      ["Robot en el taller", "prototipo.png"],
    ] as const) {
      await crearEvidencia(e, id, { tipo: "FOTOGRAFIA", titulo: nombre, descripcion: nombre, sinEstudiantesIdentificables: true }, archivoDeMuestra(archivo));
    }
    const ajustes = { mano: new Teclado() };
    const tarjeta = (v: Ventana) => v.pagina.getByRole("article", { name: titulo, exact: true }).filter({ visible: true });
    const editar = (v: Ventana) => v.boton(`Editar ${titulo}`);
    const retirar = (v: Ventana) => v.boton(`Retirar ${titulo}`);
    const volverAtras = async (v: Ventana) => {
      await v.pagina.goBack();
      await v.pagina.waitForURL((direccion) => direccion.pathname === `/portal/evidencias/${id}`);
      await editar(v).waitFor();
    };

    await e.enPantalla(
      1,
      "lucia",
      async (v) => {
        await v.ir(`/portal/evidencias/${id}`);
        await v.pulsar(editar(v));
        await v.pulsar(v.boton("Volver", tarjeta(v)));
        await comprobarFoco(e, v, "al cerrar la edición", editar(v), `«Editar ${titulo}»`);
        await v.pulsar(retirar(v));
        await v.pulsar(v.boton("Volver", tarjeta(v)));
        await comprobarFoco(e, v, "al cerrar el retiro", retirar(v), `«Retirar ${titulo}»`);
      },
      ajustes,
    );

    await e.enPantalla(2, "lucia", async (v) => {
      await contarAnuncios(v, GUARDADA);
      await v.pulsar(editar(v));
      await v.campo("Título", tarjeta(v)).and(v.pagina.locator(":focus")).waitFor();
      await v.pagina.keyboard.press("Tab");
      await v.pagina.keyboard.press("Control+A");
      await v.pagina.keyboard.type("El robot en la última práctica");
      await v.pulsar(v.boton("Guardar cambios", tarjeta(v)));
      await v.aviso(GUARDADA);
      await comprobarFoco(e, v, "después de guardar", editar(v), `«Editar ${titulo}»`);
      e.igual("veces que se anuncia el aviso", await anuncios(v), 1);
      await v.muestra("descripción guardada", tarjeta(v).getByText("El robot en la última práctica", { exact: true }));
    });

    await e.enPantalla(3, "lucia", async (v) => {
      let envios = 0;
      v.pagina.on("request", (peticion) => {
        envios += peticion.method() === "POST" ? 1 : 0;
      });
      await v.pulsar(editar(v));
      await v.campo("Título", tarjeta(v)).and(v.pagina.locator(":focus")).waitFor();
      await pulsarIntroSinSoltar(v);
      await v.aviso(GUARDADA);
      await pulsarIntroSinSoltar(v);
      await v.pagina.keyboard.up("Enter");
      await comprobarFoco(e, v, "después de guardar con la tecla Intro mantenida", editar(v), `«Editar ${titulo}»`);
      e.igual("veces que se guardan los cambios", envios, 1);
    });

    await e.enPantalla(4, "lucia", async (v) => {
      await v.pulsar(editar(v));
      await v.campo("Título", tarjeta(v)).waitFor();
      await v.abrirDelMenu("Asistencia");
      await volverAtras(v);
      await comprobarSinFoco(e, "al volver por el historial", tarjeta(v));
    });

    await e.enPantalla(5, "lucia", async (v) => {
      const demorar = async (ruta: Route) => {
        if (ruta.request().method() === "POST") {
          await esperarUnMomento(DEMORA);
        }
        await ruta.fallback();
      };
      await v.pagina.route("**/portal/**", demorar);
      await v.pulsar(editar(v));
      await v.pulsar(v.boton("Guardar cambios", tarjeta(v)));
      await v.abrirDelMenu("Asistencia");
      await esperarUnMomento(DEMORA + REPOSO);
      await v.pagina.unroute("**/portal/**", demorar);
      await volverAtras(v);
      await comprobarSinFoco(e, "al volver después de un guardado que terminó con la pantalla oculta", tarjeta(v));
    });

    await e.enPantalla(6, "lucia", async (v) => {
      await v.pulsar(retirar(v));
      await v.escribir("Motivo del retiro", "La imagen salió borrosa");
      await v.pulsar(v.boton("Sí, retirar"));
      await v.aviso(EVIDENCIA_RETIRADA);
      await comprobarFoco(e, v, "después de retirar", tarjeta(v), "la tarjeta de la evidencia");
    });
  },
);

defecto(
  "BUG-024-B",
  "Al cerrar una acción con motivo el foco vuelve al botón que la abrió",
  [
    { cuenta: "lucia", texto: "Abre «Cancelar sesión» y la cierra con «Volver»" },
    { cuenta: "elena", texto: "Abre «Rechazar retiro» y la cierra con «Volver»" },
    { cuenta: "elena", texto: "Rechaza el retiro" },
  ],
  async (e) => {
    const club = await crearClub(e, e.nombre("Club de ensayo BUG-024 B"));
    const { id } = await crearActividad(e, club, e.nombre("Sesión de ensayo BUG-024 B"), { fecha: dentroDe(3) });
    const retiro = await pedirRetiro(e, "lucia", await crearIntegrante(e, club, "Mireya", "Suárez Panchana"));

    await e.enPantalla(
      1,
      "lucia",
      async (v) => {
        await v.ir(`/portal/actividades/${id}`);
        await v.pulsar(v.boton("Cancelar sesión"));
        await v.pulsar(v.boton("Volver", v.contenido));
        await comprobarFoco(e, v, "al cerrar la cancelación", v.boton("Cancelar sesión"), "«Cancelar sesión»");
      },
      { mano: new Teclado() },
    );

    await e.enPantalla(
      2,
      "elena",
      async (v) => {
        await v.ir(`/portal/retiros/${retiro}`);
        await v.pulsar(v.boton("Rechazar retiro"));
        await v.pulsar(v.boton("Volver", v.contenido));
        await comprobarFoco(e, v, "al cerrar el rechazo", v.boton("Rechazar retiro"), "«Rechazar retiro»");
      },
      { mano: new Teclado() },
    );

    await e.enPantalla(3, "elena", async (v) => {
      await v.pulsar(v.boton("Rechazar retiro"));
      await v.escribir("Motivo", "La familia decidió que continúe en el club");
      await v.pulsar(v.boton("Sí, rechazar"));
      await v.pagina.waitForURL((direccion) => direccion.search === "?aviso=rechazado");
      await v.aviso("El retiro se rechazó. El estudiante sigue en el club.");
    });
  },
);

defecto(
  "BUG-024-C",
  "La confirmación de una eliminación recibe el foco en «No, conservar» y lo devuelve al cerrarse",
  [
    { cuenta: "elena", texto: "Mantiene pulsada la tecla Intro en «Eliminar estudiante»" },
    { cuenta: "elena", texto: "Abre la confirmación y dice que no" },
    { cuenta: "elena", texto: "Confirma sin conexión" },
    { cuenta: "elena", texto: "Sale por el menú con la confirmación abierta y vuelve" },
    { cuenta: "lucia", texto: "Abre «Eliminar sesión» y dice que no" },
    { cuenta: "elena", texto: "Elimina el estudiante" },
  ],
  async (e) => {
    const estudiante = await crearEstudiante(e, "Zoila", "Zeta Paz");
    const club = await crearClub(e, e.nombre("Club de ensayo BUG-024 C"));
    const { id: sesion } = await crearActividad(e, club, e.nombre("Sesión de ensayo BUG-024 C"), { fecha: dentroDe(3) });
    const ruta = `/portal/estudiantes/${estudiante.id}`;
    const eliminar = (v: Ventana) => v.boton("Eliminar estudiante");
    const conservar = (v: Ventana) => v.boton("No, conservar");

    await e.enPantalla(
      1,
      "elena",
      async (v) => {
        await v.ir(ruta);
        await mantenerIntro(v, eliminar(v));
        await comprobarFoco(e, v, "después de mantener pulsada la tecla Intro", conservar(v), "«No, conservar»");
        const { id } = await e.previo("elena", "GET", "/api/estudiantes/{id}", { ruta: { id: estudiante.id } });
        e.igual("el estudiante sigue registrado", id, estudiante.id);
      },
      { mano: new Teclado() },
    );

    await e.enPantalla(2, "elena", async (v) => {
      await v.pulsar(conservar(v));
      await comprobarFoco(e, v, "al decir que no", eliminar(v), "«Eliminar estudiante»");
      await v.pulsar(eliminar(v));
      await comprobarFoco(e, v, "al abrir la confirmación", conservar(v), "«No, conservar»");
    });

    await e.enPantalla(3, "elena", async (v) => {
      await sinConexion(v, () => v.pulsar(v.boton("Sí, eliminar")));
      await comprobarFoco(e, v, "cuando la eliminación falla", eliminar(v), "«Eliminar estudiante»");
    });

    await e.enPantalla(4, "elena", async (v) => {
      await v.pulsar(eliminar(v));
      await conservar(v).waitFor();
      await v.abrirDelMenu("Clubes");
      await v.pagina.goBack();
      await v.pagina.waitForURL((direccion) => direccion.pathname === ruta);
      await eliminar(v).waitFor();
      await comprobarSinFoco(e, "al volver por el historial", v.pagina.getByRole("region", { name: "Eliminar el registro" }));
    });

    await e.enPantalla(
      5,
      "lucia",
      async (v) => {
        await v.ir(`/portal/actividades/${sesion}`);
        await v.pulsar(v.boton("Eliminar sesión"));
        await comprobarFoco(e, v, "al abrir la confirmación de la sesión", conservar(v), "«No, conservar»");
        await v.pulsar(conservar(v));
        await comprobarFoco(e, v, "al conservar la sesión", v.boton("Eliminar sesión"), "«Eliminar sesión»");
      },
      { mano: new Teclado() },
    );

    await e.enPantalla(6, "elena", async (v) => {
      await v.pulsar(eliminar(v));
      await v.pulsar(v.boton("Sí, eliminar"));
      await v.pagina.waitForURL((direccion) => direccion.pathname === "/portal/estudiantes");
      await v.aviso("El estudiante se eliminó del sistema.");
    });
  },
);

defecto(
  "BUG-024-D",
  "La confirmación de un certificado recibe el foco en «No» y lo devuelve al cerrarse",
  [
    { cuenta: "elena", texto: "Mantiene pulsada la tecla Intro en «Emitir certificado»" },
    { cuenta: "elena", texto: "Abre la confirmación y dice que no" },
    { cuenta: "elena", texto: "Confirma sin conexión" },
    { cuenta: "elena", texto: "Emite el certificado" },
  ],
  async (e) => {
    const { curso, integrante } = await crearCursoTerminado(e, "BUG-024 D", "Bruno", "Tigrero Zavala", "APROBADO");
    const opcion = (v: Ventana, tipo = "Aprobación de curso") =>
      v.elemento("listitem", integrante.apellidos).first().getByRole("listitem").filter({ hasText: tipo });
    const emitir = (v: Ventana) => v.boton("Emitir certificado", opcion(v));
    const no = (v: Ventana) => v.boton("No", opcion(v));

    await e.enPantalla(
      1,
      "elena",
      async (v) => {
        await v.ir(`/portal/certificados/cursos/${curso.id}`);
        await mantenerIntro(v, emitir(v));
        await comprobarFoco(e, v, "después de mantener pulsada la tecla Intro", no(v), "«No»");
        await v.muestra("certificado sin emitir", v.boton("Sí, emitir", opcion(v)));
      },
      { mano: new Teclado() },
    );

    await e.enPantalla(2, "elena", async (v) => {
      await v.pulsar(no(v));
      await comprobarFoco(e, v, "al decir que no", emitir(v), "«Emitir certificado» de la aprobación");
      const participacion = opcion(v, "Participación en curso");
      await v.pulsar(v.boton("Emitir certificado", participacion));
      await comprobarFoco(e, v, "al abrir la confirmación de la participación", v.boton("No", participacion), "«No»");
      await v.pulsar(v.boton("No", participacion));
      await comprobarFoco(e, v, "al decir que no a la participación", v.boton("Emitir certificado", participacion), "«Emitir certificado» de la participación");
    });

    await e.enPantalla(3, "elena", async (v) => {
      await v.pulsar(emitir(v));
      await sinConexion(v, () => v.pulsar(v.boton("Sí, emitir", opcion(v))));
      await comprobarFoco(e, v, "cuando la emisión falla", emitir(v), "«Emitir certificado» de la aprobación");
    });

    await e.enPantalla(4, "elena", async (v) => {
      await v.pulsar(emitir(v));
      await v.pulsar(v.boton("Sí, emitir", opcion(v)));
      await v.pagina.waitForURL(/\/portal\/certificados\/\d+/);
      await v.muestra("certificado emitido", v.pagina.getByRole("region", { name: "Datos del certificado" }));
    });
  },
);

defecto(
  "BUG-024-E",
  "Los horarios del curso conservan el foco al confirmar, cancelar y eliminar",
  [
    { cuenta: "elena", texto: "Mantiene pulsada la tecla Intro en «Eliminar» de un horario" },
    { cuenta: "elena", texto: "Abre la confirmación y dice que no" },
    { cuenta: "elena", texto: "Confirma sin conexión" },
    { cuenta: "elena", texto: "Edita un horario y cancela la edición" },
    { cuenta: "elena", texto: "Elimina el horario" },
  ],
  async (e) => {
    const club = await crearClub(e, e.nombre("Club de ensayo BUG-024 E"));
    const curso = await crearCurso(e, club, e.nombre("Curso de ensayo BUG-024 E"), { estado: "PLANIFICADO" });
    for (const diaSemana of [3, 5]) {
      await e.previo("elena", "POST", "/api/cursos/{cursoId}/horarios", {
        ruta: { cursoId: curso.id },
        cuerpo: { diaSemana, horaInicio: "10:00", horaFin: "11:00", tipoSesion: "PRESENCIAL" },
      });
    }
    const LUNES = "Lunes, 08:00 a 09:00";
    const MIERCOLES = "Miércoles, 10:00 a 11:00";
    const VIERNES = "Viernes, 10:00 a 11:00";
    const seccion = (v: Ventana) => v.pagina.getByRole("region", { name: "Horario semanal" });
    const fila = (v: Ventana, horario: string) => seccion(v).getByRole("listitem").filter({ hasText: horario });
    const eliminar = (v: Ventana, horario: string) => v.boton(`Eliminar el horario ${horario}`);
    const editar = (v: Ventana, horario: string) => v.boton(`Editar el horario ${horario}`);
    const no = (v: Ventana, horario: string) => v.boton("No", fila(v, horario));

    await e.enPantalla(
      1,
      "elena",
      async (v) => {
        await v.ir(`/portal/cursos/${curso.id}`);
        await mantenerIntro(v, eliminar(v, VIERNES));
        await comprobarFoco(e, v, "después de mantener pulsada la tecla Intro", no(v, VIERNES), "«No»");
        const { horarios } = await e.previo("elena", "GET", "/api/cursos/{id}", { ruta: { id: curso.id } });
        e.igual("horarios del curso", horarios?.length, 3);
      },
      { mano: new Teclado() },
    );

    await e.enPantalla(2, "elena", async (v) => {
      for (const horario of [LUNES, MIERCOLES]) {
        await v.pulsar(eliminar(v, horario));
        await comprobarFoco(e, v, `al abrir la confirmación del ${horario}`, no(v, horario), "«No»");
        await v.pulsar(no(v, horario));
        await comprobarFoco(e, v, `al decir que no al ${horario}`, eliminar(v, horario), `«Eliminar el horario ${horario}»`);
      }
    });

    await e.enPantalla(3, "elena", async (v) => {
      await v.pulsar(eliminar(v, MIERCOLES));
      await sinConexion(v, () => v.pulsar(v.boton("Sí, eliminar", fila(v, MIERCOLES))));
      await comprobarFoco(e, v, "cuando la eliminación falla", eliminar(v, MIERCOLES), `«Eliminar el horario ${MIERCOLES}»`);
    });

    await e.enPantalla(4, "elena", async (v) => {
      await v.pulsar(editar(v, MIERCOLES));
      await v.pulsar(v.boton("Cancelar edición"));
      await comprobarFoco(e, v, "al cancelar la edición", editar(v, MIERCOLES), `«Editar el horario ${MIERCOLES}»`);
    });

    await e.enPantalla(5, "elena", async (v) => {
      await contarAnuncios(v, HORARIO_ELIMINADO);
      await v.pulsar(eliminar(v, MIERCOLES));
      await v.pulsar(v.boton("Sí, eliminar", fila(v, MIERCOLES)));
      await v.aviso(HORARIO_ELIMINADO);
      await comprobarFoco(e, v, "después de eliminar", seccion(v).getByRole("heading", { name: "Horario semanal", exact: true }), "el título «Horario semanal»");
      e.igual("veces que se anuncia el aviso", await anuncios(v), 1);
      await v.noMuestra("horario eliminado", fila(v, MIERCOLES));
    });
  },
);
