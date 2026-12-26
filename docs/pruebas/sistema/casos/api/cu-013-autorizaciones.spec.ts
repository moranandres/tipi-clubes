import { archivoDeTamano, CINCO_MEGABYTES } from "../../apoyo/archivos.ts";
import { caso, type Caso } from "../../apoyo/caso.ts";
import { crearClub, crearEstudiante, crearHabilitado, crearIntegrante, REPRESENTANTE } from "../../apoyo/datos.ts";
import { fechaDe, hoy } from "../../apoyo/fechas.ts";

type Tipo = "PARTICIPACION" | "USO_IMAGEN";

async function consultarAutorizacion(e: Caso, estudianteId: number, tipo: Tipo) {
  const { datos } = await e.consultar("lucia", "GET", "/api/estudiantes/{estudianteId}/autorizaciones", { ruta: { estudianteId } });
  return datos.find((autorizacion) => autorizacion.tipo === tipo);
}

caso("CU-013-EE-4-PP-2", async (e) => {
  const { id: estudianteId } = await crearEstudiante(e, "Damián", "Valarezo Aguayo");

  const carga = await e.paso(1, "lucia", "POST", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}/documento", {
    ruta: { estudianteId, tipo: "USO_IMAGEN" },
    formulario: {},
    archivo: archivoDeTamano("grande-013-4-2.pdf", CINCO_MEGABYTES + 1),
  });
  e.mensaje(carga, "El archivo supera el tamaño máximo permitido de 5 MB.");

  const { datos } = await e.paso(2, "lucia", "GET", "/api/estudiantes/{estudianteId}/autorizaciones", { ruta: { estudianteId } });
  const autorizacion = datos.find(({ tipo }) => tipo === "USO_IMAGEN");
  e.igual("estado", autorizacion?.estado, "PENDIENTE");
  e.igual("tieneDocumento", autorizacion?.tieneDocumento, false);
});

caso("CU-013-EE-5-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 013-5-1"));
  const integrante = await crearIntegrante(e, club, "Violeta", "Balseca Herdoíza");

  const revocacion = await e.paso(1, "lucia", "PUT", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}", {
    ruta: { estudianteId: integrante.id, tipo: "PARTICIPACION" },
    cuerpo: {
      estado: "REVOCADA",
      observacion: "El representante retira el permiso por cambio de horario",
      representante: REPRESENTANTE,
    },
  });
  e.igual(
    "aviso",
    revocacion.datos.advertencia,
    "La autorización quedó revocada. El estudiante tiene 1 inscripción(es) activa(s) en clubes que deben tramitarse como retiro.",
  );

  const { datos } = await e.paso(2, "lucia", "GET", "/api/inscripciones", { consulta: { estudianteId: integrante.id } });
  e.igual("inscripciones", datos.contenido?.map(({ id, estado }) => [id, estado]), [[integrante.inscripcionId, "ACTIVA"]]);

  const autorizacion = await consultarAutorizacion(e, integrante.id, "PARTICIPACION");
  e.igual("estado de la autorización", autorizacion?.estado, "REVOCADA");
  e.igual("fecha de la revocación", fechaDe(new Date(autorizacion?.revocadoEn ?? 0)), hoy());
});

caso("CU-013-EE-5-PP-2", async (e) => {
  const { id: estudianteId } = await crearHabilitado(e, "Nahuel", "Guaranda Robalino");
  const previa = await consultarAutorizacion(e, estudianteId, "PARTICIPACION");

  const revocacion = await e.paso(1, "lucia", "PUT", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}", {
    ruta: { estudianteId, tipo: "PARTICIPACION" },
    cuerpo: { estado: "REVOCADA", observacion: "", representante: REPRESENTANTE },
  });
  e.mensaje(revocacion, "Indique en la observación el motivo de la revocación.");

  const { datos } = await e.paso(2, "lucia", "GET", "/api/estudiantes/{estudianteId}/autorizaciones", { ruta: { estudianteId } });
  const autorizacion = datos.find(({ tipo }) => tipo === "PARTICIPACION");
  e.igual("estado", autorizacion?.estado, "OTORGADA");
  e.igual("autorización", autorizacion, previa);
});
