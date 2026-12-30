import { crearClub, crearHabilitado, solicitar, tomarEnRevision } from "../apoyo/datos.ts";
import { defecto } from "./defecto.ts";

defecto(
  "BUG-004",
  "«Autorizar sobrecupo» solo habla del club",
  [{ cuenta: "marina", texto: "Abre una solicitud en revisión y lee la opción «Autorizar sobrecupo»" }],
  async (e) => {
    const club = await crearClub(e, e.nombre("Club de ensayo BUG-004"));
    const estudiante = await crearHabilitado(e, "Renata", "Quimis Alvarado");
    const id = await solicitar(e, "lucia", estudiante, club);
    await tomarEnRevision(e, "marina", id);

    await e.enPantalla(1, "marina", async (v) => {
      await v.ir(`/portal/solicitudes/${id}`);
      const opcion = v.contenido.locator("label").filter({ hasText: "Autorizar sobrecupo" });
      await v.texto(
        "opción de sobrecupo",
        opcion,
        "Autorizar sobrecupo Solo si el club ya no tiene cupos. Debes justificarlo en la observación.",
      );
    });
  },
);
