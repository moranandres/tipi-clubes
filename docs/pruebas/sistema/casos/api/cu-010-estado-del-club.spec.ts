import { caso, type Caso } from "../../apoyo/caso.ts";
import { cambiarEstadoDeClub, crearActividad, crearClub, crearCurso, crearIntegrante, crearIntegrantes, crearProyecto, pedirRetiro } from "../../apoyo/datos.ts";
import { ayer, enTexto, fechaDe, hoy } from "../../apoyo/fechas.ts";

const CIERRE = { estado: "CERRADO", motivo: "Reparación de la sala" } as const;

async function cierreRechazado(e: Caso, id: number, ...mensajes: string[]): Promise<void> {
  const cierre = await e.paso(1, "elena", "PATCH", "/api/clubes/{id}/estado", { ruta: { id }, cuerpo: CIERRE });
  e.comprobar("mensaje", mensajes.includes(cierre.problema.detail ?? ""), mensajes[0], cierre.problema.detail);
  const { datos } = await e.paso(2, "elena", "GET", "/api/clubes/{id}", { ruta: { id } });
  e.igual("estado", datos.estado, "ACTIVO");
}

caso("CU-010-EE-1-PP-1", async (e) => {
  const { id } = await crearClub(e, e.nombre("Club de ensayo CP 010-1-1"), { estado: "PLANIFICADO" });

  const activacion = await e.paso(1, "elena", "PATCH", "/api/clubes/{id}/estado", { ruta: { id }, cuerpo: { estado: "ACTIVO" } });
  e.igual("estado", activacion.datos.estado, "ACTIVO");

  const { datos: historial } = await e.paso(2, "elena", "GET", "/api/clubes/{id}/historial-estado", { ruta: { id } });
  const ultimo = historial.toSorted((uno, otro) => (otro.id ?? 0) - (uno.id ?? 0))[0];
  e.igual("último cambio", [ultimo?.estadoAnterior, ultimo?.estadoNuevo], ["PLANIFICADO", "ACTIVO"]);
  e.igual("fecha del cambio", fechaDe(new Date(ultimo?.fecha ?? 0)), hoy());
  e.contiene("persona del cambio", ultimo?.registradoPorNombre, "Elena", "Cárdenas");

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "CLUB_ESTADO_CAMBIADO", entidadId: id },
  });
  e.auditoria(auditoria, "CLUB_ESTADO_CAMBIADO", "elena");
});

caso("CU-010-EE-2-PP-1", async (e) => {
  const { id } = await crearClub(e, e.nombre("Club de ensayo CP 010-2-1"));
  const previos = await e.previo("elena", "GET", "/api/clubes/{id}/historial-estado", { ruta: { id } });

  const cambio = await e.paso(1, "elena", "PATCH", "/api/clubes/{id}/estado", { ruta: { id }, cuerpo: { estado: "PLANIFICADO" } });
  e.mensaje(cambio, "Transición de estado no permitida: ACTIVO -> PLANIFICADO.");

  const historial = await e.paso(2, "elena", "GET", "/api/clubes/{id}/historial-estado", { ruta: { id } });
  e.igual("historial de estados", historial.datos, previos);
  const { datos } = await e.consultar("elena", "GET", "/api/clubes/{id}", { ruta: { id } });
  e.igual("estado", datos.estado, "ACTIVO");
});

caso("CU-010-EE-2-PP-2", async (e) => {
  const { id } = await crearClub(e, e.nombre("Club de ensayo CP 010-2-2"));
  const previos = await e.previo("elena", "GET", "/api/clubes/{id}/historial-estado", { ruta: { id } });

  const cambio = await e.paso(1, "elena", "PATCH", "/api/clubes/{id}/estado", { ruta: { id }, cuerpo: { estado: "ACTIVO" } });
  e.mensaje(cambio, "El club ya se encuentra en el estado indicado.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/clubes/{id}", { ruta: { id } });
  e.igual("estado", datos.estado, "ACTIVO");
  const historial = await e.consultar("elena", "GET", "/api/clubes/{id}/historial-estado", { ruta: { id } });
  e.igual("historial de estados", historial.datos, previos);
});

caso("CU-010-EE-3-PP-2", async (e) => {
  const { id } = await crearClub(e, e.nombre("Club de ensayo CP 010-3-2"));

  const cierre = await e.paso(1, "elena", "PATCH", "/api/clubes/{id}/estado", {
    ruta: { id },
    cuerpo: { estado: "CERRADO", motivo: "   " },
  });
  e.mensaje(cierre, "Debe indicar el motivo del cambio de estado.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/clubes/{id}", { ruta: { id } });
  e.igual("estado", datos.estado, "ACTIVO");
});

caso("CU-010-EE-5-PP-1", async (e) => {
  const { id } = await crearClub(e, e.nombre("Club de ensayo CP 010-5-1"));
  await cambiarEstadoDeClub(e, id, "CERRADO", "Cierre de ensayo");

  const reapertura = await e.paso(1, "elena", "PATCH", "/api/clubes/{id}/estado", {
    ruta: { id },
    cuerpo: { estado: "ACTIVO", motivo: "Volver a trabajar en el club" },
  });
  e.mensaje(reapertura, "Solo un administrador puede reabrir un club cerrado.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/clubes/{id}", { ruta: { id } });
  e.igual("estado", datos.estado, "CERRADO");
});

caso("CU-010-EE-3-PP-1", async (e) => {
  const { id } = await crearClub(e, e.nombre("Club de ensayo CP 010-3-1"));
  const previos = await e.previo("elena", "GET", "/api/clubes/{id}/historial-estado", { ruta: { id } });

  const suspension = await e.paso(1, "elena", "PATCH", "/api/clubes/{id}/estado", {
    ruta: { id },
    cuerpo: { estado: "SUSPENDIDO", motivo: "" },
  });
  e.mensaje(suspension, "Debe indicar el motivo del cambio de estado.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/clubes/{id}", { ruta: { id } });
  e.igual("estado", datos.estado, "ACTIVO");
  const historial = await e.consultar("elena", "GET", "/api/clubes/{id}/historial-estado", { ruta: { id } });
  e.igual("historial de estados", historial.datos, previos);
});

caso("CU-010-EE-4-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 010-4-1"));
  const ruta = { id: club.id };
  const integrantes = await crearIntegrantes(e, club, [
    ["Nahuel", "Heredia Játiva"],
    ["Odalys", "Noboa Nieto"],
    ["Patricio", "Espinel Rosero"],
    ["Quetzal", "Jaramillo Viteri"],
    ["Rafaela", "Palma Cañarte"],
    ["Saulo", "Ubilla Falcones"],
    ["Tamia", "Andrade Izurieta"],
    ["Ulises", "Figueroa Merchán"],
  ]);
  const [nahuel] = integrantes;
  const retiro = await pedirRetiro(e, "lucia", nahuel!, "Cambio de horario familiar");

  const anteriores = await e.previo("elena", "GET", "/api/clubes/{id}/historial-estado", { ruta });

  const previa = await e.paso(1, "elena", "GET", "/api/clubes/{id}/cierre", { ruta });
  e.igual("puede cerrarse", previa.datos.puedeCerrar, true);
  for (const aviso of [
    "8 integrantes activos pasarán a FINALIZADA; su historial se conserva.",
    "1 solicitud de retiro pendiente se cancelará automáticamente.",
  ]) {
    e.comprobar("aviso de la vista previa", previa.datos.avisos?.includes(aviso) === true, aviso, previa.datos.avisos);
  }

  const cierre = await e.paso(2, "elena", "PATCH", "/api/clubes/{id}/estado", { ruta, cuerpo: CIERRE });
  e.igual("estado", cierre.datos.estado, "CERRADO");

  const inscripciones = await e.paso(3, "elena", "GET", "/api/inscripciones", { consulta: { clubId: club.id, tamano: 100 } });
  e.igual(
    "inscripciones del club",
    inscripciones.datos.contenido?.map(({ id, estado }) => `${id} ${estado}`).toSorted(),
    integrantes.map(({ inscripcionId }) => `${inscripcionId} FINALIZADA`).toSorted(),
  );

  const retiros = await e.paso(4, "elena", "GET", "/api/solicitudes-retiro", { consulta: { inscripcionId: nahuel!.inscripcionId } });
  e.igual("solicitudes de retiro", retiros.datos.contenido?.map(({ id, estado }) => [id, estado]), [[retiro, "CANCELADA"]]);

  const { datos: historial } = await e.paso(5, "elena", "GET", "/api/clubes/{id}/historial-estado", { ruta });
  const nuevos = historial.filter(({ id }) => !anteriores.some((anterior) => anterior.id === id));
  const [ultimo] = nuevos;
  e.igual("último cambio", [ultimo?.estadoAnterior, ultimo?.estadoNuevo, ultimo?.motivo], ["ACTIVO", "CERRADO", CIERRE.motivo]);
  e.igual("cambios nuevos y total", [nuevos.length, historial.length], [1, anteriores.length + 1]);

  const cerrado = await e.consultar("elena", "GET", "/api/clubes/{id}", { ruta });
  e.igual("integrantes activos", cerrado.datos.integrantesActivos, 0);
});

caso("CU-010-EE-4-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 010-4-2"));
  const planificado = await crearCurso(e, club, e.nombre("Curso de ensayo CP 010-4-2 A"), { horario: null, estado: "PLANIFICADO" });
  const enCurso = await crearCurso(e, club, e.nombre("Curso de ensayo CP 010-4-2 B"));
  const cursos = [`«${planificado.nombre}» (PLANIFICADO)`, `«${enCurso.nombre}» (EN_CURSO)`];
  const mensaje = (lista: string[]) =>
    `El club tiene cursos planificados o en curso: ${lista.join(", ")}. Finalícelos o cancélelos antes de cerrar el club.`;

  await cierreRechazado(e, club.id, mensaje(cursos), mensaje(cursos.toReversed()));
  for (const { id, estado } of [
    { id: planificado.id, estado: "PLANIFICADO" },
    { id: enCurso.id, estado: "EN_CURSO" },
  ]) {
    const { datos } = await e.consultar("elena", "GET", "/api/cursos/{id}", { ruta: { id } });
    e.igual("estado del curso", datos.estado, estado);
  }
});

caso("CU-010-EE-4-PP-3", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 010-4-3"));
  const actividad = await crearActividad(e, club, e.nombre("Sesión de ensayo CP 010-4-3"), { fecha: ayer() });

  await cierreRechazado(
    e,
    club.id,
    `El club tiene actividades de hoy o de fechas pasadas sin registrar (1): «${actividad.tema}» (${enTexto(ayer())}). Registre su ejecución o cancélelas antes de cerrar el club.`,
  );
  const { datos } = await e.consultar("elena", "GET", "/api/actividades/{id}", { ruta: { id: actividad.id } });
  e.igual("estado de la actividad", datos.estado, actividad.estado);
});

caso("CU-010-EE-4-PP-4", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 010-4-4"));
  const integrante = await crearIntegrante(e, club, "Ulises", "Intriago Oleas");
  const titulo = e.nombre("Proyecto de ensayo CP 010-4-4");
  const id = await crearProyecto(e, club, titulo, [integrante]);

  await cierreRechazado(
    e,
    club.id,
    `El club tiene proyectos en desarrollo (1): «${titulo}». Finalícelos o cancélelos antes de cerrar el club.`,
  );
  const { datos } = await e.consultar("elena", "GET", "/api/proyectos/{id}", { ruta: { id } });
  e.igual("estado del proyecto", datos.estado, "EN_DESARROLLO");
});
