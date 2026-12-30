import type { Caso } from "../apoyo/caso.ts";
import { claveAlAzar, crearInstitucion, periodoVigente } from "../apoyo/datos.ts";
import type { Ventana } from "../apoyo/portal/ventana.ts";
import { defecto } from "./defecto.ts";

const PAGINAS = ["actividades", "asistencia", "avances", "certificados", "competencias", "evidencias", "evidencias/nueva", "proyectos"];
const SOLO_50 = "Solo se muestran los primeros 50 clubes.";
const CON_INSTITUCION = `${SOLO_50} Elige una institución para acortar la lista.`;

async function descripcionDelFiltro(v: Ventana, consulta = ""): Promise<Record<string, string>> {
  const leidas: Record<string, string> = {};
  for (const pagina of PAGINAS) {
    await v.ir(`/portal/${pagina}${consulta}`);
    const filtro = v.contenido.getByRole("search").getByRole("combobox", { name: "Club", exact: true });
    await filtro.waitFor();
    leidas[pagina] = await filtro.evaluate((lista) =>
      (lista.getAttribute("aria-describedby") ?? "")
        .split(" ")
        .map((id) => document.getElementById(id)?.textContent ?? "")
        .join(" ")
        .trim(),
    );
  }
  return leidas;
}

function enTodas(texto: string): Record<string, string> {
  return Object.fromEntries(PAGINAS.map((pagina) => [pagina, texto]));
}

async function prepararInstitucion(e: Caso, corto: string, amie: string) {
  const { id: institucionId } = await crearInstitucion(e, corto, amie);
  const temporal = claveAlAzar();
  const definitiva = claveAlAzar();
  const usuario = e.usuario("responsable.bug002");
  const creada = await e.previo("marina", "POST", "/api/usuarios", {
    cuerpo: {
      username: usuario,
      email: `${usuario}@practica.tipi.test`,
      nombres: "Renata",
      apellidos: "Olvera",
      rolCodigo: "RESP_INSTITUCIONAL",
      institucionId,
      passwordTemporal: temporal,
    },
  });
  const cuenta = { id: creada.id ?? 0, usuario, clave: temporal, rol: "RESP_INSTITUCIONAL" };
  const { accessToken } = await e.previo(cuenta, "POST", "/api/auth/cambiar-password", {
    cuerpo: { passwordActual: temporal, passwordNueva: definitiva },
  });
  e.recordarSesion(usuario, accessToken);
  const responsable = { ...cuenta, clave: definitiva };
  const docente = await e.previo(responsable, "POST", "/api/docentes", {
    cuerpo: { institucionId, nombres: "Docente", apellidos: "De Ensayo" },
  });
  const { id: periodoId } = await periodoVigente(e);
  const crearClubes = async (desde: number, hasta: number) => {
    for (let numero = desde; numero <= hasta; numero += 1) {
      await e.previo(responsable, "POST", "/api/clubes", {
        cuerpo: {
          institucionId,
          periodoId,
          docenteId: docente.id ?? 0,
          nombre: e.nombre(`Club de ensayo BUG-002 ${String(numero).padStart(2, "0")}`),
          objetivo: "Practicar robótica",
          cupoMaximo: 25,
          lugar: "Laboratorio",
        },
      });
    }
  };
  return { institucionId, responsable, crearClubes };
}

defecto(
  "BUG-002",
  "Los filtros de club avisan cuando la lista no muestra todos",
  [
    { cuenta: "propia", texto: "Con 50 clubes en su institución, abre las ocho páginas con filtro de club" },
    { cuenta: "propia", texto: "Con 51 clubes, abre las mismas páginas" },
    { cuenta: "marina", texto: "Abre las mismas páginas sin elegir una institución" },
    { cuenta: "marina", texto: "Abre las mismas páginas con la institución de 51 clubes elegida" },
    { cuenta: "marina", texto: "Abre las mismas páginas con una institución de pocos clubes elegida" },
  ],
  async (e) => {
    const { institucionId, responsable, crearClubes } = await prepararInstitucion(e, "BUG-002", "09H97002");
    const { id: vacia } = await crearInstitucion(e, "BUG-002 sin clubes", "09H97003");
    await crearClubes(1, 50);

    await e.enPantalla(1, responsable, async (v) => {
      e.igual("descripción del filtro con 50 clubes", await descripcionDelFiltro(v), enTodas(""));
    });

    await crearClubes(51, 51);

    await e.enPantalla(2, responsable, async (v) => {
      e.igual("descripción del filtro con 51 clubes", await descripcionDelFiltro(v), enTodas(SOLO_50));
      const opciones = v.contenido.getByRole("combobox", { name: "Club", exact: true }).getByRole("option");
      e.igual("clubes en la lista", (await opciones.count()) - 1, 50);
      await v.muestra("aviso junto al filtro", v.contenido.getByText(SOLO_50, { exact: true }));
    });

    await e.enPantalla(3, "marina", async (v) => {
      e.igual("descripción del filtro sin institución", await descripcionDelFiltro(v), enTodas(CON_INSTITUCION));
    });

    await e.enPantalla(4, "marina", async (v) => {
      e.igual("descripción del filtro con la institución", await descripcionDelFiltro(v, `?institucion=${institucionId}`), enTodas(SOLO_50));
    });

    await e.enPantalla(5, "marina", async (v) => {
      e.igual("descripción del filtro con pocos clubes", await descripcionDelFiltro(v, `?institucion=${vacia}`), enTodas(""));
    });
  },
  5,
);
