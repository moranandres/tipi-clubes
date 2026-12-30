import { archivoDeMuestra } from "../apoyo/archivos.ts";
import type { Caso } from "../apoyo/caso.ts";
import { crearClub, crearEjecutada, crearEvidencia, crearIntegrante, otorgarAutorizacion } from "../apoyo/datos.ts";
import { contrasteInsuficiente, contrasteMasBajo, revisarEnLosDosTemas } from "../apoyo/portal/accesibilidad.ts";
import type { Ventana } from "../apoyo/portal/ventana.ts";
import { defecto } from "./defecto.ts";

const RETIRADA = "Robot seguidor de línea en la mesa del laboratorio";
const ACTIVA = "Robot en la pista";
const ANCHOS = [1280, 1366, 1536, 390];

async function medirContraste(e: Caso, v: Ventana, pantalla: string): Promise<void> {
  const medidos: unknown[] = [];
  await revisarEnLosDosTemas(v, pantalla, true, async (revisada) => {
    medidos.push(contrasteMasBajo(revisada));
    e.igual(`${pantalla}, textos con poco contraste en el tema ${revisada.tema === "light" ? "claro" : "oscuro"}`, contrasteInsuficiente(revisada), []);
  });
  e.guardarArchivo(`contraste en ${pantalla}.json`, `${JSON.stringify(medidos, null, 2)}\n`);
}

async function medirDesbordes(e: Caso, v: Ventana, pantalla: string): Promise<void> {
  const previa = v.pagina.viewportSize() ?? { width: 1280, height: 800 };
  for (const width of ANCHOS) {
    await v.pagina.setViewportSize({ width, height: previa.height });
    await v.quieta();
    const fuera = await v.pagina.getByRole("article").filter({ visible: true }).evaluateAll((tarjetas) =>
      tarjetas.flatMap((tarjeta) => {
        const estilo = getComputedStyle(tarjeta);
        const caja = tarjeta.getBoundingClientRect();
        const derecha = caja.right - Number.parseFloat(estilo.paddingRight) + 0.5;
        return Array.from(tarjeta.querySelectorAll("p, h3, span:not(.sr-only)"))
          .filter((texto) => texto.getBoundingClientRect().right > derecha)
          .map((texto) => texto.textContent?.trim() ?? "");
      }),
    );
    e.igual(`${pantalla}, textos fuera de su tarjeta con ${width} píxeles de ancho`, fuera, []);
  }
  await v.pagina.setViewportSize({ width: 1280, height: previa.height });
  await v.pagina.getByRole("article", { name: RETIRADA, exact: true }).filter({ visible: true }).first().scrollIntoViewIfNeeded();
  await v.capturar(`${pantalla} con 1280 píxeles de ancho`);
  await v.pagina.setViewportSize(previa);
}

defecto(
  "BUG-018",
  "La tarjeta de una evidencia retirada se lee en los dos temas y su fecha no se sale",
  [
    { cuenta: "lucia", texto: "Abre la sesión con una evidencia retirada y otra activa" },
    { cuenta: "lucia", texto: "Filtra la lista de evidencias por las retiradas" },
  ],
  async (e) => {
    const club = await crearClub(e, e.nombre("Club de ensayo BUG-018"));
    const integrante = await crearIntegrante(e, club, "Leonela", "Zamora Quimí");
    await otorgarAutorizacion(e, integrante.id, "USO_IMAGEN");
    const { id } = await crearEjecutada(e, club, e.nombre("Sesión de ensayo BUG-018"));
    const retirada = await crearEvidencia(
      e,
      id,
      { tipo: "FOTOGRAFIA", titulo: RETIRADA, descripcion: "El robot completó la pista en la última práctica.", estudianteIds: [integrante.id] },
      archivoDeMuestra("foto-taller.jpg"),
    );
    await crearEvidencia(
      e,
      id,
      { tipo: "FOTOGRAFIA", titulo: ACTIVA, descripcion: "El robot en la pista.", sinEstudiantesIdentificables: true },
      archivoDeMuestra("prototipo.png"),
    );
    await e.previo("lucia", "POST", "/api/evidencias/{id}/retiro", { ruta: { id: retirada.id ?? 0 }, cuerpo: { motivo: "La imagen salió borrosa" } });
    const tarjeta = (v: Ventana, titulo: string) => v.pagina.getByRole("article", { name: titulo, exact: true }).filter({ visible: true });

    await e.enPantalla(1, "lucia", async (v) => {
      await v.ir(`/portal/evidencias/${id}`);
      await v.muestra("texto que indica el retiro", tarjeta(v, RETIRADA).getByText("Fotografía retirada", { exact: true }));
      const fondo = (titulo: string) => tarjeta(v, titulo).evaluate((nodo) => getComputedStyle(nodo).backgroundColor);
      e.igual("la retirada se distingue de la activa por su fondo", (await fondo(RETIRADA)) !== (await fondo(ACTIVA)), true);
      await medirContraste(e, v, "Evidencias de la sesión");
      await medirDesbordes(e, v, "Evidencias de la sesión");
    });

    await e.enPantalla(2, "lucia", async (v) => {
      await v.ir("/portal/evidencias?estado=RETIRADA");
      await tarjeta(v, RETIRADA).first().waitFor();
      await medirContraste(e, v, "Lista de retiradas");
      await medirDesbordes(e, v, "Lista de retiradas");
    });
  },
);
