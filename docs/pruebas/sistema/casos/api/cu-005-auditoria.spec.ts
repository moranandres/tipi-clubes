import { caso } from "../../apoyo/caso.ts";
import { amieLibre } from "../../apoyo/datos.ts";
import { ayer, fechaDe, hoy } from "../../apoyo/fechas.ts";

caso("CU-005-EE-1-PP-1", async (e) => {
  const institucion = {
    codigoAmie: await amieLibre(e, "09H99820"),
    nombre: e.nombre("Unidad Educativa de Ensayo CP 005-1-1"),
    provincia: "Guayas",
    canton: "Guayaquil",
  };
  const { id = 0 } = await e.previo("marina", "POST", "/api/instituciones", {
    cuerpo: { ...institucion, telefono: "042000001" },
  });
  for (const telefono of ["042000002", "042000003"]) {
    await e.previo("marina", "PUT", "/api/instituciones/{id}", { ruta: { id }, cuerpo: { ...institucion, telefono } });
  }
  const filtros = { accion: "INSTITUCION_ACTUALIZADA", entidad: "INSTITUCION", entidadId: id, pagina: 0, tamano: 20 };

  const { datos } = await e.paso(1, "marina", "GET", "/api/auditoria", { consulta: { ...filtros, desde: hoy(), hasta: hoy() } });
  e.igual("registros", datos.totalElementos, 2);
  e.igual("página y tamaño", [datos.pagina, datos.tamano], [0, 20]);
  const [primero, segundo] = datos.contenido ?? [];
  e.contiene("cambio del primer registro", primero?.detalle, "'042000002' -> '042000003'");
  e.contiene("cambio del segundo registro", segundo?.detalle, "'042000001' -> '042000002'");
  e.comprobar(
    "orden de los registros",
    Date.parse(primero?.fecha ?? "") >= Date.parse(segundo?.fecha ?? ""),
    "del más reciente al más antiguo",
    [primero?.fecha, segundo?.fecha],
  );
  e.igual("persona del primer registro", primero?.identificador, "mferrer");
  e.igual("fecha del primer registro", fechaDe(new Date(primero?.fecha ?? 0)), hoy());
  e.igual("dirección IP del primer registro", primero?.ip, e.ip);

  const deAyer = await e.paso(2, "marina", "GET", "/api/auditoria", { consulta: { ...filtros, desde: ayer(), hasta: ayer() } });
  e.igual("registros de ayer", deAyer.datos.totalElementos, 0);
});

caso("CU-005-EE-3-PP-2", async (e) => {
  const respuesta = await e.paso(1, "nadia", "GET", "/api/auditoria", {});
  e.igual("tamaño del contenido", respuesta.bytes.length, 0);

  await e.pasoManual(2, async () => {
    const pagina = `${e.ensayo.portal}/portal/auditoria`;
    const cerrada = await e.abrirPagina(pagina, false);
    e.comprobar("redirección del portal", cerrada.codigo >= 300 && cerrada.codigo < 400, "entre 300 y 399", cerrada.codigo);
    e.igual("destino de la redirección", new URL(cerrada.destino).pathname, "/login");

    const ingreso = await e.abrirPagina(pagina, true);
    e.igual("código de la página de ingreso", ingreso.codigo, 200);
    e.igual("dirección final", new URL(ingreso.destino).pathname, "/login");
    e.igual("título «Acceso al portal»", /<h1[^>]*>Acceso al portal/.test(ingreso.contenido), true);
  });
});
