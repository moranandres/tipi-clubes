import type { Locator } from "@playwright/test";
import { archivoDeMuestra } from "../apoyo/archivos.ts";
import type { Caso } from "../apoyo/caso.ts";
import { crearClub, crearEjecutada, crearEvidencia } from "../apoyo/datos.ts";
import { esperarUnMomento } from "../apoyo/contenedores.ts";
import type { Ventana } from "../apoyo/portal/ventana.ts";
import { defecto } from "./defecto.ts";

const AVISO = "La evidencia se retiró y su archivo se eliminó del repositorio.";
const RETIRADA = "Robot en la pista";
const ACTIVA = "Robot en el taller";
const REPOSO = 2_000;

type Region = HTMLElement & { previa?: boolean };

function tarjeta(v: Ventana, titulo: string): Locator {
  return v.pagina.getByRole("article", { name: titulo, exact: true }).filter({ visible: true });
}

async function botonesDe(v: Ventana, titulo: string): Promise<number> {
  await tarjeta(v, titulo).waitFor();
  return tarjeta(v, titulo).getByRole("button").count();
}

async function preparar(e: Caso) {
  const club = await crearClub(e, e.nombre("Club de ensayo BUG-005"));
  const tema = e.nombre("Sesión de ensayo BUG-005");
  const { id } = await crearEjecutada(e, club, tema);
  for (const [titulo, archivo] of [
    [RETIRADA, "foto-taller.jpg"],
    [ACTIVA, "prototipo.png"],
  ] as const) {
    await crearEvidencia(e, id, { tipo: "FOTOGRAFIA", titulo, descripcion: titulo, sinEstudiantesIdentificables: true }, archivoDeMuestra(archivo));
  }
  return tema;
}

defecto(
  "BUG-005",
  "El aviso al retirar una evidencia sigue a la vista y se anuncia",
  [
    { cuenta: "lucia", texto: "Retira una evidencia y lee el aviso" },
    { cuenta: "lucia", texto: "Sale por el menú y vuelve a la misma sesión" },
  ],
  async (e) => {
    const tema = await preparar(e);
    const abrir = async (v: Ventana) => {
      await v.abrirDelMenu("Evidencias");
      await v.navegarEnLaLista(v.enlace(tema, tarjeta(v, ACTIVA)));
    };

    await e.enPantalla(1, "lucia", async (v) => {
      await abrir(v);
      await v.pulsar(v.boton(`Retirar ${RETIRADA}`));
      await v.escribir("Motivo del retiro", "La imagen salió borrosa");
      await v.contenido.getByRole("status").evaluateAll((regiones) => regiones.forEach((region) => ((region as Region).previa = true)));
      await v.pulsar(v.boton("Sí, retirar"));
      await v.aviso(AVISO);
      await esperarUnMomento(REPOSO);
      const region = v.contenido.getByRole("status").filter({ hasText: AVISO, visible: true });
      e.igual("regiones con el aviso, dos segundos después", await region.count(), 1);
      e.igual("la región ya estaba antes de retirar", await region.evaluateAll((regiones) => regiones.map((nodo) => (nodo as Region).previa === true)), [true]);
      e.igual("botones de la evidencia retirada", await botonesDe(v, RETIRADA), 0);
      e.igual("botones de la otra evidencia", (await botonesDe(v, ACTIVA)) > 0, true);
    });

    await e.enPantalla(2, "lucia", async (v) => {
      await abrir(v);
      e.igual("botones de la evidencia retirada al volver", await botonesDe(v, RETIRADA), 0);
      await v.noMuestra("aviso al volver", v.contenido.getByText(AVISO, { exact: true }));
    });
  },
);
