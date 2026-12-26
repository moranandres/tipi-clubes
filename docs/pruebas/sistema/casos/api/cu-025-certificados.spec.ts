import { textoDelPdf } from "../../apoyo/archivos.ts";
import { caso, type Caso } from "../../apoyo/caso.ts";
import {
  crearClub,
  crearCurso,
  crearIntegrante,
  emitirCertificadoDeCurso,
  inscripcionEnCurso,
  participarEnCompetencia,
  terminarCurso,
} from "../../apoyo/datos.ts";

const CODIGO_DE_VERIFICACION = /^TIPI-[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4}$/;

async function crearInscrito(e: Caso, corto: string, nombres: string, apellidos: string) {
  const club = await crearClub(e, e.nombre(`Club de ensayo CP ${corto}`));
  const curso = await crearCurso(e, club, e.nombre(`Curso de ensayo CP ${corto}`));
  const integrante = await crearIntegrante(e, club, nombres, apellidos, curso);
  return { club, curso, integrante };
}

caso("CU-025-EE-1-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 025-1-2"));
  const integrante = await crearIntegrante(e, club, "Tamia", "Zurita Izurieta");
  const competencia = e.nombre("Competencia de ensayo CP 025-1-2");
  const participacionId = await participarEnCompetencia(e, integrante, competencia, e.nombre("Edición 025-1-2"));

  const emision = await e.paso(1, "elena", "POST", "/api/certificados", {
    cuerpo: { tipo: "PARTICIPACION_COMPETENCIA", participacionId },
  });
  const id = e.creado(emision, "/api/certificados");
  e.igual("estado", emision.datos.estado, "EMITIDO");
  const codigo = emision.datos.codigoVerificacion ?? "";
  e.comprobar("código de verificación", CODIGO_DE_VERIFICACION.test(codigo), "TIPI-XXXX-XXXX-XXXX", codigo);

  const descarga = await e.paso(2, "elena", "GET", "/api/certificados/{id}/pdf", { ruta: { id } });
  e.igual("tipo del archivo", descarga.tipo.split(";", 1)[0], "application/pdf");
  e.contiene("texto del PDF", await textoDelPdf(descarga.bytes), competencia);
});

caso("CU-025-EE-2-PP-1", async (e) => {
  const { curso, integrante } = await crearInscrito(e, "025-2-1", "Anahí", "Abad Narváez");
  const inscripcionCursoId = await terminarCurso(e, curso, integrante, "NO_APROBADO");

  const emision = await e.paso(1, "elena", "POST", "/api/certificados", { cuerpo: { tipo: "APROBACION_CURSO", inscripcionCursoId } });
  e.mensaje(
    emision,
    `El certificado de aprobación exige que el estudiante haya aprobado el curso «${curso.nombre}»; su resultado es NO_APROBADO.`,
  );

  const { datos } = await e.paso(2, "elena", "GET", "/api/certificados", { consulta: { estudianteId: integrante.id } });
  e.igual("certificados", datos.totalElementos, 0);
});

caso("CU-025-EE-2-PP-2", async (e) => {
  const { curso, integrante } = await crearInscrito(e, "025-2-2", "Saulo", "Freire Aguayo");

  const emision = await e.paso(1, "elena", "POST", "/api/certificados", {
    cuerpo: { tipo: "PARTICIPACION_CURSO", inscripcionCursoId: inscripcionEnCurso(integrante) },
  });
  e.mensaje(
    emision,
    `Solo se certifican cursos finalizados; la inscripción del estudiante en el curso «${curso.nombre}» está en estado ACTIVA.`,
  );

  const { datos } = await e.paso(2, "elena", "GET", "/api/certificados", { consulta: { estudianteId: integrante.id } });
  e.igual("certificados", datos.totalElementos, 0);
});

caso("CU-025-EE-3-PP-1", async (e) => {
  const { curso, integrante } = await crearInscrito(e, "025-3-1", "Kiara", "Loor Herdoíza");
  const inscripcionCursoId = await terminarCurso(e, curso, integrante, "APROBADO");
  const { codigoVerificacion } = await emitirCertificadoDeCurso(e, "APROBACION_CURSO", inscripcionCursoId);

  const emision = await e.paso(1, "elena", "POST", "/api/certificados", { cuerpo: { tipo: "APROBACION_CURSO", inscripcionCursoId } });
  e.mensaje(
    emision,
    `El estudiante ya tiene un certificado vigente de este tipo (${codigoVerificacion}). Anúlelo si necesita emitir uno nuevo.`,
  );

  const { datos } = await e.paso(2, "elena", "GET", "/api/certificados", { consulta: { estudianteId: integrante.id } });
  e.igual(
    "certificados",
    datos.contenido?.map((certificado) => [certificado.codigoVerificacion, certificado.estado]),
    [[codigoVerificacion, "EMITIDO"]],
  );
});

caso("CU-025-EE-4-PP-2", async (e) => {
  const { curso, integrante } = await crearInscrito(e, "025-4-2", "Zoe", "Ubilla Echeverría");
  const id = inscripcionEnCurso(integrante);

  const registro = await e.paso(1, "lucia", "PATCH", "/api/inscripciones-curso/{id}/resultado", {
    ruta: { id },
    cuerpo: { resultado: "APROBADO" },
  });
  e.mensaje(
    registro,
    `Solo se registra el resultado de quienes terminaron el curso; la inscripción en «${curso.nombre}» está en estado ACTIVA.`,
  );

  const { datos } = await e.paso(2, "lucia", "GET", "/api/cursos/{cursoId}/participantes", { ruta: { cursoId: curso.id } });
  e.igual(
    "resultado de la participante",
    datos.map(({ inscripcionCursoId, resultado }) => [inscripcionCursoId, resultado ?? null]),
    [[id, null]],
  );
});

caso("CU-025-EE-4-PP-3", async (e) => {
  const { curso, integrante } = await crearInscrito(e, "025-4-3", "Rafaela", "Andrade Landívar");
  const inscripcionCursoId = await terminarCurso(e, curso, integrante, "APROBADO");
  const certificado = await emitirCertificadoDeCurso(e, "APROBACION_CURSO", inscripcionCursoId);
  const cambiar = (paso: number) =>
    e.paso(paso, "lucia", "PATCH", "/api/inscripciones-curso/{id}/resultado", {
      ruta: { id: inscripcionCursoId },
      cuerpo: { resultado: "NO_APROBADO" },
    });

  const rechazado = await cambiar(1);
  e.mensaje(rechazado, "El estudiante tiene un certificado de aprobación vigente de este curso; anúlelo antes de cambiar el resultado.");
  const { datos: participantes } = await e.consultar("lucia", "GET", "/api/cursos/{cursoId}/participantes", { ruta: { cursoId: curso.id } });
  e.igual("resultado después del rechazo", participantes.map(({ resultado }) => resultado), ["APROBADO"]);

  const anulacion = await e.paso(2, "elena", "PATCH", "/api/certificados/{id}/anulacion", {
    ruta: { id: certificado.id },
    cuerpo: { motivo: "Se corrige la nota final" },
  });
  e.igual("estado del certificado", anulacion.datos.estado, "ANULADO");

  const aceptado = await cambiar(3);
  e.igual("resultado", aceptado.datos.resultado, "NO_APROBADO");
});
