import { archivoDeMuestra } from "../../apoyo/archivos.ts";
import { caso, type Caso } from "../../apoyo/caso.ts";
import {
  crearClub,
  crearCurso,
  crearEjecutada,
  crearEstudiante,
  crearEvidencia,
  crearHabilitado,
  crearIntegrante,
  crearRetirado,
  emitirCertificadoDeCurso,
  marcarRetirado,
  otorgarAutorizacion,
  retirar,
  solicitar,
  terminarCurso,
  type Estudiante,
} from "../../apoyo/datos.ts";
import { enTexto, hoy } from "../../apoyo/fechas.ts";

const MOTIVO = "Solicitud escrita del representante";

function anonimizar(e: Caso, quien: "elena" | "oscar", id: number, motivo = MOTIVO) {
  return e.paso(1, quien, "POST", "/api/estudiantes/{id}/anonimizar", { ruta: { id }, cuerpo: { motivo } });
}

async function conservaSusDatos(e: Caso, estudiante: Estudiante): Promise<void> {
  const { datos } = await e.paso(2, "elena", "GET", "/api/estudiantes/{id}", { ruta: { id: estudiante.id } });
  e.igual("nombres y apellidos", [datos.nombres, datos.apellidos], [estudiante.nombres, estudiante.apellidos]);
  e.igual("anonimizado", datos.anonimizado, false);
}

async function conservaSuDocumento(e: Caso, estudiante: Estudiante): Promise<void> {
  const { datos } = await e.consultar("elena", "GET", "/api/estudiantes/{estudianteId}/autorizaciones", {
    ruta: { estudianteId: estudiante.id },
  });
  e.igual("documento de la autorización", datos.find(({ tipo }) => tipo === "PARTICIPACION")?.tieneDocumento, true);
}

caso("CU-030-EE-1-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 030-1-2"));
  const curso = await crearCurso(e, club, e.nombre("Curso de ensayo CP 030-1-2"));
  const integrante = await crearIntegrante(e, club, "Bruno", "Rendón Landívar", curso);
  const { id } = integrante;
  await otorgarAutorizacion(e, id, "USO_IMAGEN");
  const actividad = await crearEjecutada(e, club, e.nombre("Sesión de ensayo CP 030-1-2"));
  const { id: evidenciaId = 0 } = await crearEvidencia(
    e,
    actividad.id,
    { tipo: "FOTOGRAFIA", titulo: "Trabajo en equipo", descripcion: "Equipo con su robot", estudianteIds: [id] },
    archivoDeMuestra("foto-taller.jpg"),
  );
  const inscripcionCursoId = await terminarCurso(e, curso, integrante, "APROBADO");
  const { id: certificadoId, codigoVerificacion } = await emitirCertificadoDeCurso(e, "APROBACION_CURSO", inscripcionCursoId);
  await retirar(e, integrante);

  const anonimizacion = await anonimizar(e, "elena", id);
  e.igual("fotografías eliminadas", anonimizacion.datos.fotografiasEliminadas, 1);
  e.igual("PDF de certificados eliminados", anonimizacion.datos.pdfDeCertificadosEliminados, 1);

  const foto = await e.paso(2, "elena", "GET", "/api/evidencias/{id}/archivo", { ruta: { id: evidenciaId } });
  e.mensaje(
    foto,
    "El archivo se eliminó al anonimizar a un estudiante que aparecía en la fotografía. La evidencia sigue registrada con sus datos.",
  );

  const certificado = await e.paso(3, "elena", "GET", "/api/certificados/{id}/pdf", { ruta: { id: certificadoId } });
  e.mensaje(
    certificado,
    `El PDF del certificado ${codigoVerificacion} se eliminó al anonimizar al estudiante. El certificado sigue registrado y su código puede verificarse públicamente.`,
  );

  const evidencia = await e.paso(4, "elena", "GET", "/api/evidencias/{id}", { ruta: { id: evidenciaId } });
  e.igual("evidencia", [evidencia.datos.id, evidencia.datos.titulo], [evidenciaId, "Trabajo en equipo"]);
  const registrado = await e.paso(5, "elena", "GET", "/api/certificados/{id}", { ruta: { id: certificadoId } });
  e.igual("certificado", [registrado.datos.id, registrado.datos.codigoVerificacion], [certificadoId, codigoVerificacion]);
});

caso("CU-030-EE-2-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 030-2-1"));
  const integrante = await crearIntegrante(e, club, "Eliana", "Noboa Terán");

  const anonimizacion = await anonimizar(e, "elena", integrante.id);
  e.mensaje(anonimizacion, `El estudiante ${integrante.codigo} está activo. Cambie primero su estado a Retirado o Egresado.`);
  await conservaSusDatos(e, integrante);
  await conservaSuDocumento(e, integrante);
});

caso("CU-030-EE-2-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 030-2-2"));
  const estudiante = await crearHabilitado(e, "Anahí", "Muñoz Cobo");
  const solicitudId = await solicitar(e, "lucia", estudiante, club);
  await marcarRetirado(e, estudiante);

  const anonimizacion = await anonimizar(e, "elena", estudiante.id);
  e.mensaje(anonimizacion, "El estudiante tiene solicitudes de inscripción pendientes o en revisión. Resuélvalas antes de anonimizarlo.");
  await conservaSusDatos(e, estudiante);
  await conservaSuDocumento(e, estudiante);
  const solicitud = await e.consultar("elena", "GET", "/api/solicitudes-inscripcion/{id}", { ruta: { id: solicitudId } });
  e.igual("estado de la solicitud", solicitud.datos.estado, "PENDIENTE");
});

caso("CU-030-EE-2-PP-3", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 030-2-3"));
  const integrante = await crearIntegrante(e, club, "Saulo", "Durán Narváez");
  const { id } = integrante;

  const cambio = await e.paso(1, "elena", "PATCH", "/api/estudiantes/{id}/estado", { ruta: { id }, cuerpo: { estado: "RETIRADO" } });
  e.mensaje(cambio, "El estudiante tiene inscripciones activas en clubes. Tramite primero su retiro de los clubes.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/estudiantes/{id}", { ruta: { id } });
  e.igual("estado", datos.estado, "ACTIVO");
  e.igual("anonimizado", datos.anonimizado, false);
  const inscripciones = await e.consultar("elena", "GET", "/api/inscripciones", { consulta: { estudianteId: id } });
  e.igual(
    "inscripciones",
    inscripciones.datos.contenido?.map((inscripcion) => [inscripcion.id, inscripcion.estado]),
    [[integrante.inscripcionId, "ACTIVA"]],
  );
});

caso("CU-030-EE-3-PP-1", async (e) => {
  const estudiante = await crearRetirado(e, "Club de ensayo CP 030-3-1", "Kiara", "Intriago Viteri");

  const anonimizacion = await anonimizar(e, "elena", estudiante.id, "Lo pidió la familia Intriago Viteri");
  e.mensaje(anonimizacion, "El motivo no debe incluir los nombres ni los apellidos del estudiante.");
  await conservaSusDatos(e, estudiante);
  await conservaSuDocumento(e, estudiante);
  const { datos } = await e.consultar("elena", "GET", "/api/estudiantes/{id}", { ruta: { id: estudiante.id } });
  e.igual("motivo guardado", datos.motivoAnonimizacion, undefined);
});

caso("CU-030-EE-4-PP-1", async (e) => {
  const estudiante = await crearEstudiante(e, "Celeste", "Ochoa Granja");
  await marcarRetirado(e, estudiante);
  const ruta = { id: estudiante.id };

  const anonimizacion = await anonimizar(e, "elena", estudiante.id);
  e.mensaje(anonimizacion, "El estudiante no tiene historial en el proyecto. Elimínelo en lugar de anonimizarlo.");

  await e.paso(2, "elena", "DELETE", "/api/estudiantes/{id}", { ruta });
  const consulta = await e.paso(3, "elena", "GET", "/api/estudiantes/{id}", { ruta });
  e.mensaje(consulta, "Estudiante no encontrado.");
});

caso("CU-030-EE-4-PP-2", async (e) => {
  const estudiante = await crearRetirado(e, "Club de ensayo CP 030-4-2", "Zoe", "Solórzano Quinde");
  const ruta = { id: estudiante.id };
  await e.previo("elena", "POST", "/api/estudiantes/{id}/anonimizar", { ruta, cuerpo: { motivo: MOTIVO } });
  const primera = await e.previo("elena", "GET", "/api/estudiantes/{id}", { ruta });
  e.exigir(primera.anonimizado === true && primera.motivoAnonimizacion === MOTIVO, "la estudiante está anonimizada");

  const repetida = await anonimizar(e, "elena", estudiante.id, "Segunda solicitud del representante");
  e.mensaje(repetida, `El estudiante ${estudiante.codigo} fue anonimizado el ${enTexto(hoy())}; la anonimización no se repite.`);

  const { datos } = await e.paso(2, "elena", "GET", "/api/estudiantes/{id}", { ruta });
  e.igual("fecha y motivo", [datos.fechaAnonimizacion, datos.motivoAnonimizacion], [primera.fechaAnonimizacion, MOTIVO]);
  e.igual("registro", datos, primera);
});

caso("CU-030-EE-5-PP-1", async (e) => {
  const estudiante = await crearRetirado(e, "Club de ensayo CP 030-5-1", "Rafaela", "Yépez Dávila");

  const anonimizacion = await anonimizar(e, "oscar", estudiante.id);
  e.mensaje(anonimizacion, "No tiene permisos sobre esta institución.");
  e.igual("datos del estudiante", anonimizacion.datos.estudiante, undefined);
  await conservaSusDatos(e, estudiante);
  await conservaSuDocumento(e, estudiante);
});
