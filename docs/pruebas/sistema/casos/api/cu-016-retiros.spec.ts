import { caso } from "../../apoyo/caso.ts";
import { crearClub, crearCurso, crearIntegrante, crearIntegrantes, pedirRetiro } from "../../apoyo/datos.ts";
import { hoy } from "../../apoyo/fechas.ts";

const MOTIVO = "Cambio de domicilio de la familia";

caso("CU-016-EE-1-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 016-1-1"));
  const curso = await crearCurso(e, club, e.nombre("Curso de ensayo CP 016-1-1"));
  const quetzal = await crearIntegrante(e, club, "Quetzal", "Jaramillo Flores", curso);
  await crearIntegrantes(e, club, [
    ["Rafaela", "Palma Iturralde"],
    ["Saulo", "Ubilla Montalvo"],
    ["Tamia", "Andrade Proaño"],
    ["Ulises", "Figueroa Terán"],
    ["Violeta", "Lara Bermeo"],
    ["Wilmer", "Coronel Echeverría"],
    ["Ximena", "Hidalgo Hurtado"],
    ["Yadira", "Naula Lozano"],
    ["Zoe", "Solórzano Ordóñez"],
    ["Anahí", "Yépez Robalino"],
    ["Bruno", "Delgado Urgilés"],
    ["Carlota", "Icaza Arteaga"],
  ]);

  const solicitud = await e.paso(1, "lucia", "POST", "/api/solicitudes-retiro", {
    cuerpo: { inscripcionId: quetzal.inscripcionId, motivo: MOTIVO },
  });
  const id = e.creado(solicitud, "/api/solicitudes-retiro");
  e.igual("avisos", solicitud.datos.avisos, [
    `Al aprobarse el retiro también se cerrarán sus inscripciones en 1 curso del club: «${curso.nombre}».`,
  ]);

  const efectos = await e.paso(2, "elena", "GET", "/api/solicitudes-retiro/{id}/efectos", { ruta: { id } });
  e.igual("aprobable", efectos.datos.aprobable, true);

  const aprobacion = await e.paso(3, "elena", "PATCH", "/api/solicitudes-retiro/{id}/aprobacion", { ruta: { id }, cuerpo: {} });
  e.igual("avisos", aprobacion.datos.avisos, [
    `Se liberó un cupo en el club «${club.nombre}» (disponibles: 13 de 25).`,
    `Se liberó un cupo en el curso «${curso.nombre}» (disponibles: 15 de 15).`,
  ]);

  const inscripciones = await e.paso(4, "elena", "GET", "/api/inscripciones", { consulta: { estudianteId: quetzal.id } });
  const [inscripcion] = inscripciones.datos.contenido ?? [];
  e.igual("inscripción en el club", [inscripcion?.id, inscripcion?.estado, inscripcion?.fechaRetiro], [quetzal.inscripcionId, "RETIRADA", hoy()]);
  e.igual(
    "inscripción en el curso",
    inscripcion?.cursos?.map(({ cursoId, estado, fechaFin }) => [cursoId, estado, fechaFin]),
    [[curso.id, "RETIRADA", hoy()]],
  );

  const auditoria = await e.paso(5, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "SOLICITUD_RETIRO_APROBADA", entidadId: id },
  });
  e.auditoria(auditoria, "SOLICITUD_RETIRO_APROBADA", "elena");

  const { datos } = await e.consultar("elena", "GET", "/api/clubes/{id}", { ruta: { id: club.id } });
  e.igual("integrantes", datos.integrantesActivos, 12);
});

caso("CU-016-EE-2-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 016-2-1"));
  const integrante = await crearIntegrante(e, club, "Itzel", "Palma Quinde");
  const existente = await pedirRetiro(e, "lucia", integrante);
  const { inscripcionId } = integrante;

  const repetida = await e.paso(1, "lucia", "POST", "/api/solicitudes-retiro", { cuerpo: { inscripcionId, motivo: MOTIVO } });
  e.mensaje(repetida, "Ya existe una solicitud de retiro pendiente para esta inscripción.");

  const { datos } = await e.paso(2, "lucia", "GET", "/api/solicitudes-retiro", { consulta: { inscripcionId } });
  e.igual("solicitudes de retiro", datos.contenido?.map(({ id, estado }) => [id, estado]), [[existente, "PENDIENTE"]]);
});

caso("CU-016-EE-2-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 016-2-2"));
  const integrante = await crearIntegrante(e, club, "Alondra", "Ubilla Cañarte");
  const anterior = await pedirRetiro(e, "lucia", integrante);
  await e.previo("elena", "PATCH", "/api/solicitudes-retiro/{id}/aprobacion", { ruta: { id: anterior }, cuerpo: {} });
  const { inscripcionId } = integrante;

  const pedido = await e.paso(1, "lucia", "POST", "/api/solicitudes-retiro", { cuerpo: { inscripcionId, motivo: MOTIVO } });
  e.mensaje(pedido, "El estudiante no es integrante activo del club; su inscripción está en estado RETIRADA.");

  const { datos } = await e.paso(2, "lucia", "GET", "/api/solicitudes-retiro", { consulta: { inscripcionId } });
  e.igual("solicitudes de retiro", datos.contenido?.map(({ id, estado }) => [id, estado]), [[anterior, "APROBADA"]]);
});

caso("CU-016-EE-3-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 016-3-1"));
  const integrante = await crearIntegrante(e, club, "Ximena", "Zurita Játiva");
  const id = await pedirRetiro(e, "elena", integrante);

  const aprobacion = await e.paso(1, "elena", "PATCH", "/api/solicitudes-retiro/{id}/aprobacion", {
    ruta: { id },
    cuerpo: { observacion: "Retiro conversado con la familia" },
  });
  e.mensaje(aprobacion, "Quien registró la solicitud de retiro no puede aprobarla ni rechazarla.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/inscripciones", { consulta: { estudianteId: integrante.id } });
  e.igual("inscripciones", datos.contenido?.map((inscripcion) => [inscripcion.id, inscripcion.estado]), [[integrante.inscripcionId, "ACTIVA"]]);
  const solicitud = await e.consultar("elena", "GET", "/api/solicitudes-retiro/{id}", { ruta: { id } });
  e.igual("estado de la solicitud", solicitud.datos.estado, "PENDIENTE");
});

caso("CU-016-EE-3-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 016-3-2"));
  const id = await pedirRetiro(e, "elena", await crearIntegrante(e, club, "Patricio", "Erazo Urgilés"));

  const rechazo = await e.paso(1, "elena", "PATCH", "/api/solicitudes-retiro/{id}/rechazo", {
    ruta: { id },
    cuerpo: { motivo: "El estudiante continuará en el club" },
  });
  e.mensaje(rechazo, "Quien registró la solicitud de retiro no puede aprobarla ni rechazarla.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/solicitudes-retiro/{id}", { ruta: { id } });
  e.igual("estado", datos.estado, "PENDIENTE");
});

caso("CU-016-EE-4-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 016-4-1"));
  const integrante = await crearIntegrante(e, club, "Horacio", "Jurado Garzón");
  const id = await pedirRetiro(e, "elena", integrante);

  const rechazo = await e.paso(1, "marina", "PATCH", "/api/solicitudes-retiro/{id}/rechazo", {
    ruta: { id },
    cuerpo: { motivo: "El representante avisa que el estudiante continuará en el club" },
  });
  e.igual("estado", rechazo.datos.estado, "RECHAZADA");

  const { datos } = await e.paso(2, "marina", "GET", "/api/clubes/{id}", { ruta: { id: club.id } });
  e.igual("integrantes y cupo", [datos.integrantesActivos, datos.cupoMaximo], [1, 25]);

  const inscripciones = await e.paso(3, "marina", "GET", "/api/inscripciones", { consulta: { estudianteId: integrante.id } });
  e.igual(
    "inscripciones",
    inscripciones.datos.contenido?.map((inscripcion) => [inscripcion.id, inscripcion.estado]),
    [[integrante.inscripcionId, "ACTIVA"]],
  );

  const auditoria = await e.paso(4, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "SOLICITUD_RETIRO_RECHAZADA", entidadId: id },
  });
  e.auditoria(auditoria, "SOLICITUD_RETIRO_RECHAZADA", "marina");
});
