import { archivoDeMuestra } from "../apoyo/archivos.ts";
import { crearClub, crearEjecutada, crearEvidencia, crearIntegrante, crearIntegrantes, otorgarAutorizacion, registrarAsistencia, REPRESENTANTE } from "../apoyo/datos.ts";
import { contrasteInsuficiente, contrasteMasBajo, revisarEnLosDosTemas } from "../apoyo/portal/accesibilidad.ts";
import type { Ventana } from "../apoyo/portal/ventana.ts";
import type { Caso } from "../apoyo/caso.ts";
import { defecto } from "./defecto.ts";

const ESTADOS = ["PRESENTE", "ATRASADO", "AUSENTE", "JUSTIFICADO"] as const;

async function medir(e: Caso, v: Ventana, pantalla: string): Promise<void> {
  const medidos: unknown[] = [];
  await revisarEnLosDosTemas(v, pantalla, true, async (revisada) => {
    medidos.push(contrasteMasBajo(revisada));
    e.igual(`textos con poco contraste en el tema ${revisada.tema === "light" ? "claro" : "oscuro"}`, contrasteInsuficiente(revisada), []);
  });
  e.guardarArchivo("contraste.json", `${JSON.stringify(medidos, null, 2)}\n`);
}

defecto(
  "BUG-007-A",
  "Las cuatro marcas de la planilla se leen en los dos temas",
  [{ cuenta: "lucia", texto: "Abre una planilla con Presente, Atrasado, Ausente y Justificado marcados" }],
  async (e) => {
    const club = await crearClub(e, e.nombre("Club de ensayo BUG-007-A"));
    const integrantes = await crearIntegrantes(e, club, [
      ["Gael", "Toala Pincay"],
      ["Hanna", "Ubidia Cueva"],
      ["Isaías", "Villón Mero"],
      ["Jimena", "Wong Carrera"],
    ]);
    const { id } = await crearEjecutada(e, club, e.nombre("Sesión de ensayo BUG-007-A"));
    await registrarAsistencia(
      e,
      id,
      integrantes.map((integrante, indice) => {
        const estado = ESTADOS[indice] ?? "PRESENTE";
        return { estudianteId: integrante.id, estado, ...(estado === "JUSTIFICADO" ? { observacion: "Cita médica" } : {}) };
      }),
    );

    await e.enPantalla(1, "lucia", async (v) => {
      await v.ir(`/portal/asistencia/${id}`);
      const marcadas = v.contenido.getByRole("radio", { checked: true });
      await marcadas.first().waitFor({ state: "attached" });
      e.igual("marcas de la planilla", (await marcadas.evaluateAll((opciones) => opciones.map((opcion) => (opcion as HTMLInputElement).value))).toSorted(), [...ESTADOS].toSorted());
      await medir(e, v, "Planilla con las cuatro marcas");
    });
  },
);

defecto(
  "BUG-007-B",
  "El nombre del estudiante sin autorización de imagen se lee en los dos temas",
  [{ cuenta: "lucia", texto: "Abre las evidencias de la sesión con una fotografía cuyo permiso de imagen se revocó" }],
  async (e) => {
    const club = await crearClub(e, e.nombre("Club de ensayo BUG-007-B"));
    const integrante = await crearIntegrante(e, club, "Kevin", "Ycaza Moreira");
    await otorgarAutorizacion(e, integrante.id, "USO_IMAGEN");
    const { id } = await crearEjecutada(e, club, e.nombre("Sesión de ensayo BUG-007-B"));
    await crearEvidencia(
      e,
      id,
      { tipo: "FOTOGRAFIA", titulo: "Robot en la mesa", descripcion: "Robot en la mesa", estudianteIds: [integrante.id] },
      archivoDeMuestra("foto-taller.jpg"),
    );
    await e.previo("lucia", "PUT", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}", {
      ruta: { estudianteId: integrante.id, tipo: "USO_IMAGEN" },
      cuerpo: { estado: "REVOCADA", observacion: "El representante retira el permiso", representante: REPRESENTANTE },
    });

    await e.enPantalla(1, "lucia", async (v) => {
      await v.ir(`/portal/evidencias/${id}`);
      await v.muestra("estudiante sin autorización de imagen", v.contenido.getByText(", autorización de imagen no vigente"));
      await medir(e, v, "Fotografía sin autorización vigente");
    });
  },
);
