import { caso } from "../../apoyo/caso.ts";
import {
  cambiarEstadoDeClub,
  cancelarActividad,
  contenidoLlamado,
  crearActividad,
  crearClub,
  crearEjecutada,
  crearIntegrante,
} from "../../apoyo/datos.ts";
import { dentroDe, enTexto } from "../../apoyo/fechas.ts";

const SESION_CUMPLIDA = "Se cumplió la sesión prevista";

caso("CU-019-EE-1-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 019-1-1"));
  const integrante = await crearIntegrante(e, club, "Kiara", "Naula Segarra");
  const { id } = await crearActividad(e, club, e.nombre("Sesión de ensayo CP 019-1-1"));
  const contenidos = ["mBlock", "Programación por bloques", "Kit Makeblock (mBot)"];
  const resumen = "Se cumplió la sesión con el reto práctico previsto";
  const observaciones = "Faltó un cable USB";

  const { datos } = await e.paso(1, "lucia", "PUT", "/api/actividades/{id}/ejecucion", {
    ruta: { id },
    cuerpo: { resumen, observaciones, contenidoIds: await contenidoLlamado(e, ...contenidos) },
  });
  e.igual("estado", datos.estado, "EJECUTADA");
  e.igual("contenidos", datos.contenidos?.map(({ nombre }) => nombre).sort(), contenidos.toSorted());
  e.igual("resumen y observaciones", [datos.resumenEjecucion, datos.observaciones], [resumen, observaciones]);

  const { datos: planilla } = await e.paso(2, "lucia", "GET", "/api/actividades/{id}/asistencia", { ruta: { id } });
  e.igual("editable", planilla.editable, true);
  e.igual(
    "estudiantes de la planilla",
    planilla.estudiantes?.map(({ estudianteId, estudianteNombres, estudianteApellidos }) => [estudianteId, estudianteNombres, estudianteApellidos]),
    [[integrante.id, integrante.nombres, integrante.apellidos]],
  );

  const { datos: evidencias } = await e.paso(3, "lucia", "GET", "/api/actividades/{id}/evidencias", { ruta: { id } });
  e.igual("evidencias", [evidencias.activas, evidencias.evidencias?.length], [0, 0]);
  e.igual("se pueden agregar evidencias", evidencias.editable, true);

  const auditoria = await e.paso(4, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "ACTIVIDAD_EJECUTADA", entidadId: id },
  });
  e.auditoria(auditoria, "ACTIVIDAD_EJECUTADA", "lucia");
});

caso("CU-019-EE-2-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 019-2-1"));
  const fecha = dentroDe(4);
  const { id } = await crearActividad(e, club, e.nombre("Sesión de ensayo CP 019-2-1"), { fecha });

  const ejecucion = await e.paso(1, "lucia", "PUT", "/api/actividades/{id}/ejecucion", {
    ruta: { id },
    cuerpo: { resumen: SESION_CUMPLIDA, contenidoIds: await contenidoLlamado(e, "mBlock") },
  });
  e.mensaje(
    ejecucion,
    `La actividad está programada para el ${enTexto(fecha)} y no puede registrarse como ejecutada antes de esa fecha.`,
  );

  const { datos } = await e.paso(2, "lucia", "GET", "/api/actividades/{id}", { ruta: { id } });
  e.igual("estado", datos.estado, "PLANIFICADA");
});

caso("CU-019-EE-3-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 019-3-1"));
  const { id } = await crearActividad(e, club, e.nombre("Sesión de ensayo CP 019-3-1"));
  await cancelarActividad(e, id, "Corte de energía");

  const ejecucion = await e.paso(1, "lucia", "PUT", "/api/actividades/{id}/ejecucion", {
    ruta: { id },
    cuerpo: { resumen: SESION_CUMPLIDA, contenidoIds: await contenidoLlamado(e, "mBlock") },
  });
  e.mensaje(ejecucion, "La actividad está cancelada; no se puede registrar su ejecución.");

  const { datos } = await e.paso(2, "lucia", "GET", "/api/actividades/{id}", { ruta: { id } });
  e.igual("estado y motivo", [datos.estado, datos.motivoCancelacion], ["CANCELADA", "Corte de energía"]);
});

caso("CU-019-EE-3-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 019-3-2"));
  const { id } = await crearActividad(e, club, e.nombre("Sesión de ensayo CP 019-3-2"));
  await cambiarEstadoDeClub(e, club.id, "SUSPENDIDO", "Reparación del laboratorio");

  const ejecucion = await e.paso(1, "lucia", "PUT", "/api/actividades/{id}/ejecucion", {
    ruta: { id },
    cuerpo: { resumen: SESION_CUMPLIDA, contenidoIds: await contenidoLlamado(e, "mBlock") },
  });
  e.mensaje(ejecucion, "Solo se registra la ejecución de actividades de un club activo; el club está en estado SUSPENDIDO.");

  const { datos } = await e.paso(2, "lucia", "GET", "/api/actividades/{id}", { ruta: { id } });
  e.igual("estado", datos.estado, "PLANIFICADA");
  const conservado = await e.consultar("lucia", "GET", "/api/clubes/{id}", { ruta: { id: club.id } });
  e.igual("estado del club", conservado.datos.estado, "SUSPENDIDO");
});

caso("CU-019-EE-4-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 019-4-1"));
  const ejecutada = await crearEjecutada(e, club, e.nombre("Sesión de ensayo CP 019-4-1"));
  const { id } = ejecutada;
  const contenidos = ["mBlock", "Trabajo en equipo"];
  const contenidoIds = await contenidoLlamado(e, ...contenidos);
  const resumen = "Sesión realizada. El grupo se organizó en parejas";

  const correccion = await e.paso(1, "lucia", "PUT", "/api/actividades/{id}/ejecucion", {
    ruta: { id },
    cuerpo: { resumen, contenidoIds },
  });
  e.igual("estado", correccion.datos.estado, "EJECUTADA");
  e.igual("contenidos", correccion.datos.contenidos?.map(({ nombre }) => nombre).sort(), contenidos.toSorted());

  const { datos } = await e.paso(2, "lucia", "GET", "/api/actividades/{id}", { ruta: { id } });
  e.igual(
    "fecha del primer registro",
    Date.parse(datos.fechaRegistroEjecucion ?? ""),
    Date.parse(ejecutada.fechaRegistroEjecucion ?? "sin fecha"),
  );
  e.igual("persona del primer registro", datos.ejecutadaPorNombre, ejecutada.ejecutadaPorNombre);
  e.igual("resumen", datos.resumenEjecucion, resumen);

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "ACTIVIDAD_EJECUCION_CORREGIDA", entidadId: id },
  });
  e.auditoria(auditoria, "ACTIVIDAD_EJECUCION_CORREGIDA", "lucia", "resumen", `contenidos agregados=[${contenidoIds[1]}]`);
});
