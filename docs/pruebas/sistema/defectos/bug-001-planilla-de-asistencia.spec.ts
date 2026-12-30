import type { Caso } from "../apoyo/caso.ts";
import { crearClub, crearEjecutada, crearIntegrante, crearIntegrantes, registrarAsistencia, type Integrante } from "../apoyo/datos.ts";
import type { Ventana } from "../apoyo/portal/ventana.ts";
import { defecto } from "./defecto.ts";

const AVISO = "La asistencia guardada cambió mientras editabas. Tus marcas sin guardar se conservan; revísalas antes de guardar.";
const MOTIVO = "Se revisó la lista de la sesión";

function enPlanilla({ apellidos, nombres }: Integrante): string {
  return `${apellidos} ${nombres}`;
}

async function abrirPlanilla(v: Ventana, tema: string): Promise<void> {
  await v.abrirDelMenu("Asistencia");
  await v.navegarEnLaLista(v.enlace(`Pasar asistencia de la sesión ${tema}`));
  await v.contenido.getByRole("radiogroup").filter({ visible: true }).first().waitFor();
}

function grupoDe(v: Ventana, integrante: Integrante) {
  return v.contenido.getByRole("radiogroup", { name: enPlanilla(integrante), exact: true }).filter({ visible: true });
}

async function marcas(v: Ventana, integrantes: Integrante[]): Promise<(string | null)[]> {
  const leidas: (string | null)[] = [];
  for (const integrante of integrantes) {
    const grupo = grupoDe(v, integrante);
    if ((await grupo.count()) === 0) {
      leidas.push("no está en la planilla");
      continue;
    }
    const marcada = grupo.getByRole("radio", { checked: true });
    leidas.push((await marcada.count()) === 0 ? null : await marcada.inputValue());
  }
  return leidas;
}

async function preparar(e: Caso, personas: [nombres: string, apellidos: string][]) {
  const club = await crearClub(e, e.nombre(`Club de ensayo ${e.ficha.id}`));
  const integrantes = await crearIntegrantes(e, club, personas);
  const tema = e.nombre(`Sesión de ensayo ${e.ficha.id}`);
  const { id } = await crearEjecutada(e, club, tema);
  return { club, integrantes, tema, id };
}

defecto(
  "BUG-001-A",
  "La planilla muestra lo guardado al volver por el menú",
  [
    { cuenta: "lucia", texto: "Abre la planilla sin marcas y sale por el menú" },
    { cuenta: "lucia", texto: "Vuelve por el menú después de que otra sesión guardó la asistencia e inscribió a otro estudiante" },
  ],
  async (e) => {
    const { club, integrantes, tema, id } = await preparar(e, [
      ["Amparo", "Zurita Baque"],
      ["Benicio", "Yépez Loor"],
    ]);

    await e.enPantalla(1, "lucia", async (v) => {
      await abrirPlanilla(v, tema);
      e.igual("marcas al abrir", await marcas(v, integrantes), [null, null]);
      await v.abrirDelMenu("Asistencia");
    });

    const nuevo = await crearIntegrante(e, club, "Camilo", "Zavala Intriago");
    await registrarAsistencia(e, id, [
      { estudianteId: integrantes[0]?.id ?? 0, estado: "PRESENTE" },
      { estudianteId: integrantes[1]?.id ?? 0, estado: "JUSTIFICADO", observacion: "Cita médica" },
    ]);

    await e.enPantalla(2, "lucia", async (v) => {
      await abrirPlanilla(v, tema);
      e.igual("marcas al volver", await marcas(v, [...integrantes, nuevo]), ["PRESENTE", "JUSTIFICADO", null]);
      const observacion = v.contenido.getByLabel(`Observación de ${enPlanilla(integrantes[1] as Integrante)}`, { exact: true }).filter({ visible: true });
      e.igual("observación al volver", (await observacion.count()) === 1 ? await observacion.inputValue() : null, "Cita médica");
      await v.noMuestra("aviso de cambio ajeno", v.contenido.getByText(AVISO, { exact: true }));
    });
  },
);

defecto(
  "BUG-001-B",
  "La planilla conserva las marcas sin guardar y avisa si lo guardado cambió",
  [
    { cuenta: "lucia", texto: "Cambia una marca sin guardarla y sale por el menú" },
    { cuenta: "lucia", texto: "Vuelve cuando otra sesión cambió a otro estudiante" },
    { cuenta: "lucia", texto: "Vuelve cuando otra sesión cambió al mismo estudiante" },
    { cuenta: "lucia", texto: "Guarda la corrección" },
    { cuenta: "lucia", texto: "Sale y vuelve por el menú" },
  ],
  async (e) => {
    const { integrantes, tema, id } = await preparar(e, [
      ["Delfina", "Quimí Reyes"],
      ["Emiliano", "Ronquillo Vera"],
      ["Fiorella", "Suárez Ponce"],
    ]);
    const [primera, segundo, tercera] = integrantes as [Integrante, Integrante, Integrante];
    await registrarAsistencia(e, id, integrantes.map((integrante) => ({ estudianteId: integrante.id, estado: "PRESENTE" as const })));
    const corregir = (estudiante: Integrante, estado: "AUSENTE" | "ATRASADO") =>
      e.previo("lucia", "PUT", "/api/actividades/{id}/asistencia", {
        ruta: { id },
        cuerpo: { registros: [{ estudianteId: estudiante.id, estado }], motivoCorreccion: "Corrección desde otra sesión" },
      });

    await e.enPantalla(1, "lucia", async (v) => {
      await abrirPlanilla(v, tema);
      await v.mano.marcar(grupoDe(v, primera).getByRole("radio", { name: "Ausente", exact: true }));
      await v.escribir("Motivo de la corrección", MOTIVO);
      await v.abrirDelMenu("Asistencia");
    });

    await corregir(segundo, "ATRASADO");

    await e.enPantalla(2, "lucia", async (v) => {
      await abrirPlanilla(v, tema);
      e.igual("marcas", await marcas(v, integrantes), ["AUSENTE", "ATRASADO", "PRESENTE"]);
      e.igual("motivo escrito", await v.campo("Motivo de la corrección").inputValue(), MOTIVO);
      await v.noMuestra("aviso de cambio ajeno", v.contenido.getByText(AVISO, { exact: true }));
      await v.abrirDelMenu("Asistencia");
    });

    await corregir(primera, "ATRASADO");
    await corregir(tercera, "AUSENTE");

    await e.enPantalla(3, "lucia", async (v) => {
      await abrirPlanilla(v, tema);
      e.igual("marcas", await marcas(v, integrantes), ["AUSENTE", "ATRASADO", "AUSENTE"]);
      e.igual("motivo escrito", await v.campo("Motivo de la corrección").inputValue(), MOTIVO);
      await v.aviso(AVISO, v.contenido.getByRole("status"));
    });

    await e.enPantalla(4, "lucia", async (v) => {
      await v.pulsar(v.boton("Guardar corrección"));
      await v.boton("Guardar asistencia").waitFor();
      await v.quieta();
      e.igual("marcas", await marcas(v, integrantes), ["AUSENTE", "ATRASADO", "AUSENTE"]);
      await v.noMuestra("aviso de cambio ajeno", v.contenido.getByText(AVISO, { exact: true }));
      await v.noMuestra("marcas sin guardar", v.contenido.getByText("Corrección sin guardar", { exact: true }));
    });

    const { datos } = await e.consultar("lucia", "GET", "/api/actividades/{id}/asistencia", { ruta: { id } });
    const guardadas = new Map(datos.estudiantes?.map(({ estudianteId, estado }) => [estudianteId, estado]));
    e.igual("asistencia guardada", integrantes.map((integrante) => guardadas.get(integrante.id)), ["AUSENTE", "ATRASADO", "AUSENTE"]);

    await e.enPantalla(5, "lucia", async (v) => {
      await v.abrirDelMenu("Asistencia");
      await abrirPlanilla(v, tema);
      e.igual("marcas", await marcas(v, integrantes), ["AUSENTE", "ATRASADO", "AUSENTE"]);
      await v.noMuestra("aviso de cambio ajeno", v.contenido.getByText(AVISO, { exact: true }));
    });
  },
);
