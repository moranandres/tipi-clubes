import { archivoDeMuestra } from "../apoyo/archivos.ts";
import type { Caso } from "../apoyo/caso.ts";
import { esperarUnMomento } from "../apoyo/contenedores.ts";
import { crearClub, crearEjecutada, crearEvidencia } from "../apoyo/datos.ts";
import { Teclado } from "../apoyo/portal/teclado.ts";
import type { Ventana } from "../apoyo/portal/ventana.ts";
import { defecto } from "./defecto.ts";

const AVISO = "La evidencia se retiró y su archivo se eliminó del repositorio.";
const PRIMERA = "Robot en la pista";
const SEGUNDA = "Robot en el taller";
const REPOSO = 2_000;

type Contador = typeof globalThis & { anuncios?: number };

async function contarAnuncios(v: Ventana): Promise<void> {
  await v.pagina.evaluate((aviso) => {
    const contador = globalThis as Contador;
    contador.anuncios = 0;
    new MutationObserver((cambios) => {
      for (const { target, addedNodes } of cambios) {
        const region = (target instanceof Element ? target : target.parentElement)?.closest('[role="status"], [role="alert"], [aria-live]');
        if (region && Array.from(addedNodes).some((nodo) => nodo.textContent?.includes(aviso))) {
          contador.anuncios = (contador.anuncios ?? 0) + 1;
        }
      }
    }).observe(document.body, { subtree: true, childList: true, characterData: true });
  }, AVISO);
}

async function retirar(e: Caso, v: Ventana, titulo: string): Promise<void> {
  await contarAnuncios(v);
  await v.pulsar(v.boton(`Retirar ${titulo}`));
  await v.escribir("Motivo del retiro", "La imagen salió borrosa");
  await v.pulsar(v.boton("Sí, retirar"));
  await v.aviso(AVISO);
  await esperarUnMomento(REPOSO);
  const enfocado = await v.pagina.evaluate(() => {
    const activo = document.activeElement;
    return { etiqueta: activo?.tagName ?? "", titulo: activo?.closest("article")?.querySelector("h3")?.textContent?.trim() ?? "", visible: activo?.checkVisibility() ?? false };
  });
  e.igual("elemento con el foco dos segundos después", enfocado, { etiqueta: "ARTICLE", titulo, visible: true });
  e.igual("veces que se anuncia el aviso", await v.pagina.evaluate(() => (globalThis as Contador).anuncios), 1);
}

defecto(
  "BUG-022",
  "Al retirar una evidencia el foco se queda en su tarjeta y el aviso se anuncia una vez",
  [
    { cuenta: "lucia", texto: "Con el teclado, llega desde la lista y retira una evidencia" },
    { cuenta: "elena", texto: "Con el ratón, retira la otra evidencia" },
  ],
  async (e) => {
    const club = await crearClub(e, e.nombre("Club de ensayo BUG-022"));
    const tema = e.nombre("Sesión de ensayo BUG-022");
    const { id } = await crearEjecutada(e, club, tema);
    for (const [titulo, archivo] of [
      [PRIMERA, "foto-taller.jpg"],
      [SEGUNDA, "prototipo.png"],
    ] as const) {
      await crearEvidencia(e, id, { tipo: "FOTOGRAFIA", titulo, descripcion: titulo, sinEstudiantesIdentificables: true }, archivoDeMuestra(archivo));
    }
    const teclado = new Teclado();

    await e.enPantalla(
      1,
      "lucia",
      async (v) => {
        await v.ir("/portal/evidencias");
        await v.navegarEnLaLista(v.enlace(tema, v.pagina.getByRole("article", { name: PRIMERA, exact: true }).filter({ visible: true })));
        await retirar(e, v, PRIMERA);
        await v.pagina.keyboard.press("Tab");
        const siguiente = await v.pagina.evaluate(() => document.activeElement?.tagName ?? "");
        e.igual("el tabulador sigue desde la tarjeta", siguiente !== "BODY", true);
      },
      { mano: teclado },
    );

    await e.enPantalla(2, "elena", async (v) => {
      await v.ir(`/portal/evidencias/${id}`);
      await retirar(e, v, SEGUNDA);
    });
  },
);
