import { caso } from "../../apoyo/caso.ts";
import { crearClub, crearCurso, crearHabilitado, crearIntegrantes, solicitar, tomarEnRevision } from "../../apoyo/datos.ts";
import { hoy } from "../../apoyo/fechas.ts";

caso("CU-015-EE-1-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 015-1-1"));
  const curso = await crearCurso(e, club, e.nombre("Curso de ensayo CP 015-1-1"));
  await crearIntegrantes(e, club, [
    ["Leandro", "Heredia Viteri"],
    ["Maitena", "Noboa Cañarte"],
    ["Nahuel", "Espinel Falcones"],
    ["Odalys", "Jaramillo Izurieta"],
    ["Patricio", "Palma Merchán"],
    ["Quetzal", "Ubilla Pazmiño"],
    ["Rafaela", "Andrade Segarra"],
    ["Saulo", "Figueroa Vallejo"],
    ["Tamia", "Lara Cobo"],
    ["Ulises", "Coronel Flores"],
    ["Violeta", "Hidalgo Iturralde"],
    ["Wilmer", "Naula Montalvo"],
  ]);
  const previo = await e.previo("elena", "GET", "/api/clubes/{id}", { ruta: { id: club.id } });
  e.exigir(previo.integrantesActivos === 12, "el club tiene 12 integrantes");
  const estudiante = await crearHabilitado(e, "Ximena", "Solórzano Proaño");
  const id = await solicitar(e, "lucia", estudiante, club, { cursoId: curso.id });

  const revision = await e.paso(1, "elena", "PATCH", "/api/solicitudes-inscripcion/{id}/revision", { ruta: { id } });
  e.igual("estado", revision.datos.estado, "EN_REVISION");

  const { datos: verificacion } = await e.paso(2, "elena", "GET", "/api/solicitudes-inscripcion/{id}/verificacion", {
    ruta: { id },
    consulta: { cursoId: curso.id, nivelAsignado: "PRINCIPIANTE" },
  });
  e.igual("aprobable", verificacion.aprobable, true);
  e.igual(
    "control del cupo del club",
    verificacion.controles?.filter(({ detalle }) => detalle === "Quedan 13 de 25 cupos.").map(({ cumple }) => cumple),
    [true],
  );

  const aprobacion = await e.paso(3, "elena", "PATCH", "/api/solicitudes-inscripcion/{id}/aprobacion", {
    ruta: { id },
    cuerpo: { nivelAsignado: "PRINCIPIANTE", cursoId: curso.id },
  });
  e.igual("estado", aprobacion.datos.estado, "APROBADA");

  const { datos } = await e.paso(4, "elena", "GET", "/api/clubes/{id}", { ruta: { id: club.id } });
  e.igual("integrantes", datos.integrantesActivos, 13);

  const auditoria = await e.paso(5, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "SOLICITUD_INSCRIPCION_APROBADA", entidadId: id, desde: hoy(), hasta: hoy() },
  });
  e.auditoria(auditoria, "SOLICITUD_INSCRIPCION_APROBADA", "elena");

  const inscripciones = await e.consultar("elena", "GET", "/api/inscripciones", { consulta: { estudianteId: estudiante.id } });
  e.igual(
    "inscripción en el club y el curso",
    inscripciones.datos.contenido?.map((inscripcion) => [
      inscripcion.clubId,
      inscripcion.estado,
      inscripcion.fechaIngreso,
      inscripcion.cursos?.map(({ cursoId }) => cursoId),
    ]),
    [[club.id, "ACTIVA", hoy(), [curso.id]]],
  );
});

caso("CU-015-EE-3-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 015-3-1"));
  const estudiante = await crearHabilitado(e, "Celeste", "Tigrero Urgilés");
  const id = await solicitar(e, "elena", estudiante, club);
  await tomarEnRevision(e, "marina", id);

  const aprobacion = await e.paso(1, "elena", "PATCH", "/api/solicitudes-inscripcion/{id}/aprobacion", {
    ruta: { id },
    cuerpo: { nivelAsignado: "PRINCIPIANTE" },
  });
  e.mensaje(aprobacion, "Quien registró la solicitud no puede aprobarla ni rechazarla.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/solicitudes-inscripcion/{id}", { ruta: { id } });
  e.igual("estado", datos.estado, "EN_REVISION");
  const inscripciones = await e.consultar("elena", "GET", "/api/inscripciones", { consulta: { estudianteId: estudiante.id } });
  e.igual("inscripciones", inscripciones.datos.totalElementos, 0);
});

caso("CU-015-EE-3-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 015-3-2"));
  const id = await solicitar(e, "elena", await crearHabilitado(e, "Zoe", "Yépez Hurtado"), club);

  const revision = await e.paso(1, "elena", "PATCH", "/api/solicitudes-inscripcion/{id}/revision", { ruta: { id } });
  e.mensaje(revision, "Quien registró la solicitud no puede tomarla en revisión.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/solicitudes-inscripcion/{id}", { ruta: { id } });
  e.igual("estado", datos.estado, "PENDIENTE");
});

caso("CU-015-EE-4-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 015-4-1"));
  const curso = await crearCurso(e, club, e.nombre("Curso de ensayo CP 015-4-1"), { nivel: "INTERMEDIO" });
  const estudiante = await crearHabilitado(e, "Rafaela", "Delgado Proaño");
  const id = await solicitar(e, "lucia", estudiante, club, {
    cursoId: curso.id,
    nivel: "INTERMEDIO",
    conocimientos: "Usa bloques básicos",
  });
  await tomarEnRevision(e, "elena", id);
  const motivo = "Todavía no tiene los conocimientos que pide el curso";

  const { datos: rechazo } = await e.paso(1, "elena", "PATCH", "/api/solicitudes-inscripcion/{id}/rechazo", {
    ruta: { id },
    cuerpo: { motivo },
  });
  e.igual("estado", rechazo.estado, "RECHAZADA");
  e.igual("motivo", rechazo.observacionResolucion, motivo);
  e.contiene("persona que resolvió", rechazo.resueltoPorNombre, "Elena", "Cárdenas");

  const { datos } = await e.paso(2, "elena", "GET", "/api/inscripciones", { consulta: { estudianteId: estudiante.id } });
  e.igual("inscripciones", datos.totalElementos, 0);

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "SOLICITUD_INSCRIPCION_RECHAZADA", entidadId: id },
  });
  e.auditoria(auditoria, "SOLICITUD_INSCRIPCION_RECHAZADA", "elena");
});
