import { caso, type Caso } from "../../apoyo/caso.ts";
import { institucionDePractica } from "../../apoyo/datos.ts";
import { fechaDe, sumarDias } from "../../apoyo/fechas.ts";

const PRACTICA = "Unidad Educativa Fiscal de Práctica";
const BUSQUEDA = { q: PRACTICA, canton: "Guayaquil", estado: "ADHERIDA" } as const;
const INSTITUCIONES_DE_PRACTICA = 10;
const DIAS_DESDE_LA_ADHESION = 130;
const SIN_PERMISOS = "No tiene permisos sobre esta institución.";

const nombresDePractica = Array.from(
  { length: INSTITUCIONES_DE_PRACTICA },
  (_, indice) => `${PRACTICA} ${String(indice + 1).padStart(2, "0")}`,
);

async function exigirPracticas(e: Caso): Promise<void> {
  const { totalElementos } = await e.previo("marina", "GET", "/api/instituciones", { consulta: BUSQUEDA });
  e.exigir(totalElementos === INSTITUCIONES_DE_PRACTICA, "existen las diez instituciones de práctica, adheridas y de Guayaquil");
}

caso("CU-007-EE-1-PP-1", async (e) => {
  await exigirPracticas(e);

  const { datos } = await e.paso(1, "tomas", "GET", "/api/instituciones", { consulta: { ...BUSQUEDA, pagina: 0, tamano: 20 } });
  e.igual("instituciones encontradas", datos.contenido?.map(({ nombre }) => nombre), nombresDePractica);
  e.igual("total", datos.totalElementos, INSTITUCIONES_DE_PRACTICA);

  const { id = 0 } = datos.contenido?.[0] ?? {};
  const practica = await e.paso(2, "tomas", "GET", "/api/instituciones/{id}", { ruta: { id } });
  e.igual("nombre", practica.datos.nombre, nombresDePractica[0]);
  const carga = fechaDe(new Date(e.ensayo.montado));
  e.igual("fecha de adhesión", practica.datos.fechaAdhesion, sumarDias(carga, -DIAS_DESDE_LA_ADHESION));
});

caso("CU-007-EE-1-PP-2", async (e) => {
  await exigirPracticas(e);
  const { institucionId } = await e.previo("lucia", "GET", "/api/auth/me", {});

  const { datos } = await e.paso(1, "lucia", "GET", "/api/instituciones", { consulta: BUSQUEDA });
  e.igual("total", datos.totalElementos, 1);
  e.igual(
    "instituciones encontradas",
    datos.contenido?.map(({ id, nombre }) => ({ id, nombre })),
    [{ id: institucionId, nombre: nombresDePractica[0] }],
  );
});

caso("CU-007-EE-1-PP-3", async (e) => {
  const { totalElementos: anotadas } = await e.previo("tomas", "GET", "/api/instituciones", { consulta: { q: "" } });
  const intentos = [
    { paso: 1, valor: "Condición siempre cierta", q: "' OR '1'='1" },
    { paso: 2, valor: "Orden de borrado", q: "x'; DROP TABLE instituciones; --" },
  ];
  for (const { paso, valor, q } of intentos) {
    await e.variante(valor, async () => {
      const { datos } = await e.paso(paso, "tomas", "GET", "/api/instituciones", { consulta: { q } });
      e.igual("instituciones encontradas", [datos.totalElementos, datos.contenido?.length], [0, 0]);
    });
  }

  const { datos } = await e.paso(3, "tomas", "GET", "/api/instituciones", { consulta: { q: "" } });
  e.igual("total de instituciones", datos.totalElementos, anotadas);
});

caso("CU-007-EE-2-PP-1", async (e) => {
  const { id, codigoAmie = "", nombre = "" } = await institucionDePractica(e, 2);

  const respuesta = await e.paso(1, "lucia", "GET", "/api/instituciones/{id}", { ruta: { id } });
  e.mensaje(respuesta, SIN_PERMISOS);
  e.igual("datos de la institución", [respuesta.datos.nombre, respuesta.datos.codigoAmie], [undefined, undefined]);

  await e.enPantalla(2, "lucia", async (v) => {
    await v.ir(`/portal/instituciones/${id}`);
    await v.aviso("No tienes acceso a este registro");
    const texto = await v.pagina.locator("body").innerText();
    e.igual("nombre y código AMIE en la página", [texto.includes(nombre), texto.includes(codigoAmie)], [false, false]);
  });
});

caso("CU-007-EE-3-PP-1", async (e) => {
  const respuesta = await e.paso(1, "tomas", "GET", "/api/instituciones/{id}", { ruta: { id: 99_999_999 } });
  e.mensaje(respuesta, "Institución no encontrada.");
});
