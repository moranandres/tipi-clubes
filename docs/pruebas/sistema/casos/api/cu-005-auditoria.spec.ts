import { caso } from "../../apoyo/caso.ts";
import { amieLibre, crearDocente, institucionDe } from "../../apoyo/datos.ts";
import { ayer, fechaDe, hoy } from "../../apoyo/fechas.ts";

const RESERVADO = "(reservado)";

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

caso("CU-005-EE-2-PP-1", async (e) => {
  const identificador = e.usuario("nadie.005-2-1");
  const rechazo = await e.consultar("nadia", "POST", "/api/auth/login", { cuerpo: { identificador, password: "Incorrecta2026" } });
  e.exigir(rechazo.codigo === 401, `el ingreso de ${identificador} se rechazó`);

  const antes = `antes.${e.usuario("005-2-1")}@practica.tipi.test`;
  const ahora = `ahora.${e.usuario("005-2-1")}@practica.tipi.test`;
  const datosDelDocente = { institucionId: await institucionDe(e), nombres: "Docente", apellidos: e.nombre("005-2-1") };
  const docenteId = await crearDocente(e, datosDelDocente.apellidos, antes);
  await e.previo("elena", "PUT", "/api/docentes/{id}", { ruta: { id: docenteId }, cuerpo: { ...datosDelDocente, correo: ahora } });

  const busquedaA = { accion: "LOGIN_FALLIDO", desde: hoy() };
  const busquedaB = { accion: "DOCENTE_ACTUALIZADO", entidad: "DOCENTE", entidadId: docenteId };
  const completa = await e.previo("marina", "GET", "/api/auditoria", { consulta: { ...busquedaA, usuario: identificador } });
  const numero = completa.contenido?.[0]?.id;
  e.exigir(completa.totalElementos === 1, "quedó un registro del ingreso rechazado");

  await e.variante("Búsqueda A", async () => {
    const { datos } = await e.paso(1, "diego", "GET", "/api/auditoria", { consulta: busquedaA });
    const asientos = datos.contenido ?? [];
    const asiento = asientos.find(({ id }) => id === numero);
    e.igual("identificador e ip del registro", [asiento?.identificador, asiento?.ip], [RESERVADO, RESERVADO]);
    e.igual("direcciones IP de la página", [...new Set(asientos.map(({ ip }) => ip))], [RESERVADO]);
    e.igual(
      "identificadores de cuentas que no existen",
      [...new Set(asientos.filter(({ usuarioId }) => usuarioId === undefined).map((registro) => registro.identificador))],
      [RESERVADO],
    );
  });

  await e.variante("Búsqueda B", async () => {
    const deDiego = await e.paso(2, "diego", "GET", "/api/auditoria", { consulta: busquedaB });
    e.igual("registros", deDiego.datos.totalElementos, 1);
    const [depurado] = deDiego.datos.contenido ?? [];
    e.contiene("detalle del registro", depurado?.detalle, `correo: ${RESERVADO}`);
    const texto = deDiego.bytes.toString("utf8");
    e.igual("direcciones de correo en la respuesta", [texto.includes(antes), texto.includes(ahora)], [false, false]);

    const deMarina = await e.paso(3, "marina", "GET", "/api/auditoria", { consulta: busquedaB });
    e.igual("número del registro", deMarina.datos.contenido?.[0]?.id, depurado?.id);
    e.auditoria(deMarina, "DOCENTE_ACTUALIZADO", "elena", antes, ahora);
  });
});

caso("CU-005-EE-3-PP-1", async (e) => {
  const respuesta = await e.paso(1, "lucia", "GET", "/api/auditoria", { consulta: { pagina: 0, tamano: 20 } });
  e.mensaje(respuesta, "No tiene permisos para realizar esta acción.");

  await e.enPantalla(2, "lucia", async (v) => {
    await v.ir("/portal/auditoria");
    await v.muestra("aviso de la página", v.contenido.getByRole("alert"));
    await v.noMuestra("tablas de registros", v.contenido.getByRole("table"));
    const texto = await v.contenido.innerText();
    const { datos } = await e.consultar("marina", "GET", "/api/auditoria", {});
    const acciones = [...new Set(datos.contenido?.map(({ accion }) => accion ?? ""))];
    e.igual("acciones de la auditoría en la página", acciones.filter((accion) => texto.includes(accion)), []);
  });
});
