import { caso, type Caso } from "../../apoyo/caso.ts";
import { anotarParametros, cancelarActividad, clubDePractica, crearActividad, crearClub, crearEjecutada, crearHabilitado, periodoVigente, solicitar, type Club } from "../../apoyo/datos.ts";
import { dentroDe, hoy } from "../../apoyo/fechas.ts";
import { entrar } from "../../apoyo/portal/portal.ts";
import { unaLinea, type Ventana } from "../../apoyo/portal/ventana.ts";

const INICIALES = { diasGraciaRegistro: 2, umbralAdecuado: 80, umbralMinimo: 60 };

async function crearEjecutadas(e: Caso, club: Club, desde: number, hasta: number): Promise<void> {
  for (let dias = desde; dias >= hasta; dias -= 1) {
    await crearEjecutada(e, club, e.nombre(`Sesión ejecutada hace ${dias} días`), dentroDe(-dias));
  }
}

function clubDelResumen<T extends { clubId?: number }>(clubes: T[] | undefined, club: Club): T | undefined {
  return clubes?.find(({ clubId }) => clubId === club.id);
}

caso("CU-023-EE-1-PP-1", async (e) => {
  const { id: periodoId } = await periodoVigente(e, "tomas");
  const { diasGraciaRegistro, umbralAdecuado, umbralMinimo } = await e.previo("tomas", "GET", "/api/seguimiento/parametros", {});
  e.exigir(
    diasGraciaRegistro === INICIALES.diasGraciaRegistro && umbralAdecuado === INICIALES.umbralAdecuado && umbralMinimo === INICIALES.umbralMinimo,
    "los parámetros vigentes son los iniciales",
  );
  const nombre = e.nombre("Club de ensayo CP 023-1-1");
  const club = await crearClub(e, nombre);
  await crearEjecutadas(e, club, 12, 4);
  const vencida = e.nombre("Sesión sin ejecutar 023-1-1");
  await crearActividad(e, club, vencida, { fecha: dentroDe(-13) });
  const cancelada = await crearActividad(e, club, e.nombre("Sesión cancelada 023-1-1"), { fecha: dentroDe(-14) });
  await cancelarActividad(e, cancelada.id, "Corte de energía");

  await e.enPantalla(1, "tomas", async (v) => {
    await v.abrirDelMenu("Seguimiento de actividades");
    await v.filtrar("Período", e.ensayo.periodo);
    await v.muestra("indicadores", v.pagina.getByRole("region", { name: "Indicadores del alcance" }));
    await v.muestra("tabla Seguimiento por club", v.pagina.getByRole("table", { name: "Seguimiento por club" }));
    await v.muestra("tabla Seguimiento por mes", v.pagina.getByRole("table", { name: "Seguimiento por mes" }));
  });

  const { datos } = await e.paso(2, "tomas", "GET", "/api/seguimiento/resumen", { consulta: { periodoId } });
  e.comprobar("lista instituciones", (datos.instituciones?.length ?? 0) > 0, "con datos", datos.instituciones?.length);
  e.comprobar("lista meses", (datos.meses?.length ?? 0) > 0, "con datos", datos.meses?.length);
  const delClub = clubDelResumen(datos.clubes, club)?.indicadores;
  e.igual("porcentajeCumplimiento", delClub?.porcentajeCumplimiento, 90);
  e.igual("sesiones ejecutadas y exigibles", [delClub?.ejecutadas, delClub?.exigibles], [9, 10]);
  e.igual("estado", delClub?.estado, "ADECUADO");

  await e.enPantalla(3, "tomas", async (v) => {
    await v.navegar(v.pagina.getByRole("link", { name: `Ver club ${nombre}`, exact: true }));
    const fila = v.pagina.getByRole("table", { name: "Sesiones del club" }).getByRole("row").filter({ hasText: vencida });
    await v.muestra("actividad de hace 13 días", fila);
    await v.muestra("situación vencida", fila.getByText("Vencida", { exact: true }));
    await fila.scrollIntoViewIfNeeded();
  });
});

caso("CU-023-EE-5-PP-1", async (e) => {
  const { id: periodoId } = await periodoVigente(e, "marina");
  await anotarParametros(e);
  const club = await crearClub(e, e.nombre("Club de ensayo CP 023-5-1"));
  await crearEjecutadas(e, club, 12, 8);
  await crearActividad(e, club, e.nombre("Sesión sin ejecutar 023-5-1"), { fecha: dentroDe(-13) });

  const previo = await e.paso(1, "marina", "GET", "/api/seguimiento/resumen", { consulta: { periodoId } });
  const antes = clubDelResumen(previo.datos.clubes, club)?.indicadores;
  e.igual("estado antes del cambio", [antes?.porcentajeCumplimiento, antes?.estado], [83.3, "ADECUADO"]);

  await e.enPantalla(2, "marina", async (v) => {
    await v.abrirDelMenu("Seguimiento de actividades");
    const formulario = v.pagina.getByRole("form", { name: "Parámetros del semáforo" });
    await v.escribir(v.campo("Días de gracia para registrar", formulario), "5");
    await v.escribir(v.campo("Umbral adecuado (%)", formulario), "85");
    await v.escribir(v.campo("Umbral mínimo (%)", formulario), "65");
    await e.laApiResponde("PUT", "/api/seguimiento/parametros", () => v.pulsar(v.boton("Guardar parámetros", formulario)));
    await v.aviso("Los parámetros del semáforo se guardaron y el seguimiento se recalculó.");
  });

  const despues = await e.paso(3, "marina", "GET", "/api/seguimiento/resumen", { consulta: { periodoId } });
  e.igual("estado después del cambio", clubDelResumen(despues.datos.clubes, club)?.indicadores?.estado, "EN_RIESGO");
  const { diasGraciaRegistro, umbralAdecuado, umbralMinimo } = despues.datos.parametros ?? {};
  e.igual("parámetros guardados", [diasGraciaRegistro, umbralAdecuado, umbralMinimo], [5, 85, 65]);

  const auditoria = await e.paso(4, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "PARAMETROS_SEGUIMIENTO_ACTUALIZADOS", desde: hoy(), hasta: hoy(), tamano: 100 },
  });
  e.auditoriaDelPortal(e.deEsteCaso(auditoria), "PARAMETROS_SEGUIMIENTO_ACTUALIZADOS", "marina");
});

caso("CU-023-EE-4-PP-1", async (e) => {
  const nombre = "Club de programación Práctica 01";
  const clubId = await clubDePractica(e, nombre);

  await e.enPantalla(1, "lucia", async (v) => {
    await v.ir(`/portal/seguimiento/${clubId}`);
    await v.muestra("aviso de acceso", v.contenido.getByRole("alert").filter({ hasText: "No tienes acceso" }));
    await v.noMuestra("nombre del club", v.contenido.getByText(nombre));
    await v.noMuestra("tablas del seguimiento", v.contenido.getByRole("table"));
    await v.noMuestra("porcentajes", v.contenido.getByText(/\d\s*%/));
  });

  const seguimiento = await e.paso(2, "lucia", "GET", "/api/seguimiento/clubes/{clubId}", { ruta: { clubId } });
  e.mensaje(seguimiento, "Solo puede consultar el seguimiento de los clubes que coordina.");
});

caso("CU-023-EE-2-PP-1", async (e) => {
  const cifraDelPanel = async (v: Ventana) => {
    const enlace = v.pagina.getByRole("region", { name: "Pendientes" }).getByRole("link", { name: /^Solicitudes de inscripción/ });
    await v.muestra("«Solicitudes de inscripción»", enlace);
    return Number(/(\d+)\D*$/.exec(unaLinea(await enlace.innerText()))?.[1]);
  };
  const v = await e.ventana("elena", { sesionNueva: true });
  await entrar(v, e.usuarioDe("elena"), e.claveDe("elena"));
  await v.pagina.waitForURL((direccion) => direccion.pathname === "/portal");
  const antes = await cifraDelPanel(v);
  const club = await crearClub(e, e.nombre("Club de ensayo CP 023-2-1"));
  const estudiante = await crearHabilitado(e, "Patricio", "Carpio Iturralde");
  await solicitar(e, "lucia", estudiante, club);

  await e.enPantalla(1, "elena", async () => {
    await v.pulsar(v.boton("Salir"));
    await v.pagina.waitForURL((direccion) => direccion.pathname === "/login");
    await entrar(v, e.usuarioDe("elena"), e.claveDe("elena"));
    await v.pagina.waitForURL((direccion) => direccion.pathname === "/portal");
    e.igual("página que se abre", await v.enlace("Panel principal", v.menu).getAttribute("aria-current"), "page");
    for (const seccion of ["Pendientes", "Actividad del período", "Indicadores", "Seguimiento de clubes"]) {
      await v.muestra(`«${seccion}»`, v.contenido.getByRole("heading", { name: seccion, exact: true }));
    }
    e.igual("«Solicitudes de inscripción»", await cifraDelPanel(v), antes + 1);
  });

  const { datos } = await e.paso(2, "elena", "GET", "/api/panel/resumen", {});
  e.igual("institucionNombre", datos.institucionNombre, "Unidad Educativa Fiscal de Práctica 01");
  e.igual("usuariosActivos", datos.indicadores?.usuariosActivos ?? null, null);
  e.igual("solicitudes por resolver", datos.pendientes?.solicitudesInscripcionPorResolver, antes + 1);

  await e.enPantalla(3, "elena", async () => {
    await v.pulsar(v.pagina.getByRole("region", { name: "Pendientes" }).getByRole("link", { name: /^Solicitudes de inscripción/ }));
    await v.pagina.waitForURL((direccion) => direccion.pathname === "/portal/solicitudes");
    await v.muestra("solicitud de Patricio Carpio Iturralde", v.fila(estudiante.apellidos, estudiante.nombres));
  });
});
