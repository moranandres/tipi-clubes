import type { Esquemas } from "../../apoyo/api.ts";
import { caso, type Caso } from "../../apoyo/caso.ts";
import { crearAvance, crearClub, crearHabilitado, crearIntegrante, crearIntegrantes, crearProyecto, docenteDe, type Club } from "../../apoyo/datos.ts";
import { ayer, dentroDe, enTexto, fechaDe, hoy } from "../../apoyo/fechas.ts";

function registrarProyecto(e: Caso, paso: number, club: Club, proyecto: Omit<Esquemas["ProyectoCrearRequest"], "clubId">) {
  return e.paso(paso, "lucia", "POST", "/api/proyectos", { cuerpo: { clubId: club.id, ...proyecto } });
}

function registrarAvance(e: Caso, paso: number, club: Club, avance: Omit<Esquemas["AvanceCrearRequest"], "clubId">) {
  return e.paso(paso, "lucia", "POST", "/api/avances", { cuerpo: { clubId: club.id, fecha: hoy(), ...avance } });
}

caso("CU-022-EE-2-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 022-2-1"));
  const integrantes = await crearIntegrantes(e, club, [
    ["Celeste", "Rendón Játiva"],
    ["Dilan", "Wong Nieto"],
    ["Eliana", "Carpio Rosero"],
  ]);
  const docenteId = await docenteDe(e, "lucia");
  const titulo = e.nombre("Proyecto de ensayo CP 022-2-1");

  const registro = await registrarProyecto(e, 1, club, {
    tipo: "PROTOTIPO",
    titulo,
    objetivo: "Separar piezas por su color",
    docenteId,
    fechaInicio: hoy(),
    fechaFinPrevista: dentroDe(60),
    estudianteIds: integrantes.map((integrante) => integrante.id),
  });
  const id = e.creado(registro, "/api/proyectos");

  const { datos } = await e.paso(2, "lucia", "GET", "/api/proyectos/{id}", { ruta: { id } });
  e.igual("estado y título", [datos.estado, datos.titulo], ["EN_DESARROLLO", titulo]);
  e.igual("tutora", datos.docenteId, docenteId);
  e.igual("integrantes", datos.integrantes?.map(({ estudianteId }) => estudianteId).toSorted(), integrantes.map((integrante) => integrante.id).toSorted());

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", { consulta: { accion: "PROYECTO_REGISTRADO", entidadId: id } });
  e.auditoria(auditoria, "PROYECTO_REGISTRADO", "lucia");
});

caso("CU-022-EE-2-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 022-2-2"));
  const zoe = await crearIntegrante(e, club, "Zoe", "Valarezo Urgilés");
  const anahi = await crearHabilitado(e, "Anahí", "Balseca Arteaga");

  const registro = await registrarProyecto(e, 1, club, {
    tipo: "SOFTWARE",
    titulo: e.nombre("Proyecto de ensayo CP 022-2-2"),
    objetivo: "Programar un juego",
    estudianteIds: [zoe.id, anahi.id],
  });
  e.mensaje(
    registro,
    `El estudiante con id ${anahi.id} no es integrante activo del club «${club.nombre}»; solo los integrantes activos se suman a un proyecto.`,
  );

  const { datos } = await e.paso(2, "lucia", "GET", "/api/proyectos", { consulta: { clubId: club.id } });
  e.igual("proyectos del club", datos.totalElementos, 0);
});

caso("CU-022-EE-3-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 022-3-1"));
  const integrante = await crearIntegrante(e, club, "Rafaela", "Balseca Garzón");
  const titulo = e.nombre("Proyecto de ensayo CP 022-3-1");
  const proyectoId = await crearProyecto(e, club, titulo, [integrante]);
  const avanceId = await crearAvance(e, club, { alcance: "PROYECTO", proyectoId, porcentajeAvance: 40 });

  const registro = await registrarAvance(e, 1, club, {
    alcance: "PROYECTO",
    proyectoId,
    porcentajeAvance: 45,
    resultados: "Ajuste del sensor",
  });
  e.mensaje(
    registro,
    `Ya existe un avance del proyecto «${titulo}» para el ${enTexto(hoy())} (id ${avanceId}); edítelo en lugar de registrar otro.`,
  );

  const { datos } = await e.paso(2, "lucia", "GET", "/api/proyectos/{id}", { ruta: { id: proyectoId } });
  e.igual("porcentaje y avances", [datos.porcentajeAvance, datos.avancesRegistrados], [40, 1]);
});

caso("CU-022-EE-3-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 022-3-2"));
  const integrante = await crearIntegrante(e, club, "Jeremías", "Guaranda Oleas");
  const delClub = await crearAvance(e, club, { alcance: "CLUB" });
  const delEstudiante = await crearAvance(e, club, { alcance: "ESTUDIANTE", estudianteId: integrante.id });
  const resultados = "Segundo registro del día";
  const repetido = (sujeto: string, id: number) =>
    `Ya existe un avance ${sujeto} para el ${enTexto(hoy())} (id ${id}); edítelo en lugar de registrar otro.`;

  await e.variante("Del estudiante", async () => {
    const registro = await registrarAvance(e, 1, club, { alcance: "ESTUDIANTE", estudianteId: integrante.id, resultados });
    e.mensaje(registro, repetido(`del estudiante ${integrante.codigo}`, delEstudiante));
  });

  await e.variante("Del club", async () => {
    const registro = await registrarAvance(e, 2, club, { alcance: "CLUB", resultados });
    e.mensaje(registro, repetido("del club", delClub));
  });

  const { datos } = await e.paso(3, "lucia", "GET", "/api/avances", { consulta: { clubId: club.id } });
  e.igual("avances del club", datos.contenido?.map(({ id }) => id).toSorted(), [delClub, delEstudiante].toSorted());
});

caso("CU-022-EE-4-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 022-4-1"));
  const integrante = await crearIntegrante(e, club, "Bastián", "Muñoz Arteaga");
  const titulo = e.nombre("Proyecto de ensayo CP 022-4-1");
  const proyectoId = await crearProyecto(e, club, titulo, [integrante]);
  const repetir = async (paso: number, repetido: string) => {
    const registro = await registrarProyecto(e, paso, club, {
      tipo: "PROTOTIPO",
      titulo: repetido,
      objetivo: "Repetir el título",
      estudianteIds: [integrante.id],
    });
    e.mensaje(
      registro,
      `El club ya tiene un proyecto con el título «${titulo}» (EN_DESARROLLO). Use otro título o cancele el proyecto anterior.`,
    );
  };

  await e.variante("Igual", () => repetir(1, titulo));
  await e.variante("Con mayúsculas", () => repetir(2, titulo.toUpperCase()));

  const { datos } = await e.paso(3, "lucia", "GET", "/api/proyectos", { consulta: { clubId: club.id } });
  e.igual("proyectos del club", datos.contenido?.map(({ id }) => id), [proyectoId]);
});

caso("CU-022-EE-5-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 022-5-1"));
  const integrante = await crearIntegrante(e, club, "Yadira", "Coronel Lozano");
  const proyectoId = await crearProyecto(e, club, e.nombre("Proyecto de ensayo CP 022-5-1"), [integrante], { fechaInicio: ayer() });
  await crearAvance(e, club, { alcance: "PROYECTO", proyectoId, fecha: ayer(), porcentajeAvance: 40 });
  const resultados = "Calibración del sensor";
  const id = await crearAvance(e, club, { alcance: "PROYECTO", proyectoId, porcentajeAvance: 70, resultados });
  const motivo = "Se registró en el proyecto equivocado";

  const { datos } = await e.paso(1, "lucia", "POST", "/api/avances/{id}/anulacion", { ruta: { id }, cuerpo: { motivo } });
  e.igual("estado y motivo", [datos.estado, datos.motivoAnulacion], ["ANULADO", motivo]);
  e.igual("datos del avance", [datos.proyectoId, datos.fecha, datos.porcentajeAvance, datos.resultados], [proyectoId, hoy(), 70, resultados]);
  e.igual("persona que anuló", datos.anuladoPorNombre, "Lucía Cordero");
  e.igual("fecha de la anulación", datos.fechaAnulacion ? fechaDe(new Date(datos.fechaAnulacion)) : undefined, hoy());

  const { datos: proyecto } = await e.paso(2, "lucia", "GET", "/api/proyectos/{id}", { ruta: { id: proyectoId } });
  e.igual("porcentaje y estado", [proyecto.porcentajeAvance, proyecto.estado], [40, "EN_DESARROLLO"]);

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", { consulta: { accion: "AVANCE_ANULADO", entidadId: id } });
  e.auditoria(auditoria, "AVANCE_ANULADO", "lucia");
});

caso("CU-022-EE-5-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 022-5-2"));
  const id = await crearAvance(e, club, { alcance: "CLUB" });
  const primero = "Registro de prueba";
  await e.previo("lucia", "POST", "/api/avances/{id}/anulacion", { ruta: { id }, cuerpo: { motivo: primero } });

  const anulacion = await e.paso(1, "lucia", "POST", "/api/avances/{id}/anulacion", {
    ruta: { id },
    cuerpo: { motivo: "Segundo intento de anulación" },
  });
  e.mensaje(anulacion, "El avance ya fue anulado y no se modifica.");

  const { datos } = await e.paso(2, "lucia", "GET", "/api/avances/{id}", { ruta: { id } });
  e.igual("estado y motivo", [datos.estado, datos.motivoAnulacion], ["ANULADO", primero]);
});
