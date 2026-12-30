import type { Caso } from "../apoyo/caso.ts";
import { crearClub, crearEjecutada, crearIntegrantes, registrarAsistencia, type Integrante } from "../apoyo/datos.ts";
import type { Ventana } from "../apoyo/portal/ventana.ts";
import { defecto } from "./defecto.ts";

const AVISO = "La asistencia guardada cambió mientras editabas. Tus marcas sin guardar se conservan; revísalas antes de guardar.";
const SIN_CAMBIOS = "No hay cambios por guardar.";
const MOTIVO_AJENO = "Corrección desde otra sesión";
const PRIMER_MOTIVO = "Se revisó la lista de la sesión";
const SEGUNDO_MOTIVO = "Llegó con retraso";

type Estado = "PRESENTE" | "ATRASADO" | "AUSENTE";

async function abrirPlanilla(v: Ventana, tema: string): Promise<void> {
  await v.abrirDelMenu("Asistencia");
  await v.navegarEnLaLista(v.enlace(`Pasar asistencia de la sesión ${tema}`));
  await v.contenido.getByRole("radiogroup").filter({ visible: true }).first().waitFor();
}

function grupoDe(v: Ventana, { apellidos, nombres }: Integrante) {
  return v.contenido.getByRole("radiogroup", { name: `${apellidos} ${nombres}`, exact: true }).filter({ visible: true });
}

function marcar(v: Ventana, integrante: Integrante, opcion: "Presente" | "Atrasado" | "Ausente"): Promise<void> {
  return v.mano.marcar(grupoDe(v, integrante).getByRole("radio", { name: opcion, exact: true }));
}

async function marcas(v: Ventana, integrantes: Integrante[]): Promise<(string | null)[]> {
  const leidas: (string | null)[] = [];
  for (const integrante of integrantes) {
    const marcada = grupoDe(v, integrante).getByRole("radio", { checked: true });
    leidas.push((await marcada.count()) === 0 ? null : await marcada.inputValue());
  }
  return leidas;
}

async function preparar(e: Caso, personas: [nombres: string, apellidos: string][]) {
  const club = await crearClub(e, e.nombre(`Club de ensayo ${e.ficha.id}`));
  const integrantes = (await crearIntegrantes(e, club, personas)) as [Integrante, Integrante, Integrante];
  const tema = e.nombre(`Sesión de ensayo ${e.ficha.id}`);
  const { id } = await crearEjecutada(e, club, tema);
  const guardada = async () => {
    const { datos } = await e.consultar("lucia", "GET", "/api/actividades/{id}/asistencia", { ruta: { id } });
    const estados = new Map(datos.estudiantes?.map(({ estudianteId, estado }) => [estudianteId, estado]));
    return integrantes.map((integrante) => estados.get(integrante.id) ?? null);
  };
  const correcciones = async () => {
    const { datos } = await e.consultar("lucia", "GET", "/api/actividades/{id}/asistencia/correcciones", { ruta: { id } });
    return integrantes.map((integrante) =>
      datos
        .map((correccion) => correccion as { estudianteId?: number; estadoAnterior?: Estado; estadoNuevo?: Estado; motivo?: string })
        .filter(({ estudianteId }) => estudianteId === integrante.id)
        .map(({ estadoAnterior, estadoNuevo, motivo }) => `${estadoAnterior} a ${estadoNuevo}: ${motivo}`),
    );
  };
  return { integrantes, tema, id, guardada, correcciones };
}

defecto(
  "BUG-020-A",
  "Al corregir a un estudiante se conserva lo que otra sesión corrigió en otro",
  [
    { cuenta: "lucia", texto: "Abre la planilla registrada y guarda sin cambiar nada" },
    { cuenta: "lucia", texto: "Corrige a un estudiante, con su motivo, después de que otra sesión corrigió a otro" },
    { cuenta: "lucia", texto: "Corrige a un tercero sin salir de la página" },
  ],
  async (e) => {
    const { integrantes, tema, id, guardada, correcciones } = await preparar(e, [
      ["Noelia", "Quimí Reyes"],
      ["Olmedo", "Ronquillo Vera"],
      ["Priscila", "Suárez Ponce"],
    ]);
    const [primera, segundo, tercera] = integrantes;
    await registrarAsistencia(e, id, integrantes.map((integrante) => ({ estudianteId: integrante.id, estado: "PRESENTE" as const })));

    await e.enPantalla(1, "lucia", async (v) => {
      await abrirPlanilla(v, tema);
      const pedidos: string[] = [];
      v.pagina.on("request", (pedido) => {
        if (pedido.method() === "POST") {
          pedidos.push(pedido.url());
        }
      });
      await v.pulsar(v.boton("Guardar asistencia"));
      await v.aviso(SIN_CAMBIOS);
      e.igual("pedidos enviados sin cambios", pedidos.length, 0);
    });

    await e.previo("lucia", "PUT", "/api/actividades/{id}/asistencia", {
      ruta: { id },
      cuerpo: { registros: [{ estudianteId: segundo.id, estado: "ATRASADO" }], motivoCorreccion: MOTIVO_AJENO },
    });

    await e.enPantalla(2, "lucia", async (v) => {
      await marcar(v, primera, "Ausente");
      await v.escribir("Motivo de la corrección", PRIMER_MOTIVO);
      await v.pulsar(v.boton("Guardar corrección"));
      await v.boton("Guardar asistencia").waitFor();
      await v.quieta();
      e.igual("marcas en la página", await marcas(v, integrantes), ["AUSENTE", "ATRASADO", "PRESENTE"]);
      await v.noMuestra("aviso de cambio ajeno", v.contenido.getByText(AVISO, { exact: true }));
      await v.noMuestra("marcas sin guardar", v.contenido.getByText("Corrección sin guardar", { exact: true }));
    });
    e.igual("asistencia guardada", await guardada(), ["AUSENTE", "ATRASADO", "PRESENTE"]);
    e.igual("correcciones de cada estudiante", await correcciones(), [
      [`PRESENTE a AUSENTE: ${PRIMER_MOTIVO}`],
      [`PRESENTE a ATRASADO: ${MOTIVO_AJENO}`],
      [],
    ]);

    await e.enPantalla(3, "lucia", async (v) => {
      await marcar(v, tercera, "Atrasado");
      await v.escribir("Motivo de la corrección", SEGUNDO_MOTIVO);
      await v.pulsar(v.boton("Guardar corrección"));
      await v.boton("Guardar asistencia").waitFor();
      await v.quieta();
      e.igual("marcas en la página", await marcas(v, integrantes), ["AUSENTE", "ATRASADO", "ATRASADO"]);
    });
    e.igual("asistencia guardada", await guardada(), ["AUSENTE", "ATRASADO", "ATRASADO"]);
    e.igual("correcciones de cada estudiante", await correcciones(), [
      [`PRESENTE a AUSENTE: ${PRIMER_MOTIVO}`],
      [`PRESENTE a ATRASADO: ${MOTIVO_AJENO}`],
      [`PRESENTE a ATRASADO: ${SEGUNDO_MOTIVO}`],
    ]);
  },
  4,
);

defecto(
  "BUG-020-B",
  "El primer registro no reemplaza sin aviso lo que otra sesión ya guardó",
  [
    { cuenta: "lucia", texto: "Abre la planilla sin registrar y guarda sin marcar a nadie" },
    { cuenta: "lucia", texto: "Marca «Presentes los que faltan» y guarda cuando otra sesión ya registró a un ausente" },
    { cuenta: "lucia", texto: "Devuelve la marca del ausente y termina de guardar" },
  ],
  async (e) => {
    const { integrantes, tema, id, guardada, correcciones } = await preparar(e, [
      ["Queta", "Tumbaco Rivas"],
      ["Rómulo", "Urdiales Soto"],
      ["Selena", "Villón Tapia"],
    ]);
    const [, segundo] = integrantes;

    await e.enPantalla(1, "lucia", async (v) => {
      await abrirPlanilla(v, tema);
      e.igual("marcas al abrir", await marcas(v, integrantes), [null, null, null]);
      await v.pulsar(v.boton("Guardar asistencia"));
      await v.aviso("Marca la asistencia de al menos un estudiante.");
    });

    await registrarAsistencia(e, id, [{ estudianteId: segundo.id, estado: "AUSENTE" }]);

    await e.enPantalla(2, "lucia", async (v) => {
      await v.pulsar(v.boton("Presentes los que faltan"));
      await v.pulsar(v.boton("Guardar asistencia"));
      await v.aviso(AVISO, v.contenido.getByRole("status"));
      e.igual("marcas conservadas", await marcas(v, integrantes), ["PRESENTE", "PRESENTE", "PRESENTE"]);
      await v.muestra("motivo pedido", v.campo("Motivo de la corrección"));
    });
    e.igual("asistencia guardada", await guardada(), [null, "AUSENTE", null]);

    await e.enPantalla(3, "lucia", async (v) => {
      await marcar(v, segundo, "Ausente");
      await v.pulsar(v.boton("Guardar asistencia"));
      await v.avisoQueEmpieza("La asistencia quedó guardada: 2 presentes, 0 atrasados, 1 ausente");
      e.igual("marcas en la página", await marcas(v, integrantes), ["PRESENTE", "AUSENTE", "PRESENTE"]);
      await v.noMuestra("aviso de cambio ajeno", v.contenido.getByText(AVISO, { exact: true }));
    });
    e.igual("asistencia guardada", await guardada(), ["PRESENTE", "AUSENTE", "PRESENTE"]);
    e.igual("correcciones de cada estudiante", await correcciones(), [[], [], []]);
  },
  4,
);
