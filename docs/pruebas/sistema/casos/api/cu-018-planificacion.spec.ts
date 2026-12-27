import { caso, type Caso } from "../../apoyo/caso.ts";
import { cambiarEstadoDeClub, contenidoLlamado, crearActividad, crearClub, crearDocente, docenteDe, type Actividad, type Club } from "../../apoyo/datos.ts";
import { dentroDe, proximoViernes } from "../../apoyo/fechas.ts";

function cuerpoDeLaActividad(actividad: Actividad) {
  return {
    tema: actividad.tema,
    objetivo: actividad.objetivo ?? "",
    fecha: actividad.fecha ?? "",
    horaInicio: actividad.horaInicio ?? "",
    horaFin: actividad.horaFin ?? "",
    ...(actividad.responsableId ? { responsableId: actividad.responsableId } : {}),
    ...(actividad.lugar ? { lugar: actividad.lugar } : {}),
    contenidoIds: actividad.contenidos?.map(({ id }) => id ?? 0) ?? [],
  };
}

async function rechazarEnClub(e: Caso, club: Club, tema: string, mensaje: string, estado: "SUSPENDIDO" | "CERRADO"): Promise<void> {
  const programacion = await e.paso(1, "lucia", "POST", "/api/actividades", {
    cuerpo: {
      clubId: club.id,
      fecha: dentroDe(7),
      horaInicio: "14:00",
      horaFin: "15:30",
      tema,
      objetivo: "Practicar robótica",
    },
  });
  e.mensaje(programacion, mensaje);

  const { datos } = await e.paso(2, "lucia", "GET", "/api/actividades", { consulta: { clubId: club.id } });
  e.igual("actividades del club", datos.totalElementos, 0);
  const conservado = await e.consultar("lucia", "GET", "/api/clubes/{id}", { ruta: { id: club.id } });
  e.igual("estado del club", conservado.datos.estado, estado);
}

caso("CU-018-EE-1-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 018-1-1"));
  const responsableId = await crearDocente(e, e.nombre("018-1-1"));
  const contenidos = ["mBlock", "Kit Makeblock (mBot)", "Resolución de problemas"];
  const fecha = proximoViernes();
  const tema = e.nombre("Sesión de ensayo CP 018-1-1");
  const objetivo = "Programar recorridos que evitan obstáculos";

  const programacion = await e.paso(1, "lucia", "POST", "/api/actividades", {
    cuerpo: {
      clubId: club.id,
      responsableId,
      fecha,
      horaInicio: "14:00",
      horaFin: "15:30",
      tema,
      objetivo,
      lugar: "",
      contenidoIds: await contenidoLlamado(e, ...contenidos),
    },
  });
  const id = e.creado(programacion, "/api/actividades");

  const { datos } = await e.paso(2, "lucia", "GET", "/api/actividades/{id}", { ruta: { id } });
  e.igual("estado", datos.estado, "PLANIFICADA");
  e.igual("contenidos", datos.contenidos?.map(({ nombre }) => nombre).sort(), contenidos.toSorted());
  e.igual("lugar", datos.lugar, "Laboratorio");
  e.igual("fecha y horas", [datos.fecha, datos.horaInicio?.slice(0, 5), datos.horaFin?.slice(0, 5)], [fecha, "14:00", "15:30"]);
  e.igual("tema y objetivo", [datos.tema, datos.objetivo], [tema, objetivo]);
  e.igual("club y responsable", [datos.clubId, datos.responsableId], [club.id, responsableId]);

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "ACTIVIDAD_CREADA", entidadId: id },
  });
  e.auditoria(auditoria, "ACTIVIDAD_CREADA", "lucia");
});

caso("CU-018-EE-1-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 018-1-2"));
  const responsableId = await crearDocente(e, e.nombre("018-1-2"));
  const intentos = [
    { paso: 1, valor: "Fin igual al inicio", final: "cero", horaFin: "08:00", mensaje: "La hora de fin debe ser posterior a la hora de inicio." },
    { paso: 2, valor: "8 horas", final: "ocho", horaFin: "16:00", mensaje: null },
    { paso: 3, valor: "8 horas y 1 minuto", final: "nueve", horaFin: "16:01", mensaje: "Una actividad puede durar como máximo 8 horas." },
  ];
  for (const { paso, valor, final, horaFin, mensaje } of intentos) {
    await e.variante(valor, async () => {
      const programacion = await e.paso(paso, "lucia", "POST", "/api/actividades", {
        cuerpo: {
          clubId: club.id,
          responsableId,
          tema: e.nombre(`Sesión de ensayo CP 018-1-2 ${final}`),
          objetivo: "Practicar robótica",
          fecha: dentroDe(7),
          horaInicio: "08:00",
          horaFin,
        },
      });
      if (mensaje) {
        e.mensaje(programacion, mensaje);
      } else {
        e.creado(programacion, "/api/actividades");
      }
    });
  }

  const { datos } = await e.paso(4, "lucia", "GET", "/api/actividades", { consulta: { clubId: club.id } });
  e.igual(
    "actividades del club",
    datos.contenido?.map(({ tema, estado }) => [tema, estado]),
    [[e.nombre("Sesión de ensayo CP 018-1-2 ocho"), "PLANIFICADA"]],
  );
});

caso("CU-018-EE-3-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 018-3-1"));
  await cambiarEstadoDeClub(e, club.id, "SUSPENDIDO", "Reparación del laboratorio");
  await rechazarEnClub(
    e,
    club,
    e.nombre("Sesión de ensayo CP 018-3-1"),
    "El club está en estado SUSPENDIDO y no admite programar ni modificar actividades.",
    "SUSPENDIDO",
  );
});

caso("CU-018-EE-3-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 018-3-2"));
  await cambiarEstadoDeClub(e, club.id, "CERRADO", "Cierre de ensayo");
  await rechazarEnClub(
    e,
    club,
    e.nombre("Sesión de ensayo CP 018-3-2"),
    "El club está en estado CERRADO y no admite programar ni modificar actividades.",
    "CERRADO",
  );
});

caso("CU-018-EE-4-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 018-4-1"));
  const actividad = await crearActividad(e, club, e.nombre("Sesión de ensayo CP 018-4-1"), {
    fecha: dentroDe(4),
    horaInicio: "14:00",
    horaFin: "15:30",
  });
  const { id } = actividad;
  const fecha = dentroDe(21);
  const motivoReprogramacion = "Ese día el plantel tendrá un acto institucional";

  const cambio = await e.paso(1, "lucia", "PUT", "/api/actividades/{id}", {
    ruta: { id },
    cuerpo: { ...cuerpoDeLaActividad(actividad), fecha, motivoReprogramacion },
  });
  e.igual("fecha y estado", [cambio.datos.fecha, cambio.datos.estado], [fecha, "PLANIFICADA"]);

  const { datos } = await e.paso(2, "lucia", "GET", "/api/actividades/{id}/reprogramaciones", { ruta: { id } });
  e.igual(
    "reprogramaciones",
    datos.map(({ fechaAnterior, fechaNueva, motivo }) => [fechaAnterior, fechaNueva, motivo]),
    [[actividad.fecha, fecha, motivoReprogramacion]],
  );

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "ACTIVIDAD_REPROGRAMADA", entidadId: id },
  });
  e.auditoria(auditoria, "ACTIVIDAD_REPROGRAMADA", "lucia");
});

caso("CU-018-EE-4-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 018-4-2"));
  const actividad = await crearActividad(e, club, e.nombre("Sesión de ensayo CP 018-4-2"), {
    fecha: dentroDe(4),
    horaInicio: "14:00",
    horaFin: "15:30",
  });
  const { id } = actividad;

  const cambio = await e.paso(1, "lucia", "PUT", "/api/actividades/{id}", {
    ruta: { id },
    cuerpo: { ...cuerpoDeLaActividad(actividad), fecha: dentroDe(21), motivoReprogramacion: "" },
  });
  e.mensaje(
    cambio,
    "Cambiar la fecha o el horario de una actividad planificada es una reprogramación; indique el motivo en «motivoReprogramacion».",
  );

  const { datos } = await e.paso(2, "lucia", "GET", "/api/actividades/{id}", { ruta: { id } });
  e.igual("fecha", datos.fecha, dentroDe(4));
  const reprogramaciones = await e.consultar("lucia", "GET", "/api/actividades/{id}/reprogramaciones", { ruta: { id } });
  e.igual("reprogramaciones", reprogramaciones.datos, []);
});

caso("CU-018-EE-5-PP-1", async (e) => {
  const nombre = e.nombre("Wokwi 018-5-1");
  const previos = await e.previo("marina", "GET", "/api/contenidos", { consulta: { tipo: "HERRAMIENTA", q: nombre } });
  e.exigir(previos.length === 0, `no existe en el catálogo la herramienta ${nombre}`);

  const alta = await e.paso(1, "marina", "POST", "/api/contenidos", {
    cuerpo: { tipo: "HERRAMIENTA", nombre, descripcion: "Simulador de circuitos en línea" },
  });
  const id = e.creado(alta, "/api/contenidos");

  const { datos } = await e.paso(2, "ismael", "GET", "/api/contenidos", {
    consulta: { tipo: "HERRAMIENTA", activo: true, q: nombre },
  });
  e.igual("contenidos encontrados", datos.map((contenido) => [contenido.id, contenido.nombre, contenido.activo]), [[id, nombre, true]]);

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "CONTENIDO_CREADO", entidadId: id },
  });
  e.auditoria(auditoria, "CONTENIDO_CREADO", "marina");
});

caso("CU-018-EE-5-PP-2", async (e) => {
  const consulta = { tipo: "HERRAMIENTA", q: "mBlock" } as const;
  const previos = await e.previo("marina", "GET", "/api/contenidos", { consulta });
  e.exigir(previos.some(({ nombre }) => nombre === "mBlock"), "existe en el catálogo la herramienta mBlock");

  const alta = await e.paso(1, "marina", "POST", "/api/contenidos", {
    cuerpo: { tipo: "HERRAMIENTA", nombre: "mBlock", descripcion: "Herramienta de ensayo 018-5-2" },
  });
  e.mensaje(alta, "Ya existe un contenido de ese tipo con ese nombre.");

  const { datos } = await e.paso(2, "marina", "GET", "/api/contenidos", { consulta });
  e.igual("herramientas mBlock", datos.filter(({ nombre }) => nombre?.toLowerCase() === "mblock").length, 1);
  e.igual("catálogo", datos, previos);
});

caso("CU-018-EE-2-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 018-2-1"), { docenteId: await docenteDe(e, "ismael") });

  const programacion = await e.paso(1, "lucia", "POST", "/api/actividades", {
    cuerpo: {
      clubId: club.id,
      fecha: dentroDe(7),
      horaInicio: "14:00",
      horaFin: "15:30",
      tema: e.nombre("Sesión de ensayo CP 018-2-1"),
      objetivo: "Practicar robótica",
    },
  });
  e.mensaje(programacion, "Solo puede programar actividades en los clubes que coordina.");

  const { datos } = await e.paso(2, "ismael", "GET", "/api/actividades", { consulta: { clubId: club.id } });
  e.igual("actividades del club", datos.totalElementos, 0);
});
