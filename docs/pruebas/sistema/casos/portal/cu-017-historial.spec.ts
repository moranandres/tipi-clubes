import { caso } from "../../apoyo/caso.ts";
import { solo } from "../../apoyo/datos.ts";

const NOMBRE = "Quiñónez Vera Valeria Sofía";
const CLUB = "Club de robótica Práctica 01";
const CURSO_APROBADO = "Introducción a la programación por bloques";
const CURSO_EN_MARCHA = "Robótica con mBot";

caso("CU-017-EE-2-PP-1", async (e) => {
  const busqueda = await e.paso(1, "elena", "GET", "/api/estudiantes", { consulta: { q: "Quiñónez Vera" } });
  e.igual("estudiantes encontradas", busqueda.datos.totalElementos, 1);
  const { id = 0 } = solo(busqueda.datos.contenido, "la estudiante Valeria Sofía Quiñónez Vera");

  const { datos } = await e.paso(2, "elena", "GET", "/api/estudiantes/{id}/historial", { ruta: { id } });
  e.igual("alcance", datos.alcance, "COMPLETO");
  e.igual("clubes activos", datos.resumen?.clubesActivos, 1);
  e.igual("cursos aprobados y en marcha", [datos.resumen?.cursosAprobados, datos.resumen?.cursosEnMarcha], [1, 1]);
  const cursos = datos.clubes?.flatMap((club) => club.cursos ?? []) ?? [];
  e.igual("resultado del curso terminado", cursos.find(({ cursoNombre }) => cursoNombre === CURSO_APROBADO)?.resultado, "APROBADO");
  e.igual("estado del curso en marcha", cursos.find(({ cursoNombre }) => cursoNombre === CURSO_EN_MARCHA)?.estado, "ACTIVA");

  await e.enPantalla(3, "elena", async (v) => {
    await v.abrirDelMenu("Historial del estudiante");
    await v.buscar("Buscar por nombre o código", "Quiñónez Vera");
    await v.navegar(v.enlace(`Ver historial de ${NOMBRE}`));
    const historial = v.pagina.getByRole("region", { name: "Historial", exact: true });
    await historial.scrollIntoViewIfNeeded();
    for (const titulo of ["Clubes e inscripciones", "Movimientos"]) {
      await v.muestra(titulo, historial.getByRole("heading", { name: titulo, exact: true }));
    }
    await v.muestra("resumen del historial", historial.getByText(/^Participa en el proyecto desde el /));
    const movimientos = historial.getByRole("listitem").filter({ has: v.pagina.getByRole("time") });
    for (const texto of [
      `Ingresó al club «${CLUB}»`,
      `Se inscribió en el curso «${CURSO_APROBADO}»`,
      `Se inscribió en el curso «${CURSO_EN_MARCHA}»`,
    ]) {
      await v.muestra(`movimiento ${texto}`, movimientos.filter({ hasText: texto }));
    }
    const fechas = await movimientos.getByRole("time").evaluateAll((elementos) => elementos.map((elemento) => elemento.getAttribute("datetime") ?? ""));
    const enOrden = [fechas.toSorted(), fechas.toSorted().toReversed()].some((orden) => orden.join() === fechas.join());
    e.comprobar("movimientos ordenados por fecha", fechas.length > 0 && enOrden, "por fecha", fechas);
  });
});
