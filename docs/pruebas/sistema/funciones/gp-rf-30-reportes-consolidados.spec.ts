import type { Locator } from "@playwright/test";
import { archivoDeMuestra, hojasDelXlsx, textoDelPdf, type HojaDeCalculo } from "../apoyo/archivos.ts";
import type { Caso } from "../apoyo/caso.ts";
import {
  clubDePractica,
  crearClub,
  crearEjecutada,
  crearEvidencia,
  crearIntegrante,
  crearProyecto,
  institucionDe,
  institucionDePractica,
  periodoVigente,
  type Club,
  type Integrante,
} from "../apoyo/datos.ts";
import type { Persona } from "../apoyo/ensayo.ts";
import { enTexto, hoy } from "../apoyo/fechas.ts";
import { infraccionesGraves, nombresAccesibles, revisarEnLosDosTemas } from "../apoyo/portal/accesibilidad.ts";
import { unaLinea, type Ventana } from "../apoyo/portal/ventana.ts";
import { funcion } from "./funcion.ts";

const RUTA = "/portal/reportes";
const PDF = "PDF";
const HOJA = "Hoja de cálculo (.xlsx)";

const GRUPOS = [
  { grupo: "Informe general", tarjetas: ["Informe consolidado", "Instituciones"] },
  { grupo: "Clubes y participantes", tarjetas: ["Matrícula y cupos", "Participantes"] },
  { grupo: "Actividades y asistencia", tarjetas: ["Seguimiento de actividades", "Asistencia", "Evidencias"] },
  { grupo: "Resultados y certificados", tarjetas: ["Resultados", "Certificados"] },
];

const NUEVOS = [
  { id: "consolidado", titulo: "Informe consolidado", boton: "Descargar el informe consolidado", enElPdf: "TIPI 3.0 · Informe consolidado" },
  { id: "instituciones", titulo: "Instituciones", boton: "Descargar el reporte de instituciones", enElPdf: "TIPI 3.0 · Reporte de instituciones adheridas" },
  { id: "participantes", titulo: "Participantes", boton: "Descargar el reporte de participantes", enElPdf: "TIPI 3.0 · Reporte de participantes" },
  { id: "evidencias", titulo: "Evidencias", boton: "Descargar el reporte de evidencias", enElPdf: "TIPI 3.0 · Reporte de evidencias" },
  { id: "resultados", titulo: "Resultados", boton: "Descargar el reporte de resultados", enElPdf: "TIPI 3.0 · Reporte de resultados educativos" },
] as const;

type Nuevo = (typeof NUEVOS)[number];

const CON_CLUB = NUEVOS.filter(({ id }) => id !== "consolidado" && id !== "instituciones");
const MATRICULA = { id: "matricula", titulo: "Matrícula y cupos", boton: "Descargar el reporte de matrícula y cupos" };
const DESCRIPCIONES: Record<string, string[]> = {
  "Informe consolidado": ["No usa el rango de fechas."],
  Instituciones: ["No usa el período ni el rango de fechas."],
  "Matrícula y cupos": ["incluidos los clubes planificados", "No usa el rango de fechas."],
  Participantes: ["No cuenta los clubes planificados ni usa el rango de fechas."],
  "Seguimiento de actividades": ["Usa todos los filtros de la barra."],
  Asistencia: ["Usa todos los filtros de la barra."],
  Evidencias: ["No cuenta los clubes planificados.", "Usa todos los filtros de la barra."],
  Resultados: ["No cuenta los clubes planificados ni usa el rango de fechas."],
  Certificados: ["Usa todos los filtros de la barra."],
};
const FILTROS_NO_VALIDOS = "Los filtros de la descarga no son válidos.";
const SIN_PERMISO = "No tienes permiso para ese club o institución.";
const SIN_SERVIDOR = "El servidor no pudo generar el reporte.";
const DESCRIPCION_PRIVADA = "Detalle reservado de la práctica GP-RF-30";

function formulario(v: Ventana, titulo: string): Locator {
  return v.contenido.getByRole("form", { name: titulo, exact: true });
}

async function bajar(v: Ventana, tarjeta: { titulo: string; boton: string }, formato: string) {
  const suyo = formulario(v, tarjeta.titulo);
  await v.mano.marcar(v.opcion(formato, suyo));
  return v.descargar(() => v.pulsar(v.boton(tarjeta.boton, suyo)));
}

async function opcionesDe(v: Ventana, titulo: string, etiqueta: string): Promise<string[]> {
  return (await v.campo(etiqueta, formulario(v, titulo)).getByRole("option").allInnerTexts()).map(unaLinea);
}

async function elegida(v: Ventana, titulo: string, etiqueta: string): Promise<string> {
  return v.campo(etiqueta, formulario(v, titulo)).evaluate((lista) => (lista as HTMLSelectElement).selectedOptions[0]?.textContent ?? "");
}

function textoDeLaHoja(hojas: HojaDeCalculo[]): string {
  return hojas.flatMap(({ filas }) => filas.flat()).join(" ");
}

async function detalleDe(e: Caso, quien: Persona, archivo: string): Promise<string> {
  const { datos } = await e.consultar("marina", "GET", "/api/auditoria", {
    consulta: { accion: "REPORTE_EXPORTADO", usuario: e.usuarioDe(quien), desde: hoy(), hasta: hoy(), tamano: 100 },
  });
  return datos?.contenido?.find(({ detalle }) => detalle?.endsWith(`archivo=${archivo}`))?.detalle ?? `sin registro de ${archivo}`;
}

async function avisoEnSuTarjeta(e: Caso, v: Ventana, id: string, esperado: string): Promise<void> {
  const tarjeta = v.pagina.locator(`#reporte-${id}`);
  await v.muestra(`aviso en la tarjeta ${id}`, tarjeta.getByText(esperado));
  e.igual(`avisos en toda la página, ${id}`, await v.contenido.getByText(esperado).count(), 1);
  e.igual(`dirección con el aviso, ${id}`, new URL(v.pagina.url()).hash, `#reporte-${id}`);
}

interface Escenario {
  club: Club;
  planificado: Club;
  integrante: Integrante;
}

async function prepararEscenario(e: Caso, apellidos: string): Promise<Escenario> {
  const club = await crearClub(e, e.nombre(`Club ${e.ficha.id}`));
  const planificado = await crearClub(e, e.nombre(`Club planificado ${e.ficha.id}`), { estado: "PLANIFICADO" });
  const integrante = await crearIntegrante(e, club, "Maribel", apellidos);
  const { id } = await crearEjecutada(e, club, e.nombre(`Sesión ${e.ficha.id}`));
  await crearEvidencia(
    e,
    id,
    { tipo: "FOTOGRAFIA", titulo: `Prototipo ${e.ficha.id}`, descripcion: DESCRIPCION_PRIVADA, sinEstudiantesIdentificables: true },
    archivoDeMuestra("prototipo.png"),
  );
  const retirada = await crearEvidencia(
    e,
    id,
    { tipo: "DOCUMENTO", titulo: `Informe ${e.ficha.id}`, descripcion: DESCRIPCION_PRIVADA },
    archivoDeMuestra("informe-sesion.pdf"),
  );
  await e.previo("lucia", "POST", "/api/evidencias/{id}/retiro", { ruta: { id: retirada.id ?? 0 }, cuerpo: { motivo: "Se cargó por error" } });
  await crearProyecto(e, club, e.nombre(`Proyecto ${e.ficha.id}`), [integrante]);
  return { club, planificado, integrante };
}

function personalesDe({ nombres, apellidos, codigo }: Integrante): string[] {
  return [nombres, apellidos, codigo];
}

funcion(
  "GP-RF-30-N01",
  "Reportes reúne nueve tarjetas en cuatro grupos con sus propios filtros",
  [
    { cuenta: "tomas", texto: "Abre Reportes y revisa los grupos, las tarjetas y sus textos" },
    { cuenta: "tomas", texto: "Elige una institución y revisa los filtros de cada tarjeta" },
  ],
  async (e) => {
    const { nombre = "" } = await institucionDePractica(e, 1);

    await e.enPantalla(1, "tomas", async (v) => {
      await v.abrirDelMenu("Reportes");
      await formulario(v, "Certificados").waitFor();
      const grupos = await v.contenido.evaluate((pagina) =>
        Array.from(pagina.querySelectorAll("section"))
          .filter((seccion) => seccion.checkVisibility() && seccion.querySelector(":scope > h2"))
          .map((seccion) => ({
            grupo: seccion.querySelector(":scope > h2")?.textContent ?? "",
            tarjetas: Array.from(seccion.querySelectorAll("h3"), (titulo) => titulo.textContent ?? ""),
          })),
      );
      e.igual("grupos y tarjetas", grupos, GRUPOS);
      for (const [titulo, fragmentos] of Object.entries(DESCRIPCIONES)) {
        const tarjeta = v.contenido.getByRole("region", { name: titulo, exact: true });
        e.contiene(`descripción de ${titulo}`, unaLinea(await tarjeta.innerText()), ...fragmentos);
      }
    });

    await e.enPantalla(2, "tomas", async (v) => {
      await v.filtrar("Institución", nombre);
      await v.campo("Club", formulario(v, "Resultados")).waitFor();
      const conClub: Record<string, number> = {};
      for (const { tarjetas } of GRUPOS) {
        for (const titulo of tarjetas) {
          conClub[titulo] = await v.campo("Club", formulario(v, titulo)).count();
        }
      }
      e.igual("tarjetas con selector de club", conClub, {
        "Informe consolidado": 0,
        Instituciones: 0,
        "Matrícula y cupos": 1,
        Participantes: 1,
        "Seguimiento de actividades": 1,
        Asistencia: 1,
        Evidencias: 1,
        Resultados: 1,
        Certificados: 1,
      });
      e.igual("estados de adhesión", await opcionesDe(v, "Instituciones", "Estado de adhesión"), ["Todos los estados", "Pendientes", "Adheridas", "Suspendidas", "Retiradas"]);
      e.igual("estado de adhesión al empezar", await elegida(v, "Instituciones", "Estado de adhesión"), "Adheridas");
      e.igual("estados del club", await opcionesDe(v, "Matrícula y cupos", "Estado del club"), ["Todos los estados", "Planificados", "Activos", "Suspendidos", "Cerrados"]);
      await v.muestra("ayuda del estado del club", formulario(v, "Matrícula y cupos").getByText("No se aplica si eliges un club.", { exact: true }));
      e.igual("estados de la inscripción", await opcionesDe(v, "Participantes", "Estado de la inscripción"), ["Todas", "Activas", "Retiradas", "Trasladadas", "Finalizadas"]);
      e.igual("tipos de evidencia", await opcionesDe(v, "Evidencias", "Tipo"), ["Todos los tipos", "Fotografías", "Documentos", "Enlaces", "Productos"]);
      e.igual("estados de la evidencia", await opcionesDe(v, "Evidencias", "Estado"), ["Activas", "Retiradas"]);
    });
  },
);

funcion(
  "GP-RF-30-N02",
  "Los cinco reportes nuevos se descargan en PDF y en hoja de cálculo",
  [
    { cuenta: "marina", texto: "Descarga los cinco reportes en PDF" },
    { cuenta: "marina", texto: "Descarga los cinco reportes en hoja de cálculo" },
  ],
  async (e) => {
    const { club } = await prepararEscenario(e, "Yagual Tomalá");
    const conElClub = new Set<Nuevo["id"]>(["participantes", "evidencias", "resultados"]);

    await e.enPantalla(1, "marina", async (v) => {
      await v.abrirDelMenu("Reportes");
      for (const nuevo of NUEVOS) {
        await e.elPortalPide("GET", `/api/reportes/${nuevo.id}`, 200, async () => {
          const { nombre, contenido } = await bajar(v, nuevo, PDF);
          e.empieza(`nombre del PDF de ${nuevo.id}`, nombre, `${nuevo.id}_`);
          e.igual(`extensión del PDF de ${nuevo.id}`, nombre.slice(-4), ".pdf");
          const texto = unaLinea(await textoDelPdf(contenido));
          e.contiene(`contenido del PDF de ${nuevo.id}`, texto, nuevo.enElPdf, enTexto(hoy()), e.usuarioDe("marina"));
        });
      }
    });

    await e.enPantalla(2, "marina", async (v) => {
      for (const nuevo of NUEVOS) {
        const { nombre, contenido } = await bajar(v, nuevo, HOJA);
        e.empieza(`nombre de la hoja de ${nuevo.id}`, nombre, `${nuevo.id}_`);
        e.igual(`extensión de la hoja de ${nuevo.id}`, nombre.slice(-5), ".xlsx");
        const hojas = hojasDelXlsx(contenido);
        e.comprobar(`hojas de ${nuevo.id}`, hojas.length > 1, "varias hojas", hojas.map((hoja) => hoja.nombre));
        if (conElClub.has(nuevo.id)) {
          e.comprobar(`club en la hoja de ${nuevo.id}`, textoDeLaHoja(hojas).includes(club.nombre), true, textoDeLaHoja(hojas).includes(club.nombre));
        }
      }
    });
  },
  5,
);

funcion(
  "GP-RF-30-N03",
  "Los filtros de la barra y de cada tarjeta llegan al reporte",
  [
    { cuenta: "tomas", texto: "Descarga con una institución y los filtros de cada tarjeta" },
    { cuenta: "tomas", texto: "Descarga con un rango de fechas y un club" },
    { cuenta: "tomas", texto: "Compara los clubes planificados de Matrícula y cupos con los demás reportes" },
  ],
  async (e) => {
    const { club, planificado } = await prepararEscenario(e, "Borbor Suárez");
    const institucionId = await institucionDe(e);
    const { id: periodoId } = await periodoVigente(e);
    const { nombre: institucion = "" } = await institucionDePractica(e, 1);
    const base = [`periodoId=${periodoId}`, `institucionId=${institucionId}`];
    const registrado = async (v: Ventana, tarjeta: { id: string; titulo: string; boton: string }, ...fragmentos: string[]) => {
      const { nombre, contenido } = await bajar(v, tarjeta, HOJA);
      e.contiene(`filtros registrados de ${tarjeta.id}`, await detalleDe(e, "tomas", nombre), ...fragmentos);
      return { nombre, texto: textoDeLaHoja(hojasDelXlsx(contenido)) };
    };
    const [consolidado, instituciones, participantes, evidencias, resultados] = NUEVOS;

    await e.enPantalla(1, "tomas", async (v) => {
      await v.abrirDelMenu("Reportes");
      await v.filtrar("Período", e.ensayo.periodo);
      await v.filtrar("Institución", institucion);
      await v.campo("Club", formulario(v, "Resultados")).waitFor();
      await registrado(v, consolidado, "reporte=CONSOLIDADO", ...base);
      await registrado(v, instituciones, "reporte=INSTITUCIONES", `institucionId=${institucionId}`, "estado=ADHERIDA");
      await v.elegir(v.campo("Estado de adhesión", formulario(v, instituciones.titulo)), "Todos los estados");
      await registrado(v, instituciones, "estado=todos");
      await v.elegir(v.campo("Estado de la inscripción", formulario(v, participantes.titulo)), "Retiradas");
      await registrado(v, participantes, "reporte=PARTICIPANTES", ...base, "estado=RETIRADA");
      await registrado(v, resultados, "reporte=RESULTADOS", ...base);
    });

    await e.enPantalla(2, "tomas", async (v) => {
      await v.ir(`${RUTA}?periodo=${periodoId}&institucion=${institucionId}&desde=${hoy()}&hasta=${hoy()}`);
      await v.elegir(v.campo("Club", formulario(v, evidencias.titulo)), club.nombre);
      await v.elegir(v.campo("Tipo", formulario(v, evidencias.titulo)), "Documentos");
      await v.elegir(v.campo("Estado", formulario(v, evidencias.titulo)), "Retiradas");
      const retiradas = await registrado(v, evidencias, `clubId=${club.id}`, "tipo=DOCUMENTO", "estado=RETIRADA", `desde=${hoy()}`, `hasta=${hoy()}`);
      e.igual("evidencia retirada en la hoja", retiradas.texto.includes(`Informe ${e.ficha.id}`), true);
      await v.elegir(v.campo("Tipo", formulario(v, evidencias.titulo)), "Todos los tipos");
      await v.elegir(v.campo("Estado", formulario(v, evidencias.titulo)), "Activas");
      const activas = await registrado(v, evidencias, `clubId=${club.id}`, "tipo=todos", "estado=ACTIVA");
      e.igual("evidencias activas de la hoja", [activas.texto.includes(`Prototipo ${e.ficha.id}`), activas.texto.includes(`Informe ${e.ficha.id}`)], [true, false]);
      for (const nuevo of [participantes, resultados]) {
        await v.elegir(v.campo("Club", formulario(v, nuevo.titulo)), club.nombre);
        await registrado(v, nuevo, `clubId=${club.id}`);
      }
    });

    await e.enPantalla(3, "tomas", async (v) => {
      await v.ir(`${RUTA}?periodo=${periodoId}&institucion=${institucionId}`);
      const conPlanificado: Record<string, boolean> = {};
      for (const tarjeta of [MATRICULA, ...CON_CLUB]) {
        conPlanificado[tarjeta.id] = (await registrado(v, tarjeta, ...base)).texto.includes(planificado.nombre);
      }
      e.igual("reportes con el club planificado", conPlanificado, { matricula: true, participantes: false, evidencias: false, resultados: false });

      await v.elegir(v.campo("Estado del club", formulario(v, MATRICULA.titulo)), "Planificados");
      const planificados = await registrado(v, MATRICULA, "reporte=MATRICULA_RESUMEN", "estadoClub=PLANIFICADO");
      e.igual("clubes de la hoja de planificados", [planificados.texto.includes(planificado.nombre), planificados.texto.includes(club.nombre)], [true, false]);

      await v.elegir(v.campo("Club", formulario(v, MATRICULA.titulo)), club.nombre);
      const nomina = await registrado(v, MATRICULA, "reporte=MATRICULA_CLUB", `clubId=${club.id}`);
      e.empieza("con un club, el estado del club no se aplica", nomina.nombre, "nomina-club_");
    });
  },
  6,
);

funcion(
  "GP-RF-30-N04",
  "Consulta descarga los cinco reportes con los datos mínimos",
  [{ cuenta: "diego", texto: "Descarga los cinco reportes en hoja de cálculo" }],
  async (e) => {
    const { integrante } = await prepararEscenario(e, "Lindao Reyes");

    await e.enPantalla(1, "diego", async (v) => {
      await v.abrirDelMenu("Reportes");
      await v.muestra("nota de los datos mínimos", v.contenido.getByText("Los reportes que incluyen estudiantes muestran solo su código, sin nombres.", { exact: true }));
      for (const nuevo of NUEVOS) {
        const hojas = hojasDelXlsx((await bajar(v, nuevo, HOJA)).contenido);
        const texto = textoDeLaHoja(hojas);
        e.igual(`datos de estudiantes en ${nuevo.id}`, personalesDe(integrante).filter((dato) => texto.includes(dato)), []);
        if (nuevo.id === "evidencias") {
          const detalle = hojas.find(({ nombre }) => nombre === "Evidencias")?.filas ?? [];
          const columnas = detalle.find((fila) => fila.includes("Actividad")) ?? [];
          e.comprobar("evidencia del caso en el detalle", texto.includes(`Prototipo ${e.ficha.id}`), true, texto.includes(`Prototipo ${e.ficha.id}`));
          e.igual("columna Descripción", columnas.includes("Descripción"), false);
          e.igual("descripción o archivo de la evidencia", [DESCRIPCION_PRIVADA, "prototipo.png"].filter((dato) => texto.includes(dato)), []);
        }
      }
    });
  },
  4,
);

funcion(
  "GP-RF-30-N05",
  "El Docente solo descarga los clubes que coordina",
  [
    { cuenta: "lucia", texto: "Revisa su alcance y descarga los cinco reportes" },
    { cuenta: "lucia", texto: "Cambia en la dirección el club y la institución por otros ajenos" },
  ],
  async (e) => {
    const { club } = await prepararEscenario(e, "Pozo Villao");
    const { contenido: todos = [] } = await e.previo("marina", "GET", "/api/clubes", { consulta: { tamano: 100 } });
    const { contenido: propios = [] } = await e.previo("lucia", "GET", "/api/clubes", { consulta: { tamano: 100 } });
    const suyos = new Set(propios.map(({ nombre }) => nombre));
    const ajenos = todos.flatMap(({ nombre }) => (nombre && !suyos.has(nombre) ? [nombre] : []));
    e.exigir(ajenos.length > 0, "hay clubes que Lucía no coordina");
    const ajeno = todos.find(({ nombre }) => nombre === ajenos[0])?.id ?? 0;
    const otraInstitucion = await institucionDe(e, "oscar");

    await e.enPantalla(1, "lucia", async (v) => {
      await v.abrirDelMenu("Reportes");
      await v.muestra("nota del alcance", v.contenido.getByText("Solo verás los clubes que coordinas.", { exact: true }));
      e.igual("selectores de institución", await v.contenido.getByRole("search").getByLabel("Institución", { exact: true }).count(), 0);
      for (const nuevo of NUEVOS) {
        const texto = textoDeLaHoja(hojasDelXlsx((await bajar(v, nuevo, HOJA)).contenido));
        e.igual(`clubes ajenos en ${nuevo.id}`, ajenos.filter((nombre) => texto.includes(nombre)), []);
        if (CON_CLUB.some(({ id }) => id === nuevo.id)) {
          e.igual(`club propio en ${nuevo.id}`, texto.includes(club.nombre), true);
        }
      }
    });

    await e.enPantalla(2, "lucia", async (v) => {
      for (const { id } of CON_CLUB) {
        await e.elPortalPide("GET", `/api/reportes/${id}`, 403, () => v.ir(`${RUTA}/${id}/descarga?descargar=1&formato=PDF&club=${ajeno}`));
        await avisoEnSuTarjeta(e, v, id, SIN_PERMISO);
      }
      for (const { id } of NUEVOS) {
        await e.elPortalPide("GET", `/api/reportes/${id}`, 403, () => v.ir(`${RUTA}/${id}/descarga?descargar=1&formato=PDF&institucion=${otraInstitucion}`));
        await avisoEnSuTarjeta(e, v, id, SIN_PERMISO);
      }
    });
  },
  5,
);

funcion(
  "GP-RF-30-N06",
  "Cada aviso aparece en la tarjeta de su reporte",
  [
    { cuenta: "elena", texto: "Abre descargas con filtros que no son válidos" },
    { cuenta: "elena", texto: "Descarga con el servidor detenido" },
  ],
  async (e) => {
    const noValidos: [id: string, consulta: string][] = [
      ["consolidado", "formato=PDF&periodo=abc"],
      ["instituciones", "formato=PDF&estado=OTRO"],
      ["matricula", "formato=PDF&estadoClub=OTRO"],
      ["participantes", "formato=PDF&estado=OTRO"],
      ["evidencias", "formato=PDF&tipo=OTRO"],
      ["evidencias", "formato=PDF&estado=OTRO"],
      ["evidencias", `formato=PDF&desde=${hoy()}&hasta=2020-01-01`],
      ["resultados", "formato=OTRO"],
    ];
    e.alTerminar("Iniciar otra vez el servidor", () => e.contenedores.restablecer());

    await e.enPantalla(1, "elena", async (v) => {
      for (const [id, consulta] of noValidos) {
        await e.variante(`${id}, ${consulta}`, async () => {
          await v.ir(`${RUTA}/${id}/descarga?descargar=1&${consulta}`);
          await avisoEnSuTarjeta(e, v, id, FILTROS_NO_VALIDOS);
        });
      }
      await v.pulsar(v.enlace("Ocultar aviso", v.pagina.locator("#reporte-resultados")));
      await v.pagina.waitForURL((direccion) => !direccion.searchParams.has("aviso"));
      await v.noMuestra("aviso después de ocultarlo", v.contenido.getByText(FILTROS_NO_VALIDOS));
    });

    await e.enPantalla(2, "elena", async (v) => {
      await v.ir(RUTA);
      await formulario(v, "Resultados").waitFor();
      await e.contenedores.detener("backend");
      for (const { id } of NUEVOS) {
        await v.ir(`${RUTA}/${id}/descarga?descargar=1&formato=PDF`);
        await avisoEnSuTarjeta(e, v, id, SIN_SERVIDOR);
      }
    });
  },
  8,
);

funcion(
  "GP-RF-30-N07",
  "Las descargas y los avisos funcionan sin JavaScript",
  [{ cuenta: "lucia", texto: "Descarga los cinco reportes y provoca un aviso sin JavaScript" }],
  async (e) => {
    const { club } = await prepararEscenario(e, "Quimí Tigrero");
    const ajeno = await clubDeOtraInstitucion(e);

    await e.enPantalla(1, "lucia", async (v) => {
      const contexto = await v.pagina.context().browser()?.newContext({
        javaScriptEnabled: false,
        ignoreHTTPSErrors: true,
        locale: "es-EC",
        acceptDownloads: true,
        viewport: { width: 1280, height: 800 },
        storageState: await v.pagina.context().storageState(),
      });
      if (!contexto) {
        throw new Error("No se pudo abrir una ventana sin JavaScript.");
      }
      try {
        const pagina = await contexto.newPage();
        await pagina.goto(`${e.ensayo.portal}${RUTA}`);
        for (const nuevo of NUEVOS) {
          const suyo = pagina.getByRole("form", { name: nuevo.titulo, exact: true });
          const selector = suyo.getByLabel("Club", { exact: true });
          if (CON_CLUB.some(({ id }) => id === nuevo.id)) {
            await selector.selectOption({ label: club.nombre });
          }
          await suyo.getByText(HOJA, { exact: true }).click();
          const [descarga] = await Promise.all([pagina.waitForEvent("download"), suyo.getByRole("button", { name: nuevo.boton, exact: true }).click()]);
          e.empieza(`archivo de ${nuevo.id} sin JavaScript`, descarga.suggestedFilename(), `${nuevo.id}_`);
          e.igual(`extensión de ${nuevo.id} sin JavaScript`, descarga.suggestedFilename().slice(-5), ".xlsx");
          await descarga.delete();
        }
        await pagina.goto(`${e.ensayo.portal}${RUTA}/evidencias/descarga?formato=PDF&club=${ajeno}`);
        e.igual("aviso en su tarjeta sin JavaScript", await pagina.locator("#reporte-evidencias").getByText(SIN_PERMISO).isVisible(), true);
        e.guardarCaptura("Aviso sin JavaScript", await pagina.screenshot());
      } finally {
        await contexto.close();
      }
    });
  },
  4,
);

async function clubDeOtraInstitucion(e: Caso): Promise<number> {
  const { contenido = [] } = await e.previo("oscar", "GET", "/api/clubes", { consulta: { tamano: 1 } });
  return contenido[0]?.id ?? 0;
}

funcion(
  "GP-RF-30-N08",
  "Las nueve tarjetas son accesibles en los dos temas y caben en 360 píxeles",
  [
    { cuenta: "tomas", texto: "Revisa la página en escritorio, sin institución y con un aviso" },
    { cuenta: "lucia", texto: "Revisa la página con 360 píxeles de ancho y su lista de clubes" },
  ],
  async (e) => {
    await clubDePractica(e, "Club de robótica Práctica 01");
    const revisar = async (v: Ventana, pantalla: string) => {
      await revisarEnLosDosTemas(v, pantalla, false, async (revisada) => {
        e.igual(`infracciones graves, ${pantalla}, tema ${revisada.tema}`, infraccionesGraves(revisada), []);
        const { revisados, sinNombre } = nombresAccesibles(revisada);
        e.comprobar(`campos con nombre, ${pantalla}, tema ${revisada.tema}`, revisados > 0 && sinNombre.length === 0, "todos con nombre", sinNombre);
      });
    };
    const sobrante = (v: Ventana) =>
      v.pagina.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);

    await e.enPantalla(1, "tomas", async (v) => {
      await v.ir(`${RUTA}?reporte=evidencias&aviso=sin-permiso`);
      await formulario(v, "Certificados").waitFor();
      await revisar(v, "Reportes en escritorio");
      e.igual("desplazamiento horizontal en escritorio", await sobrante(v), 0);
    });

    await e.enPantalla(
      2,
      "lucia",
      async (v) => {
        await v.ir(`${RUTA}?reporte=matricula&aviso=filtros-invalidos`);
        await formulario(v, "Certificados").waitFor();
        await v.elegir(v.campo("Club", formulario(v, MATRICULA.titulo)), "Club de robótica Práctica 01");
        await v.campo("Estado de la inscripción", formulario(v, MATRICULA.titulo)).waitFor();
        await revisar(v, "Reportes con 360 píxeles");
        e.igual("desplazamiento horizontal con 360 píxeles", await sobrante(v), 0);
      },
      { ancho: 360, alto: 740 },
    );
  },
  4,
);
