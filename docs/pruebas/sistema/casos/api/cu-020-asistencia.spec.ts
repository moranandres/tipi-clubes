import type { Esquemas } from "../../apoyo/api.ts";
import { caso, type Caso } from "../../apoyo/caso.ts";
import {
  cancelarActividad,
  crearActividad,
  crearClub,
  crearEjecutada,
  crearIntegrante,
  crearIntegrantes,
  registrarAsistencia,
} from "../../apoyo/datos.ts";
import { ayer, enTexto, fechaDe, hoy } from "../../apoyo/fechas.ts";

type Registro = Esquemas["RegistroEstudianteRequest"];

function enviarPlanilla(e: Caso, id: number, registros: Registro[], motivoCorreccion?: string) {
  return e.paso(1, "lucia", "PUT", "/api/actividades/{id}/asistencia", {
    ruta: { id },
    cuerpo: { registros, ...(motivoCorreccion === undefined ? {} : { motivoCorreccion }) },
  });
}

function abrirPlanilla(e: Caso, id: number) {
  return e.paso(2, "lucia", "GET", "/api/actividades/{id}/asistencia", { ruta: { id } });
}

function estadosDe(planilla: { estudiantes?: { estudianteId?: number; estado?: string }[] }): string[] | undefined {
  return planilla.estudiantes?.map(({ estudianteId, estado }) => `${estudianteId} ${estado}`).sort();
}

caso("CU-020-EE-2-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 020-2-1"));
  const integrantes = await crearIntegrantes(e, club, [
    ["Yadira", "Durán Donoso"],
    ["Zoe", "Intriago Granja"],
    ["Anahí", "Ochoa Játiva"],
  ]);
  const { id } = await crearEjecutada(e, club, e.nombre("Sesión de ensayo CP 020-2-1"));
  const registros: Registro[] = integrantes.map((integrante) => ({ estudianteId: integrante.id, estado: "PRESENTE" }));
  await registrarAsistencia(e, id, registros);
  const previa = await e.previo("lucia", "GET", "/api/actividades/{id}/asistencia", { ruta: { id } });

  const { datos } = await enviarPlanilla(e, id, registros);
  e.igual("registrados", datos.registrados, 3);
  e.igual("registros de la planilla", datos.estudiantes, previa.estudiantes);

  const correcciones = await e.paso(2, "lucia", "GET", "/api/actividades/{id}/asistencia/correcciones", { ruta: { id } });
  e.igual("correcciones", correcciones.datos, []);

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
    consulta: { entidad: "ACTIVIDAD", entidadId: id, tamano: 100 },
  });
  const deAsistencia = auditoria.datos.contenido?.filter(({ accion }) => accion?.startsWith("ASISTENCIA_")) ?? [];
  e.auditoria(
    { ...auditoria, datos: { contenido: deAsistencia, totalElementos: deAsistencia.length } },
    "ASISTENCIA_REGISTRADA",
    "lucia",
  );
});

caso("CU-020-EE-2-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 020-2-2"));
  const [quetzal, rafaela] = (await crearIntegrantes(e, club, [
    ["Quetzal", "Intriago Narváez"],
    ["Rafaela", "Ochoa Quinde"],
  ])).map((integrante) => integrante.id) as [number, number];
  const { id } = await crearEjecutada(e, club, e.nombre("Sesión de ensayo CP 020-2-2"));
  await registrarAsistencia(e, id, [
    { estudianteId: quetzal, estado: "PRESENTE" },
    { estudianteId: rafaela, estado: "PRESENTE" },
  ]);

  const cambio = await enviarPlanilla(e, id, [
    { estudianteId: quetzal, estado: "AUSENTE" },
    { estudianteId: rafaela, estado: "PRESENTE" },
  ]);
  e.mensaje(cambio, "Indique el motivo de la corrección: la asistencia de 1 estudiante ya estaba registrada y cambia.");

  const { datos } = await abrirPlanilla(e, id);
  e.igual("estados de la planilla", estadosDe(datos), [`${quetzal} PRESENTE`, `${rafaela} PRESENTE`].sort());
  const correcciones = await e.consultar("lucia", "GET", "/api/actividades/{id}/asistencia/correcciones", { ruta: { id } });
  e.igual("correcciones", correcciones.datos, []);
});

caso("CU-020-EE-3-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 020-3-1"));
  const [ximena, yadira, zoe] = (await crearIntegrantes(e, club, [
    ["Ximena", "Yépez Robalino"],
    ["Yadira", "Delgado Urgilés"],
    ["Zoe", "Icaza Arteaga"],
  ])).map((integrante) => integrante.id) as [number, number, number];
  const { id } = await crearEjecutada(e, club, e.nombre("Sesión de ensayo CP 020-3-1"));
  const previa = await registrarAsistencia(e, id, [
    { estudianteId: ximena, estado: "AUSENTE" },
    { estudianteId: yadira, estado: "PRESENTE" },
    { estudianteId: zoe, estado: "PRESENTE" },
  ]);
  e.exigir(previa.porcentajeAsistencia?.toFixed(1) === "66.7", "la asistencia de la sesión es de 66,7 %");

  const { datos } = await enviarPlanilla(
    e,
    id,
    [{ estudianteId: ximena, estado: "JUSTIFICADO", observacion: "Certificado médico" }],
    "El representante entregó el certificado",
  );
  e.igual("registrados", datos.registrados, 3);
  e.igual("porcentaje de asistencia", datos.porcentajeAsistencia, 100);
  const asistenciaId = datos.estudiantes?.find(({ estudianteId }) => estudianteId === ximena)?.asistenciaId;
  e.exigir(typeof asistenciaId === "number", "la planilla muestra el número del registro de asistencia de Ximena");
  e.igual("estados de la planilla", estadosDe(datos), [`${ximena} JUSTIFICADO`, `${yadira} PRESENTE`, `${zoe} PRESENTE`].sort());

  const correcciones = await e.paso(2, "lucia", "GET", "/api/actividades/{id}/asistencia/correcciones", { ruta: { id } });
  e.igual(
    "correcciones",
    correcciones.datos.map(({ estudianteId, estadoAnterior, estadoNuevo }) => [estudianteId, estadoAnterior, estadoNuevo]),
    [[ximena, "AUSENTE", "JUSTIFICADO"]],
  );

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "ASISTENCIA_CORREGIDA", entidadId: asistenciaId },
  });
  e.auditoria(auditoria, "ASISTENCIA_CORREGIDA", "lucia", `actividadId=${id},`);
});

caso("CU-020-EE-3-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 020-3-2"));
  const { id: estudianteId } = await crearIntegrante(e, club, "Patricio", "Delgado Echeverría");
  const { id } = await crearEjecutada(e, club, e.nombre("Sesión de ensayo CP 020-3-2"));
  await registrarAsistencia(e, id, [{ estudianteId, estado: "AUSENTE" }]);

  const cambio = await enviarPlanilla(
    e,
    id,
    [{ estudianteId, estado: "JUSTIFICADO", observacion: "" }],
    "El representante entregó el certificado",
  );
  e.mensaje(cambio, `Indique en la observación la justificación del estudiante con id ${estudianteId}.`);

  const { datos } = await abrirPlanilla(e, id);
  e.igual("estados de la planilla", estadosDe(datos), [`${estudianteId} AUSENTE`]);
});

caso("CU-020-EE-4-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 020-4-1"));
  const { id: estudianteId } = await crearIntegrante(e, club, "Horacio", "Icaza Montalvo");
  const { id } = await crearActividad(e, club, e.nombre("Sesión de ensayo CP 020-4-1"));

  const envio = await enviarPlanilla(e, id, [{ estudianteId, estado: "PRESENTE" }]);
  e.mensaje(envio, "La actividad aún no tiene registrada su ejecución; regístrela primero para tomar la asistencia.");

  const { datos } = await abrirPlanilla(e, id);
  e.igual("registrados", datos.registrados, 0);
});

caso("CU-020-EE-4-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 020-4-2"));
  const { id: estudianteId } = await crearIntegrante(e, club, "Esther", "Noboa Vallejo");
  const { id } = await crearActividad(e, club, e.nombre("Sesión de ensayo CP 020-4-2"));
  await cancelarActividad(e, id, "Corte de energía");

  const envio = await enviarPlanilla(e, id, [{ estudianteId, estado: "PRESENTE" }]);
  e.mensaje(envio, "La actividad fue cancelada y no lleva asistencia.");

  const { datos } = await abrirPlanilla(e, id);
  e.igual("registrados", datos.registrados, 0);
});

caso("CU-020-EE-5-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 020-5-1"));
  const integrante = await crearIntegrante(e, club, "Wilmer", "Espinel Izurieta");
  const inscripciones = await e.previo("lucia", "GET", "/api/inscripciones", { consulta: { estudianteId: integrante.id } });
  e.exigir(inscripciones.contenido?.[0]?.fechaIngreso === hoy(), "el integrante ingresó hoy");
  const { id } = await crearEjecutada(e, club, e.nombre("Sesión de ensayo CP 020-5-1"), ayer());

  const envio = await enviarPlanilla(e, id, [{ estudianteId: integrante.id, estado: "PRESENTE" }]);
  e.mensaje(
    envio,
    `El estudiante con id ${integrante.id} no forma parte de esta sesión: solo se registra la asistencia de los integrantes del club a la fecha de la actividad (${enTexto(ayer())}).`,
  );

  const { datos } = await abrirPlanilla(e, id);
  e.igual("registrados", datos.registrados, 0);
});

caso("CU-020-EE-2-PP-3", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 020-2-3"));
  const integrantes = await crearIntegrantes(e, club, [
    ["Itzel", "Ochoa Aguayo"],
    ["Jeremías", "Tigrero Dávila"],
  ]);
  const [itzel, jeremias] = integrantes.map((integrante) => integrante.id) as [number, number];
  const { id } = await crearEjecutada(e, club, e.nombre("Sesión de ensayo CP 020-2-3"));
  await registrarAsistencia(e, id, integrantes.map((integrante) => ({ estudianteId: integrante.id, estado: "PRESENTE" })));
  const motivo = "Llegó 15 minutos tarde";

  const { datos } = await enviarPlanilla(
    e,
    id,
    [
      { estudianteId: itzel, estado: "ATRASADO" },
      { estudianteId: jeremias, estado: "PRESENTE" },
    ],
    motivo,
  );
  e.igual("estados de la planilla", estadosDe(datos), [`${itzel} ATRASADO`, `${jeremias} PRESENTE`].sort());
  e.igual("registrados", datos.registrados, 2);

  const correcciones = await e.paso(2, "lucia", "GET", "/api/actividades/{id}/asistencia/correcciones", { ruta: { id } });
  e.igual(
    "correcciones",
    correcciones.datos.map(({ estudianteId, estadoAnterior, estadoNuevo, motivo: anotado, corregidoPorNombre }) => [
      estudianteId,
      estadoAnterior,
      estadoNuevo,
      anotado,
      corregidoPorNombre,
    ]),
    [[itzel, "PRESENTE", "ATRASADO", motivo, "Lucía Cordero"]],
  );
  const [correccion] = correcciones.datos;
  e.igual("fecha de la corrección", correccion?.fecha ? fechaDe(new Date(correccion.fecha)) : undefined, hoy());
});
