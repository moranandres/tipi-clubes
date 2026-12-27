import { caso, type Caso } from "../../apoyo/caso.ts";
import {
  crearCatalogo,
  crearClub,
  crearCompetencia,
  crearHabilitado,
  crearIntegrante,
  docenteDe,
  inscribir,
  registrarParticipacion,
  revocarParticipacion,
  type CatalogoDePrueba,
  type Integrante,
} from "../../apoyo/datos.ts";
import { anioDeHoy, ayer, hoy } from "../../apoyo/fechas.ts";

function inscribirEnCompetencia(
  e: Caso,
  paso: number,
  quien: "lucia" | "ismael",
  { edicionId, categoriaId }: CatalogoDePrueba,
  integrante: Integrante,
  equipoNombre?: string,
) {
  return e.paso(paso, quien, "POST", "/api/participaciones-competencia", {
    cuerpo: { inscripcionId: integrante.inscripcionId, edicionId, categoriaId, ...(equipoNombre === undefined ? {} : { equipoNombre }) },
  });
}

caso("CU-024-EE-2-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 024-2-1"));
  const integrante = await crearIntegrante(e, club, "Nahuel", "Delgado Ordóñez");
  await revocarParticipacion(e, "elena", integrante);
  const catalogo = await crearCatalogo(e, e.nombre("Competencia de ensayo CP 024-2-1"), e.nombre("Edición 024-2-1"));

  const registro = await inscribirEnCompetencia(e, 1, "lucia", catalogo, integrante, e.nombre("Equipo 024-2-1"));
  e.mensaje(registro, "El estudiante no tiene la autorización de participación otorgada; regístrela antes de inscribirlo en una competencia.");

  const { datos } = await e.paso(2, "lucia", "GET", "/api/participaciones-competencia", {
    consulta: { competenciaId: catalogo.competenciaId },
  });
  e.igual("participaciones", datos.totalElementos, 0);

  const autorizaciones = await e.consultar("lucia", "GET", "/api/estudiantes/{estudianteId}/autorizaciones", {
    ruta: { estudianteId: integrante.id },
  });
  e.igual("autorización de participación", autorizaciones.datos.find(({ tipo }) => tipo === "PARTICIPACION")?.estado, "REVOCADA");
});

caso("CU-024-EE-3-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 024-3-1"));
  const integrante = await crearIntegrante(e, club, "Fausto", "Icaza Bermeo");
  const catalogo = await crearCatalogo(e, e.nombre("Competencia de ensayo CP 024-3-1"), e.nombre("Edición 024-3-1"));
  const primera = await registrarParticipacion(e, catalogo, integrante);

  const segunda = await inscribirEnCompetencia(e, 1, "lucia", catalogo, integrante);
  e.mensaje(segunda, "El estudiante ya tiene registrada una participación en esta categoría de la edición.");

  const { datos } = await e.paso(2, "lucia", "GET", "/api/participaciones-competencia", {
    consulta: { competenciaId: catalogo.competenciaId },
  });
  e.igual("participaciones", datos.contenido?.map((participacion) => ("id" in participacion ? participacion.id : null)), [primera]);
});

caso("CU-024-EE-4-PP-1", async (e) => {
  const clubDeLucia = await crearClub(e, e.nombre("Club de ensayo CP 024-4-1"));
  const clubDeIsmael = await crearClub(e, e.nombre("Club de ensayo CP 024-4-1 B"), { docenteId: await docenteDe(e, "ismael") });
  const carlota = await crearIntegrante(e, clubDeLucia, "Carlota", "Noboa Herdoíza");
  const damian = await inscribir(e, clubDeIsmael, await crearHabilitado(e, "Damián", "Espinel Landívar"), undefined, "ismael");
  const catalogo = await crearCatalogo(e, e.nombre("Competencia de ensayo CP 024-4-1"), e.nombre("Edición 024-4-1"));
  const primera = await registrarParticipacion(e, catalogo, carlota, "Circuito Nueve");

  await e.variante("Nombre ocupado", async () => {
    const registro = await inscribirEnCompetencia(e, 1, "ismael", catalogo, damian, "Circuito Nueve");
    e.mensaje(registro, "El equipo «Circuito Nueve» ya está registrado en esta edición y categoría por otro club.");
  });

  await e.variante("Nombre libre", async () => {
    const registro = await inscribirEnCompetencia(e, 2, "ismael", catalogo, damian, "Circuito Diez 024-4-1");
    const segunda = e.creado(registro, "/api/participaciones-competencia");
    e.igual("equipo y estudiante", [registro.datos.equipoNombre, registro.datos.estudianteId], ["Circuito Diez 024-4-1", damian.id]);
    const { datos } = await e.consultar("elena", "GET", "/api/participaciones-competencia", {
      consulta: { competenciaId: catalogo.competenciaId },
    });
    const guardadas = datos.contenido?.map((participacion) => ("id" in participacion ? participacion.id : null)).toSorted();
    e.igual("participaciones guardadas", guardadas, [primera, segunda].toSorted());
  });
});

caso("CU-024-EE-5-PP-2", async (e) => {
  const nombre = e.nombre("Competencia de ensayo CP 024-5-2");
  const id = await crearCompetencia(e, nombre);
  const repetir = async (paso: number, repetido: string) => {
    const registro = await e.paso(paso, "marina", "POST", "/api/competencias", { cuerpo: { nombre: repetido } });
    e.mensaje(registro, "Ya existe una competencia con ese nombre.");
  };

  await e.variante("Mismo nombre", () => repetir(1, nombre));
  await e.variante("Con mayúsculas", () => repetir(2, nombre.toUpperCase()));

  const { datos } = await e.paso(3, "marina", "GET", "/api/competencias", {});
  e.igual(
    "competencias con ese nombre",
    datos.filter((competencia) => competencia.nombre?.toLowerCase() === nombre.toLowerCase()).map((competencia) => competencia.id),
    [id],
  );
});

caso("CU-024-EE-5-PP-3", async (e) => {
  const competenciaId = await crearCompetencia(e, e.nombre("Competencia de ensayo CP 024-5-3"));
  const agregar = (paso: number, fechaFin: string) =>
    e.paso(paso, "marina", "POST", "/api/competencias/{competenciaId}/ediciones", {
      ruta: { competenciaId },
      cuerpo: { nombre: "Edición 024-5-3", anio: anioDeHoy(), fechaInicio: hoy(), fechaFin },
    });

  await e.variante("Fin anterior", async () => {
    e.mensaje(await agregar(1, ayer()), "La fecha de fin no puede ser anterior a la fecha de inicio.");
  });

  let id: number | undefined;
  await e.variante("Mismo día", async () => {
    const { datos } = await agregar(2, hoy());
    id = datos.id;
    e.igual("fechas de la edición", [datos.fechaInicio, datos.fechaFin], [hoy(), hoy()]);
  });

  const { datos } = await e.paso(3, "marina", "GET", "/api/competencias/{competenciaId}/ediciones", { ruta: { competenciaId } });
  e.igual("ediciones", datos.map((edicion) => edicion.id), [id]);
});
