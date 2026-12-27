import { caso, type Caso } from "../../apoyo/caso.ts";
import {
  clubDePractica,
  crearClub,
  crearCurso,
  crearEstudiante,
  crearHabilitado,
  crearIntegrante,
  docenteDe,
  solicitar,
  type Club,
  type Curso,
  type Estudiante,
} from "../../apoyo/datos.ts";

function registrar(e: Caso, quien: "lucia" | "ismael", estudiante: Estudiante, club: Pick<Club, "id">, curso?: Curso) {
  return e.paso(1, quien, "POST", "/api/solicitudes-inscripcion", {
    cuerpo: {
      estudianteId: estudiante.id,
      clubId: club.id,
      ...(curso ? { cursoId: curso.id } : {}),
      nivel: "PRINCIPIANTE",
      motivacion: "Quiere aprender a programar robots",
    },
  });
}

caso("CU-014-EE-1-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 014-1-1"));
  const curso = await crearCurso(e, club, e.nombre("Curso de ensayo CP 014-1-1"));
  const estudiante = await crearHabilitado(e, "Fausto", "Muñoz Echeverría");

  const solicitud = await registrar(e, "lucia", estudiante, club, curso);
  const id = e.creado(solicitud, "/api/solicitudes-inscripcion");
  e.igual("estado", solicitud.datos.estado, "PENDIENTE");
  e.igual("advertencias", solicitud.datos.advertencias, []);
  e.igual("curso pedido", solicitud.datos.cursoId, curso.id);

  const { datos } = await e.paso(2, "lucia", "GET", "/api/clubes/{id}", { ruta: { id: club.id } });
  e.igual("integrantes", datos.integrantesActivos, 0);

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "SOLICITUD_INSCRIPCION_CREADA", entidadId: id },
  });
  e.auditoria(auditoria, "SOLICITUD_INSCRIPCION_CREADA", "lucia");
});

caso("CU-014-EE-2-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 014-2-1"));
  const estudiante = await crearHabilitado(e, "Carlota", "Coronel Montalvo");
  const existente = await solicitar(e, "lucia", estudiante, club);

  const repetida = await registrar(e, "lucia", estudiante, club);
  e.mensaje(repetida, "El estudiante ya tiene una solicitud pendiente o en revisión para este club.");

  const { datos } = await e.paso(2, "lucia", "GET", "/api/solicitudes-inscripcion", { consulta: { estudianteId: estudiante.id } });
  e.igual("solicitudes", datos.contenido?.map(({ id, estado }) => [id, estado]), [[existente, "PENDIENTE"]]);
});

caso("CU-014-EE-3-PP-1", async (e) => {
  const estudiante = await crearHabilitado(e, "Maitena", "Naula Izurieta");
  const id = await clubDePractica(e, "Club de programación Práctica 01");

  const solicitud = await registrar(e, "lucia", estudiante, { id });
  e.mensaje(solicitud, "Solo puede registrar solicitudes para los clubes que coordina.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/solicitudes-inscripcion", { consulta: { estudianteId: estudiante.id } });
  e.igual("solicitudes", datos.totalElementos, 0);
});

caso("CU-014-EE-4-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 014-4-1"), { docenteId: await docenteDe(e, "ismael") });
  const estudiante = await crearEstudiante(e, "Eliana", "Solórzano Proaño");

  const solicitud = await registrar(e, "ismael", estudiante, club);
  const id = e.creado(solicitud, "/api/solicitudes-inscripcion");
  e.igual("advertencias", solicitud.datos.advertencias, [
    "El estudiante aún no tiene la autorización de participación otorgada; sin ella la solicitud no podrá aprobarse.",
  ]);

  const { datos } = await e.paso(2, "ismael", "GET", "/api/solicitudes-inscripcion/{id}", { ruta: { id } });
  e.igual("estado", datos.estado, "PENDIENTE");
});

caso("CU-014-EE-4-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 014-4-2"), { cupoMaximo: 1 });
  await crearIntegrante(e, club, "Bruno", "Wong Cobo");
  const estudiante = await crearHabilitado(e, "Carlota", "Carpio Flores");

  const solicitud = await registrar(e, "lucia", estudiante, club);
  const id = e.creado(solicitud, "/api/solicitudes-inscripcion");
  e.igual("advertencias", solicitud.datos.advertencias, ["El club no tiene cupos disponibles en este momento."]);

  const { datos } = await e.paso(2, "lucia", "GET", "/api/clubes/{id}", { ruta: { id: club.id } });
  e.igual("integrantes", datos.integrantesActivos, 1);
  const guardada = await e.consultar("lucia", "GET", "/api/solicitudes-inscripcion/{id}", { ruta: { id } });
  e.igual("estado de la solicitud", guardada.datos.estado, "PENDIENTE");
});

caso("CU-014-EE-4-PP-3", async (e) => {
  const clubA = await crearClub(e, e.nombre("Club de ensayo CP 014-4-3 A"));
  const cursoA = await crearCurso(e, clubA, e.nombre("Curso de ensayo CP 014-4-3 A"));
  const clubB = await crearClub(e, e.nombre("Club de ensayo CP 014-4-3 B"));
  const cursoB = await crearCurso(e, clubB, e.nombre("Curso de ensayo CP 014-4-3 B"), {
    horario: { diaSemana: 1, horaInicio: "08:30", horaFin: "09:30", tipoSesion: "PRESENCIAL" },
  });
  const estudiante = await crearIntegrante(e, clubA, "Tamia", "Carpio Narváez", cursoA);

  const solicitud = await registrar(e, "lucia", estudiante, clubB, cursoB);
  const id = e.creado(solicitud, "/api/solicitudes-inscripcion");
  e.igual("cantidad de advertencias", solicitud.datos.advertencias?.length, 1);
  const advertencia = solicitud.datos.advertencias?.[0];
  e.empieza("advertencia", advertencia, "El horario del curso se cruza con el curso ");
  e.contiene("advertencia", advertencia, cursoA.nombre);
  e.igual("final de la advertencia", advertencia?.endsWith(" en el que el estudiante ya está inscrito."), true);

  const { datos } = await e.paso(2, "lucia", "GET", "/api/solicitudes-inscripcion/{id}", { ruta: { id } });
  e.igual("estado", datos.estado, "PENDIENTE");
  const inscripciones = await e.consultar("lucia", "GET", "/api/inscripciones", { consulta: { estudianteId: estudiante.id } });
  e.igual("inscripciones", inscripciones.datos.contenido?.map((inscripcion) => [inscripcion.clubId, inscripcion.estado]), [[clubA.id, "ACTIVA"]]);
});
