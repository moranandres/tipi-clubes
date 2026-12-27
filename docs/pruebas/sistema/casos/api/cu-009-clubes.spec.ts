import { caso } from "../../apoyo/caso.ts";
import { cambiarEstadoDeClub, crearClub, crearIntegrantes, cuerpoDelClub, datosDeClub } from "../../apoyo/datos.ts";

caso("CU-009-EE-3-PP-1", async (e) => {
  const nombre = e.nombre("Club de ensayo CP 009-3-1");
  const cuerpo = await datosDeClub(e, nombre);
  const previos = await e.previo("marina", "GET", "/api/clubes", { consulta: { q: nombre } });
  e.exigir(previos.totalElementos === 0, `no existe ningún club llamado «${nombre}»`);

  const creacion = await e.paso(1, "oscar", "POST", "/api/clubes", { cuerpo });
  e.mensaje(creacion, "No tiene permisos sobre esta institución.");
  e.igual("datos del club", [creacion.datos.id, creacion.datos.nombre], [undefined, undefined]);

  const { datos } = await e.paso(2, "marina", "GET", "/api/clubes", { consulta: { q: nombre } });
  e.igual("clubes guardados", datos.totalElementos, 0);
});

caso("CU-009-EE-1-PP-1", async (e) => {
  const nombre = e.nombre("Club de ensayo CP 009-1-1");
  const objetivo = "Desarrollar el pensamiento computacional con retos de robótica educativa";
  const cuerpo = {
    ...(await datosDeClub(e, nombre)),
    objetivo,
    diaSemana: 5,
    horaInicio: "14:00",
    horaFin: "15:30",
    lugar: "Laboratorio de computación",
    cupoMaximo: 25,
  };
  const previos = await e.previo("elena", "GET", "/api/clubes", { consulta: { q: nombre } });
  e.exigir(previos.totalElementos === 0, `no existe ningún club llamado «${nombre}»`);

  const id = e.creado(await e.paso(1, "elena", "POST", "/api/clubes", { cuerpo }), "/api/clubes");

  const { datos: club } = await e.paso(2, "elena", "GET", "/api/clubes/{id}", { ruta: { id } });
  e.igual("estado", club.estado, "PLANIFICADO");
  e.igual("número de la docente coordinadora", club.docenteId, cuerpo.docenteId);
  e.igual("docente coordinadora", club.docenteNombre, "Cordero Lucía");
  e.igual("cupo", club.cupoMaximo, 25);
  e.igual("integrantes", club.integrantesActivos, 0);
  e.igual("nombre y objetivo", [club.nombre, club.objetivo], [nombre, objetivo]);
  e.igual("institución y período", [club.institucionId, club.periodoId], [cuerpo.institucionId, cuerpo.periodoId]);
  e.igual("día, horas y lugar", [club.diaSemana, club.horaInicio?.slice(0, 5), club.horaFin?.slice(0, 5), club.lugar], [5, "14:00", "15:30", "Laboratorio de computación"]);

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", { consulta: { accion: "CLUB_CREADO", entidadId: id } });
  e.auditoria(auditoria, "CLUB_CREADO", "elena");
});

caso("CU-009-EE-1-PP-2", async (e) => {
  const comun = e.nombre("Club de ensayo CP 009-1-2");
  const base = await datosDeClub(e, comun);
  const previos = await e.previo("elena", "GET", "/api/clubes", { consulta: { q: comun } });
  e.exigir(previos.totalElementos === 0, `no existe ningún club cuyo nombre contenga «${comun}»`);

  const intentos = [
    { paso: 1, letra: "a", cupoMaximo: 0, mensaje: "El cupo mínimo es 1" },
    { paso: 2, letra: "b", cupoMaximo: 1, mensaje: null },
    { paso: 3, letra: "c", cupoMaximo: 500, mensaje: null },
    { paso: 4, letra: "d", cupoMaximo: 501, mensaje: "El cupo máximo permitido es 500" },
  ];
  for (const { paso, letra, cupoMaximo, mensaje } of intentos) {
    await e.variante(`Cupo ${cupoMaximo}`, async () => {
      const creacion = await e.paso(paso, "elena", "POST", "/api/clubes", {
        cuerpo: { ...base, nombre: `${comun} ${letra}`, cupoMaximo },
      });
      if (mensaje) {
        e.campoInvalido(creacion, "cupoMaximo", mensaje);
      } else {
        e.creado(creacion, "/api/clubes");
        e.igual("cupo guardado", creacion.datos.cupoMaximo, cupoMaximo);
      }
    });
  }

  const { datos } = await e.paso(5, "elena", "GET", "/api/clubes", { consulta: { q: comun } });
  e.igual("clubes guardados", datos.totalElementos, 2);
  e.igual(
    "nombre, cupo y estado de los clubes",
    datos.contenido?.map(({ nombre, cupoMaximo, estado }) => `${nombre}, ${cupoMaximo}, ${estado}`).sort(),
    [`${comun} b, 1, PLANIFICADO`, `${comun} c, 500, PLANIFICADO`],
  );
});

caso("CU-009-EE-2-PP-1", async (e) => {
  const existente = await crearClub(e, e.nombre("Club de ensayo CP 009-2-1"));

  const repeticion = await e.paso(1, "elena", "POST", "/api/clubes", {
    cuerpo: await datosDeClub(e, e.nombre("CLUB DE ENSAYO CP 009-2-1")),
  });
  e.mensaje(repeticion, "Ya existe un club con ese nombre en la institución y el período indicados.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/clubes", { consulta: { q: existente.nombre } });
  e.igual("clubes con ese nombre", datos.totalElementos, 1);
  e.igual("número y nombre del club", [datos.contenido?.[0]?.id, datos.contenido?.[0]?.nombre], [existente.id, existente.nombre]);
});

caso("CU-009-EE-4-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 009-4-1"));
  await crearIntegrantes(e, club, [
    ["Ximena", "Balseca Urgilés"],
    ["Yadira", "Guaranda Arteaga"],
    ["Zoe", "Muñoz Estrella"],
    ["Anahí", "Durán Herdoíza"],
    ["Bruno", "Intriago Landívar"],
    ["Carlota", "Ochoa Oleas"],
  ]);

  const cambio = await e.paso(1, "elena", "PUT", "/api/clubes/{id}", {
    ruta: { id: club.id },
    cuerpo: cuerpoDelClub(club, { cupoMaximo: 7 }),
  });
  e.igual("cupo", cambio.datos.cupoMaximo, 7);

  const { datos } = await e.paso(2, "elena", "GET", "/api/clubes/{id}", { ruta: { id: club.id } });
  e.igual("cupo, disponibles e integrantes", [datos.cupoMaximo, datos.cuposDisponibles, datos.integrantesActivos], [7, 1, 6]);

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "CLUB_ACTUALIZADO", entidadId: club.id },
  });
  e.auditoria(auditoria, "CLUB_ACTUALIZADO", "elena", "cupoMaximo: '25' -> '7'");
});

caso("CU-009-EE-5-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 009-5-1"));
  await crearIntegrantes(e, club, [
    ["Patricio", "Guaranda Hurtado"],
    ["Quetzal", "Muñoz Lozano"],
    ["Rafaela", "Durán Ordóñez"],
    ["Saulo", "Intriago Robalino"],
    ["Tamia", "Ochoa Urgilés"],
    ["Ulises", "Tigrero Arteaga"],
  ]);

  const cambio = await e.paso(1, "elena", "PUT", "/api/clubes/{id}", {
    ruta: { id: club.id },
    cuerpo: cuerpoDelClub(club, { cupoMaximo: 5 }),
  });
  e.mensaje(cambio, "El cupo máximo no puede ser menor que los integrantes activos actuales (6).");

  const { datos } = await e.paso(2, "elena", "GET", "/api/clubes/{id}", { ruta: { id: club.id } });
  e.igual("cupo", datos.cupoMaximo, 25);
  e.igual("integrantes", datos.integrantesActivos, 6);
});

caso("CU-009-EE-5-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 009-5-2"));
  await cambiarEstadoDeClub(e, club.id, "CERRADO", "Cierre de ensayo");

  const cambio = await e.paso(1, "elena", "PUT", "/api/clubes/{id}", {
    ruta: { id: club.id },
    cuerpo: cuerpoDelClub(club, { cupoMaximo: 30 }),
  });
  e.mensaje(cambio, "El club está cerrado; un administrador debe reabrirlo para modificarlo.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/clubes/{id}", { ruta: { id: club.id } });
  e.igual("estado", datos.estado, "CERRADO");
  e.igual("cupo", datos.cupoMaximo, 25);
});
