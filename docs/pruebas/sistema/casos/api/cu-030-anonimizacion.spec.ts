import { caso } from "../../apoyo/caso.ts";
import { crearClub, crearIntegrante } from "../../apoyo/datos.ts";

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
