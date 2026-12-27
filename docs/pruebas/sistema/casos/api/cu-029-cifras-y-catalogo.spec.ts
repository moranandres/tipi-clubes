import { caso } from "../../apoyo/caso.ts";
import { esperarCifrasVencidas, RUTA_DE_LAS_CIFRAS } from "../../apoyo/cifras.ts";
import { esperarHasta } from "../../apoyo/contenedores.ts";
import { amieLibre, dejarSinPeriodo } from "../../apoyo/datos.ts";

const CLUB_QUE_NO_EXISTE = 999999999;
const UN_MINUTO = 60_000;

caso(
  "CU-029-EE-2-PP-1",
  async (e) => {
    const nombre = e.nombre("Unidad Educativa de Ensayo CP 029-2-1");
    await esperarCifrasVencidas(e);
    const codigoAmie = await amieLibre(e, "09H99830");
    const primeraConsulta = Date.now();

    const primera = await e.paso(1, "nadia", "GET", RUTA_DE_LAS_CIFRAS, {});

    const institucion = await e.paso(2, "marina", "POST", "/api/instituciones", {
      cuerpo: { nombre, codigoAmie, provincia: "Guayas", canton: "Guayaquil" },
    });
    e.creado(institucion, "/api/instituciones");

    await esperarHasta(primeraConsulta + UN_MINUTO);
    const segunda = await e.desdeOtroEquipo(() => e.paso(3, "nadia", "GET", RUTA_DE_LAS_CIFRAS, {}));
    e.igual("totales y hora de actualizadoEn", segunda.datos, primera.datos);
    e.comprobar("hora de actualizadoEn", primera.datos.actualizadoEn !== undefined, "presente", primera.datos.actualizadoEn);
  },
  10,
);

caso("CU-029-EE-4-PP-2", async (e) => {
  const club = await e.paso(1, "diego", "GET", "/api/catalogo/clubes/{id}", { ruta: { id: CLUB_QUE_NO_EXISTE } });
  e.mensaje(club, "Club no encontrado.");
});

caso("CU-029-EE-5-PP-1", async (e) => {
  await e.previo("diego", "GET", "/api/auth/me", {});
  const periodoId = await dejarSinPeriodo(e);

  const sinPeriodo = await e.paso(1, "diego", "GET", "/api/catalogo/instituciones", {});
  e.mensaje(sinPeriodo, "No hay un período académico activo; indique el período a consultar con periodoId.");

  const conPeriodo = await e.paso(2, "diego", "GET", "/api/catalogo/instituciones", { consulta: { periodoId } });
  e.comprobar("lista de instituciones", conPeriodo.datos.length >= 10, "10 o más", conPeriodo.datos.length);
});


