import type { Caso } from "../apoyo/caso.ts";
import { crearInstitucion, periodoVigente } from "../apoyo/datos.ts";
import { unaLinea, type Ventana } from "../apoyo/portal/ventana.ts";
import { defecto } from "./defecto.ts";

const PAGINAS = ["actividades", "asistencia", "avances", "certificados", "competencias", "evidencias", "evidencias/nueva", "proyectos"];
const SOLO_50 = "Solo se muestran los primeros 50 clubes.";
const CLUBES = 51;

interface Filtro {
  elegido: string;
  clubes: number;
  repetidos: number;
  aviso: string;
}

async function leerFiltros(v: Ventana, consulta: string): Promise<Record<string, Filtro>> {
  const leidos: Record<string, Filtro> = {};
  for (const pagina of PAGINAS) {
    await v.ir(`/portal/${pagina}${consulta}`);
    const filtro = v.contenido.getByRole("search").getByRole("combobox", { name: "Club", exact: true });
    await filtro.waitFor();
    leidos[pagina] = await filtro.evaluate((nodo) => {
      const lista = nodo as HTMLSelectElement;
      const valores = Array.from(lista.options, (opcion) => opcion.value).filter(Boolean);
      return {
        elegido: lista.selectedOptions[0]?.textContent ?? "",
        clubes: valores.length,
        repetidos: valores.length - new Set(valores).size,
        aviso: document.getElementById(lista.getAttribute("aria-describedby") ?? "")?.textContent ?? "",
      };
    });
    leidos[pagina].elegido = unaLinea(leidos[pagina].elegido);
  }
  return leidos;
}

function enTodas(filtro: Filtro): Record<string, Filtro> {
  return Object.fromEntries(PAGINAS.map((pagina) => [pagina, filtro]));
}

async function prepararClubes(e: Caso) {
  const { id: institucionId } = await crearInstitucion(e, "BUG-019", "09H97019");
  const docente = await e.previo("marina", "POST", "/api/docentes", { cuerpo: { institucionId, nombres: "Docente", apellidos: "De Ensayo" } });
  const { id: periodoId } = await periodoVigente(e);
  for (let numero = 1; numero <= CLUBES; numero += 1) {
    await e.previo("marina", "POST", "/api/clubes", {
      cuerpo: {
        institucionId,
        periodoId,
        docenteId: docente.id ?? 0,
        nombre: e.nombre(`Club de ensayo BUG-019 ${String(numero).padStart(2, "0")}`),
        objetivo: "Practicar robótica",
        cupoMaximo: 25,
        lugar: "Laboratorio",
      },
    });
  }
  const ofrecidos = await e.previo("marina", "GET", "/api/opciones/clubes", { consulta: { institucionId, limite: 50 } });
  const visibles = new Set(ofrecidos.opciones?.map(({ id }) => id));
  const { contenido = [] } = await e.previo("marina", "GET", "/api/clubes", { consulta: { institucionId, tamano: 100 } });
  const fuera = contenido.find(({ id }) => !visibles.has(id));
  const dentro = contenido.find(({ id }) => visibles.has(id));
  e.exigir(fuera !== undefined && dentro !== undefined, "un club queda fuera de los primeros 50");
  return { institucionId, fuera: { id: fuera?.id ?? 0, nombre: fuera?.nombre ?? "" }, dentro: { id: dentro?.id ?? 0, nombre: dentro?.nombre ?? "" } };
}

defecto(
  "BUG-019",
  "El filtro muestra el club elegido aunque no esté entre los primeros 50",
  [
    { cuenta: "marina", texto: "Abre las ocho páginas filtradas por un club que no está en la lista" },
    { cuenta: "marina", texto: "Abre las mismas páginas filtradas por un club que sí está" },
    { cuenta: "lucia", texto: "Abre las mismas páginas filtradas por un club de otra institución" },
  ],
  async (e) => {
    const { institucionId, fuera, dentro } = await prepararClubes(e);

    await e.enPantalla(1, "marina", async (v) => {
      e.igual(
        "filtro con un club que no está entre los primeros 50",
        await leerFiltros(v, `?institucion=${institucionId}&club=${fuera.id}`),
        enTodas({ elegido: fuera.nombre, clubes: 51, repetidos: 0, aviso: SOLO_50 }),
      );
    });

    await e.enPantalla(2, "marina", async (v) => {
      e.igual(
        "filtro con un club que está entre los primeros 50",
        await leerFiltros(v, `?institucion=${institucionId}&club=${dentro.id}`),
        enTodas({ elegido: dentro.nombre, clubes: 50, repetidos: 0, aviso: SOLO_50 }),
      );
    });

    await e.enPantalla(3, "lucia", async (v) => {
      const elegidos: Record<string, string> = {};
      const conNombre: string[] = [];
      for (const pagina of PAGINAS) {
        await v.ir(`/portal/${pagina}?club=${fuera.id}`);
        const filtro = v.contenido.getByRole("search").getByRole("combobox", { name: "Club", exact: true });
        await filtro.waitFor();
        elegidos[pagina] = await filtro.evaluate((nodo) => (nodo as HTMLSelectElement).selectedOptions[0]?.textContent ?? "");
        if ((await v.pagina.content()).includes(fuera.nombre)) {
          conNombre.push(pagina);
        }
      }
      e.igual("páginas que muestran el nombre de un club ajeno", conNombre, []);
      e.igual("filtro con un club ajeno", elegidos, Object.fromEntries(PAGINAS.map((pagina) => [pagina, "Club no disponible"])));
    });
  },
  5,
);
