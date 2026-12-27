import { caso } from "../../apoyo/caso.ts";
import { crearClub, crearEjecutada, crearIntegrantes } from "../../apoyo/datos.ts";
import type { Ventana } from "../../apoyo/portal/ventana.ts";

const INTEGRANTES: [nombres: string, apellidos: string][] = [
  ["Bastián", "Noboa Rosero"],
  ["Celeste", "Espinel Viteri"],
  ["Dilan", "Jaramillo Cañarte"],
  ["Eliana", "Palma Falcones"],
  ["Fausto", "Ubilla Izurieta"],
  ["Greta", "Andrade Merchán"],
  ["Horacio", "Figueroa Pazmiño"],
  ["Itzel", "Lara Segarra"],
  ["Jeremías", "Coronel Vallejo"],
  ["Kiara", "Hidalgo Burneo"],
  ["Leandro", "Naula Estrella"],
  ["Maitena", "Solórzano Herdoíza"],
];
const PRESENTES = 9;
const ESTADOS = ["PRESENTE", "ATRASADO", "AUSENTE", "JUSTIFICADO"] as const;
const EN_LA_PAGINA = { PRESENTE: "Presente", ATRASADO: "Atrasado", AUSENTE: "Ausente", JUSTIFICADO: "Justificado" };

async function abrirPlanilla(v: Ventana, tema: string): Promise<void> {
  await v.abrirDelMenu("Asistencia");
  await v.navegarEnLaLista(v.enlace(`Pasar asistencia de la sesión ${tema}`));
}

async function leerPlanilla(v: Ventana): Promise<Record<string, string | null>> {
  const grupos = v.pagina.getByRole("form", { name: "Planilla de asistencia" }).getByRole("radiogroup");
  await grupos.first().waitFor();
  const leidos: Record<string, string | null> = {};
  for (const grupo of await grupos.all()) {
    const nombre = await grupo.evaluate((elemento) => document.getElementById(elemento.getAttribute("aria-labelledby") ?? "")?.textContent);
    const marcada = grupo.getByRole("radio", { checked: true });
    leidos[nombre?.trim() ?? ""] = (await marcada.count()) === 0 ? null : await marcada.inputValue();
  }
  return leidos;
}

caso("CU-020-EE-1-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 020-1-1"));
  const integrantes = await crearIntegrantes(e, club, INTEGRANTES);
  const tema = e.nombre("Sesión de ensayo CP 020-1-1");
  const { id } = await crearEjecutada(e, club, tema);
  const enPlanilla = integrantes.map(({ nombres, apellidos }) => `${apellidos} ${nombres}`);
  const registros = integrantes.map((integrante, indice) => {
    const estado = indice < PRESENTES ? "PRESENTE" : ESTADOS[indice - PRESENTES + 1];
    return { estudianteId: integrante.id, estado: estado ?? "PRESENTE", ...(estado === "JUSTIFICADO" ? { observacion: "Cita médica" } : {}) };
  });

  await e.enPantalla(1, "lucia", async (v) => {
    await abrirPlanilla(v, tema);
    e.igual("planilla sin valores", await leerPlanilla(v), Object.fromEntries(enPlanilla.toSorted().map((nombre) => [nombre, null])));
  });

  const { datos } = await e.paso(2, "lucia", "PUT", "/api/actividades/{id}/asistencia", { ruta: { id }, cuerpo: { registros } });
  e.igual("porcentajeAsistencia", datos.porcentajeAsistencia, 90.9);

  await e.enPantalla(3, "lucia", async (v) => {
    await abrirPlanilla(v, tema);
    const esperada = Object.fromEntries(enPlanilla.map((nombre, indice) => [nombre, registros[indice]?.estado ?? null]));
    e.igual("planilla guardada", await leerPlanilla(v), esperada);
    await v.muestra("valor marcado en la página", v.contenido.getByText(EN_LA_PAGINA.JUSTIFICADO, { exact: true }));
    const observacion = v.campo(`Observación de ${enPlanilla.at(-1)}`);
    e.igual("observación de la justificación", (await observacion.count()) === 1 ? await observacion.inputValue() : null, "Cita médica");
  });

  const guardada = await e.consultar("lucia", "GET", "/api/actividades/{id}/asistencia", { ruta: { id } });
  e.igual("registros guardados", guardada.datos.registrados, INTEGRANTES.length);

  const auditoria = await e.paso(4, "marina", "GET", "/api/auditoria", { consulta: { accion: "ASISTENCIA_REGISTRADA", entidadId: id } });
  e.auditoria(auditoria, "ASISTENCIA_REGISTRADA", "lucia");
});
