import { caso } from "../../apoyo/caso.ts";
import {
  crearClub,
  crearCurso,
  crearHabilitado,
  crearIntegrante,
  datosDeCurso,
  inscribir,
  solicitar,
  type Curso,
  type Horario,
} from "../../apoyo/datos.ts";
import { dentroDe, hoy } from "../../apoyo/fechas.ts";

const VIERNES_DE_DOS_A_TRES_Y_MEDIA: Horario = { diaSemana: 5, horaInicio: "14:00", horaFin: "15:30", tipoSesion: "PRESENCIAL" };

function horariosDe(curso: Pick<Curso, "horarios">): string[] | undefined {
  return curso.horarios
    ?.map(({ diaSemana, horaInicio, horaFin }) => `${diaSemana} de ${horaInicio?.slice(0, 5)} a ${horaFin?.slice(0, 5)}`)
    .sort();
}

caso("CU-011-EE-1-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 011-1-1"));
  const cuerpo = {
    clubId: club.id,
    nombre: e.nombre("Curso de ensayo CP 011-1-1"),
    nivel: "INTERMEDIO",
    modalidad: "PRESENCIAL",
    lugar: "Laboratorio de computación",
    fechaInicio: hoy(),
    fechaFin: dentroDe(90),
    duracionHoras: 30,
    cupoMaximo: 15,
  } as const;

  const id = e.creado(await e.paso(1, "elena", "POST", "/api/cursos", { cuerpo }), "/api/cursos");

  const { datos: curso } = await e.paso(2, "elena", "GET", "/api/cursos/{id}", { ruta: { id } });
  e.igual("estado", curso.estado, "PLANIFICADO");
  e.igual("cupo", curso.cupoMaximo, 15);
  e.igual("horarios", curso.horarios, []);
  for (const campo of ["clubId", "nombre", "nivel", "modalidad", "lugar", "fechaInicio", "fechaFin", "duracionHoras"] as const) {
    e.igual(campo, curso[campo], cuerpo[campo]);
  }

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", { consulta: { accion: "CURSO_CREADO", entidadId: id } });
  e.auditoria(auditoria, "CURSO_CREADO", "elena");
});

caso("CU-011-EE-2-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 011-2-1"));
  const curso = await crearCurso(e, club, e.nombre("Curso de ensayo CP 011-2-1"));

  const repeticion = await e.paso(1, "elena", "POST", "/api/cursos", { cuerpo: datosDeCurso(club.id, curso.nombre) });
  e.mensaje(repeticion, "Ya existe un curso con ese nombre en el club.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/cursos", { consulta: { clubId: club.id } });
  e.igual("cursos del club", datos.contenido?.map(({ id }) => id), [curso.id]);
  e.igual("total de cursos", datos.totalElementos, 1);
});

caso("CU-011-EE-3-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 011-3-1"));
  const cursoA = await crearCurso(e, club, e.nombre("Curso de ensayo CP 011-3-1 A"), { horario: VIERNES_DE_DOS_A_TRES_Y_MEDIA });
  const cursoB = await crearCurso(e, club, e.nombre("Curso de ensayo CP 011-3-1 B"), { horario: null, estado: "PLANIFICADO" });

  const horario = await e.paso(1, "elena", "POST", "/api/cursos/{cursoId}/horarios", {
    ruta: { cursoId: cursoB.id },
    cuerpo: { diaSemana: 5, horaInicio: "15:00", horaFin: "16:30", tipoSesion: "PRESENCIAL" },
  });
  e.igual("advertencias", horario.datos.advertencias, [
    `Se cruza con el curso «${cursoA.nombre}» del mismo club (Viernes 14:00–15:30).`,
  ]);

  const { datos } = await e.paso(2, "elena", "GET", "/api/cursos/{id}", { ruta: { id: cursoB.id } });
  e.igual("horarios del curso B", horariosDe(datos), ["5 de 15:00 a 16:30"]);

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "HORARIO_CREADO", desde: hoy(), hasta: hoy(), tamano: 100 },
  });
  const delCursoB = auditoria.datos.contenido?.filter(({ entidadId }) => entidadId === cursoB.id) ?? [];
  e.auditoria({ ...auditoria, datos: { contenido: delCursoB, totalElementos: delCursoB.length } }, "HORARIO_CREADO", "elena");

  const conservado = await e.consultar("elena", "GET", "/api/cursos/{id}", { ruta: { id: cursoA.id } });
  e.igual("horarios del curso A", horariosDe(conservado.datos), ["5 de 14:00 a 15:30"]);
});

caso("CU-011-EE-3-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 011-3-2"));
  const curso = await crearCurso(e, club, e.nombre("Curso de ensayo CP 011-3-2"), { horario: null, estado: "PLANIFICADO" });
  const duracion = "Cada sesión debe durar entre 15 minutos y 6 horas.";
  const intentos = [
    { paso: 1, valor: "0 minutos", diaSemana: 1, horaFin: "08:00", mensaje: "La hora de fin debe ser posterior a la hora de inicio." },
    { paso: 2, valor: "14 minutos", diaSemana: 2, horaFin: "08:14", mensaje: duracion },
    { paso: 3, valor: "15 minutos", diaSemana: 3, horaFin: "08:15", mensaje: null },
    { paso: 4, valor: "360 minutos", diaSemana: 4, horaFin: "14:00", mensaje: null },
    { paso: 5, valor: "361 minutos", diaSemana: 5, horaFin: "14:01", mensaje: duracion },
  ];
  for (const { paso, valor, diaSemana, horaFin, mensaje } of intentos) {
    await e.variante(valor, async () => {
      const horario = await e.paso(paso, "elena", "POST", "/api/cursos/{cursoId}/horarios", {
        ruta: { cursoId: curso.id },
        cuerpo: { diaSemana, horaInicio: "08:00", horaFin, tipoSesion: "PRESENCIAL" },
      });
      if (mensaje) {
        e.mensaje(horario, mensaje);
      } else {
        e.igual("horario guardado", [horario.datos.diaSemana, horario.datos.horaFin?.slice(0, 5)], [diaSemana, horaFin]);
      }
    });
  }

  const { datos } = await e.paso(6, "elena", "GET", "/api/cursos/{id}", { ruta: { id: curso.id } });
  e.igual("horarios del curso", horariosDe(datos), ["3 de 08:00 a 08:15", "4 de 08:00 a 14:00"]);
});

caso("CU-011-EE-4-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 011-4-1"));
  const curso = await crearCurso(e, club, e.nombre("Curso de ensayo CP 011-4-1"), { horario: VIERNES_DE_DOS_A_TRES_Y_MEDIA });

  const horario = await e.paso(1, "elena", "POST", "/api/cursos/{cursoId}/horarios", {
    ruta: { cursoId: curso.id },
    cuerpo: { diaSemana: 5, horaInicio: "15:00", horaFin: "16:00", tipoSesion: "PRESENCIAL" },
  });
  e.mensaje(horario, "El horario se cruza con otro horario del mismo curso.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/cursos/{id}", { ruta: { id: curso.id } });
  e.igual("horarios del curso", horariosDe(datos), ["5 de 14:00 a 15:30"]);
});

caso("CU-011-EE-4-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 011-4-2"));
  const cursoA = await crearCurso(e, club, e.nombre("Curso de ensayo CP 011-4-2 A"), {
    horario: { diaSemana: 2, horaInicio: "09:00", horaFin: "10:00", tipoSesion: "PRESENCIAL" },
  });
  const cursoB = await crearCurso(e, club, e.nombre("Curso de ensayo CP 011-4-2 B"), {
    horario: { diaSemana: 4, horaInicio: "09:00", horaFin: "10:00", tipoSesion: "PRESENCIAL" },
  });
  const estudiante = await crearIntegrante(e, club, "Saulo", "Jaramillo Tobar", cursoA);
  await inscribir(e, club, estudiante, cursoB);

  const horario = await e.paso(1, "elena", "POST", "/api/cursos/{cursoId}/horarios", {
    ruta: { cursoId: cursoB.id },
    cuerpo: { diaSemana: 2, horaInicio: "09:30", horaFin: "10:30", tipoSesion: "PRESENCIAL" },
  });
  e.empieza(
    "mensaje",
    horario.problema.detail,
    `El cambio produce un cruce de horario para el estudiante ${estudiante.codigo}, que también está inscrito en el curso `,
  );
  e.contiene("curso del mensaje", horario.problema.detail, cursoA.nombre);

  const { datos } = await e.paso(2, "elena", "GET", "/api/cursos/{id}", { ruta: { id: cursoB.id } });
  e.igual("horarios del curso B", horariosDe(datos), ["4 de 09:00 a 10:00"]);
  const inscripciones = await e.consultar("elena", "GET", "/api/inscripciones", { consulta: { estudianteId: estudiante.id } });
  e.igual(
    "cursos de la estudiante",
    inscripciones.datos.contenido?.flatMap(({ cursos }) => cursos ?? []).map(({ cursoId, estado }) => `${cursoId} ${estado}`).sort(),
    [cursoA, cursoB].map(({ id }) => `${id} ACTIVA`).sort(),
  );
});

caso("CU-011-EE-5-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 011-5-1"));
  const curso = await crearCurso(e, club, e.nombre("Curso de ensayo CP 011-5-1"));
  const inscritos = [
    await crearIntegrante(e, club, "Kiara", "Palma Garzón", curso),
    await crearIntegrante(e, club, "Leandro", "Ubilla Jácome", curso),
  ];

  const eliminacion = await e.paso(1, "elena", "DELETE", "/api/cursos/{id}", { ruta: { id: curso.id } });
  e.mensaje(eliminacion, "Solo se pueden eliminar cursos planificados. Si el curso ya inició, cancélelo.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/cursos/{cursoId}/participantes", { ruta: { cursoId: curso.id } });
  e.igual(
    "participantes",
    datos.map(({ estudianteId, estado }) => `${estudianteId} ${estado}`).sort(),
    inscritos.map(({ id }) => `${id} ACTIVA`).sort(),
  );
});

caso("CU-011-EE-5-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 011-5-2"));
  const curso = await crearCurso(e, club, e.nombre("Curso de ensayo CP 011-5-2"), { estado: "PLANIFICADO" });
  const estudiante = await crearHabilitado(e, "Celeste", "Ubilla Nieto");
  const solicitudId = await solicitar(e, "lucia", estudiante, club, { cursoId: curso.id });

  const eliminacion = await e.paso(1, "elena", "DELETE", "/api/cursos/{id}", { ruta: { id: curso.id } });
  e.mensaje(eliminacion, "El curso tiene inscripciones o solicitudes registradas y no se puede eliminar. Cancélelo.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/cursos/{id}", { ruta: { id: curso.id } });
  e.igual("estado", datos.estado, "PLANIFICADO");
  const solicitud = await e.consultar("elena", "GET", "/api/solicitudes-inscripcion/{id}", { ruta: { id: solicitudId } });
  e.igual("estado y curso de la solicitud", [solicitud.datos.estado, solicitud.datos.cursoId], ["PENDIENTE", curso.id]);
});
