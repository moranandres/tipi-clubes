import type { Esquemas } from "../../apoyo/api.ts";
import { caso, type Caso } from "../../apoyo/caso.ts";
import { crearClub, crearCurso, crearHabilitado, crearIntegrantes, solicitar, tomarEnRevision, type Club, type Estudiante } from "../../apoyo/datos.ts";
import { hoy } from "../../apoyo/fechas.ts";

async function enRevision(e: Caso, club: Club, nombres: string, apellidos: string): Promise<{ id: number; estudiante: Estudiante }> {
  const estudiante = await crearHabilitado(e, nombres, apellidos);
  const id = await solicitar(e, "lucia", estudiante, club);
  await tomarEnRevision(e, "elena", id);
  return { id, estudiante };
}

function aprobar(e: Caso, paso: number, quien: "elena" | "marina", id: number, cambios: Partial<Esquemas["SolicitudAprobarRequest"]> = {}) {
  return e.paso(paso, quien, "PATCH", "/api/solicitudes-inscripcion/{id}/aprobacion", {
    ruta: { id },
    cuerpo: { nivelAsignado: "PRINCIPIANTE", ...cambios },
  });
}

async function integrantesYCupo(e: Caso, paso: number, quien: "elena" | "marina", club: Club, integrantes: number, cupo: number): Promise<void> {
  const { datos } = await e.paso(paso, quien, "GET", "/api/clubes/{id}", { ruta: { id: club.id } });
  e.igual("integrantes y cupo", [datos.integrantesActivos, datos.cupoMaximo], [integrantes, cupo]);
}

async function sigueEnRevision(e: Caso, id: number, estudiante: Estudiante): Promise<void> {
  const { datos } = await e.consultar("elena", "GET", "/api/solicitudes-inscripcion/{id}", { ruta: { id } });
  e.igual("estado de la solicitud", datos.estado, "EN_REVISION");
  const inscripciones = await e.consultar("elena", "GET", "/api/inscripciones", { consulta: { estudianteId: estudiante.id } });
  e.igual("inscripciones", inscripciones.datos.totalElementos, 0);
}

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

caso("CU-015-EE-1-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 015-1-2"), { cupoMaximo: 2 });
  await crearIntegrantes(e, club, [["Dilan", "Noboa Granja"]]);
  const { id } = await enRevision(e, club, "Eliana", "Espinel Játiva");

  const aprobacion = await aprobar(e, 1, "elena", id);
  e.igual("estado", aprobacion.datos.estado, "APROBADA");
  await integrantesYCupo(e, 2, "elena", club, 2, 2);
});

caso("CU-015-EE-2-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 015-2-1"), { cupoMaximo: 7 });
  await crearIntegrantes(e, club, [
    ["Saulo", "Intriago Dávila"],
    ["Tamia", "Ochoa Garzón"],
    ["Ulises", "Tigrero Jácome"],
    ["Violeta", "Zurita Narváez"],
    ["Wilmer", "Erazo Quinde"],
    ["Ximena", "Jurado Tobar"],
  ]);
  const solicitudA = await enRevision(e, club, "Yadira", "Barzola Zavala");
  const solicitudB = await enRevision(e, club, "Zoe", "Galarza Cobo");

  await aprobar(e, 1, "marina", solicitudA.id);
  e.mensaje(await aprobar(e, 2, "elena", solicitudB.id), "El club alcanzó su cupo máximo de 7 integrantes.");
  await integrantesYCupo(e, 3, "elena", club, 7, 7);

  const { datos } = await e.paso(4, "elena", "GET", "/api/solicitudes-inscripcion/{id}", { ruta: { id: solicitudB.id } });
  e.igual("estado", datos.estado, "EN_REVISION");
  await sigueEnRevision(e, solicitudB.id, solicitudB.estudiante);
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

caso("CU-015-EE-5-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 015-5-1"), { cupoMaximo: 7 });
  await crearIntegrantes(e, club, [
    ["Jeremías", "Icaza Burneo"],
    ["Kiara", "Abad Estrella"],
    ["Leandro", "Freire Herdoíza"],
    ["Maitena", "Loor Landívar"],
    ["Nahuel", "Quimí Oleas"],
    ["Odalys", "Valarezo Santana"],
    ["Patricio", "Balseca Aguayo"],
  ]);
  const { id, estudiante } = await enRevision(e, club, "Quetzal", "Guaranda Dávila");

  const aprobacion = await aprobar(e, 1, "marina", id, {
    autorizarSobrecupo: true,
    observacion: "La estudiante llevará su propia computadora",
  });
  e.igual("estado", aprobacion.datos.estado, "APROBADA");
  await integrantesYCupo(e, 2, "marina", club, 8, 7);

  const { datos } = await e.paso(3, "marina", "GET", "/api/inscripciones", { consulta: { estudianteId: estudiante.id } });
  e.igual(
    "inscripciones",
    datos.contenido?.map((inscripcion) => [inscripcion.clubId, inscripcion.estado, inscripcion.sobrecupoAutorizado]),
    [[club.id, "ACTIVA", true]],
  );
});

caso("CU-015-EE-5-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 015-5-2"), { cupoMaximo: 1 });
  await crearIntegrantes(e, club, [["Bastián", "Abad Merchán"]]);
  const { id, estudiante } = await enRevision(e, club, "Celeste", "Freire Pazmiño");

  const aprobacion = await aprobar(e, 1, "elena", id, {
    autorizarSobrecupo: true,
    observacion: "El estudiante llevará su propia computadora",
  });
  e.mensaje(aprobacion, "Solo un administrador puede autorizar un sobrecupo.");
  await integrantesYCupo(e, 2, "elena", club, 1, 1);
  await sigueEnRevision(e, id, estudiante);
});

caso("CU-015-EE-5-PP-3", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 015-5-3"), { cupoMaximo: 1 });
  await crearIntegrantes(e, club, [["Yadira", "Espinel Viteri"]]);
  const { id, estudiante } = await enRevision(e, club, "Zoe", "Jaramillo Cañarte");

  const aprobacion = await aprobar(e, 1, "marina", id, { autorizarSobrecupo: true, observacion: "" });
  e.mensaje(aprobacion, "Debe justificar en la observación la autorización del sobrecupo.");
  await integrantesYCupo(e, 2, "marina", club, 1, 1);
  await sigueEnRevision(e, id, estudiante);
});
