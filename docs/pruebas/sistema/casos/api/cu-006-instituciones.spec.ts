import { caso } from "../../apoyo/caso.ts";
import { amieLibre, crearCuenta, crearInstitucion, institucionDePractica } from "../../apoyo/datos.ts";
import { ayer, hoy } from "../../apoyo/fechas.ts";

const CUENTA_NO_ADMITIDA = "El usuario debe tener el rol RESP_INSTITUCIONAL y pertenecer a esta institución.";
const EN_GUAYAQUIL = { provincia: "Guayas", canton: "Guayaquil" };

caso("CU-006-EE-1-PP-1", async (e) => {
  const codigoAmie = await amieLibre(e, "09H99821");
  const nombre = e.nombre("Unidad Educativa de Ensayo CP 006-1-1");

  const registro = await e.paso(1, "marina", "POST", "/api/instituciones", {
    cuerpo: { codigoAmie, nombre, zona: "Zona 8", ...EN_GUAYAQUIL, estadoAdhesion: "ADHERIDA", fechaAdhesion: ayer() },
  });
  const id = e.creado(registro, "/api/instituciones");

  const busqueda = await e.paso(2, "marina", "GET", "/api/instituciones", { consulta: { q: nombre } });
  e.igual("instituciones con ese nombre", busqueda.datos.totalElementos, 1);
  const encontrada = busqueda.datos.contenido?.[0];
  e.igual("número de la institución", encontrada?.id, id);
  e.igual("código AMIE", encontrada?.codigoAmie, codigoAmie);
  e.igual("estado de adhesión", encontrada?.estadoAdhesion, "ADHERIDA");
  e.igual("fecha de adhesión", encontrada?.fechaAdhesion, ayer());
  e.igual("zona, provincia y cantón", [encontrada?.zona, encontrada?.provincia, encontrada?.canton], ["Zona 8", "Guayas", "Guayaquil"]);

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "INSTITUCION_CREADA", entidadId: id },
  });
  e.auditoria(auditoria, "INSTITUCION_CREADA", "marina");

  const docentes = await e.consultar("marina", "GET", "/api/docentes", { consulta: { institucionId: id } });
  e.igual("docentes de la institución", docentes.datos.totalElementos, 0);
  const clubes = await e.consultar("marina", "GET", "/api/clubes", { consulta: { institucionId: id } });
  e.igual("clubes de la institución", clubes.datos.totalElementos, 0);
});

caso("CU-006-EE-1-PP-2", async (e) => {
  const nombre = e.nombre("Unidad Educativa de Ensayo CP 006-1-2");
  const previas = await e.previo("marina", "GET", "/api/instituciones", { consulta: { q: nombre } });
  e.exigir(previas.totalElementos === 0, `no existe ninguna institución llamada «${nombre}»`);

  const intentos = [
    { paso: 1, valor: "Con siete caracteres", codigoAmie: "09H9981" },
    { paso: 2, valor: "Con nueve caracteres", codigoAmie: "09H998111" },
    { paso: 3, valor: "Sin la letra", codigoAmie: "09999811" },
  ];
  for (const { paso, valor, codigoAmie } of intentos) {
    await e.variante(valor, async () => {
      const registro = await e.paso(paso, "marina", "POST", "/api/instituciones", {
        cuerpo: { codigoAmie, nombre, ...EN_GUAYAQUIL },
      });
      e.campoInvalido(registro, "codigoAmie", "Formato de AMIE inválido (ejemplo: 09H00001)");
    });
  }

  const busqueda = await e.paso(4, "marina", "GET", "/api/instituciones", { consulta: { q: nombre } });
  e.igual("instituciones guardadas", busqueda.datos.totalElementos, 0);
});

caso("CU-006-EE-2-PP-1", async (e) => {
  const codigoAmie = "09H99801";
  const nombre = e.nombre("Unidad Educativa de Ensayo CP 006-2-1");
  const previas = await e.previo("marina", "GET", "/api/instituciones", { consulta: { q: codigoAmie } });
  const practica = previas.contenido?.[0];
  e.exigir(
    previas.totalElementos === 1 && practica?.nombre === "Unidad Educativa Fiscal de Práctica 01",
    `la Práctica 01 tiene el código ${codigoAmie}`,
  );
  const deHoy = { accion: "INSTITUCION_CREADA", usuario: e.usuarioDe("marina"), desde: hoy(), hasta: hoy() };
  const registrosPrevios = await e.previo("marina", "GET", "/api/auditoria", { consulta: deHoy });

  const registro = await e.paso(1, "marina", "POST", "/api/instituciones", {
    cuerpo: { codigoAmie, nombre, ...EN_GUAYAQUIL },
  });
  e.mensaje(registro, "Ya existe una institución con el código AMIE 09H99801.");

  const porNombre = await e.paso(2, "marina", "GET", "/api/instituciones", { consulta: { q: nombre } });
  e.igual("instituciones guardadas", porNombre.datos.totalElementos, 0);

  const porCodigo = await e.paso(3, "marina", "GET", "/api/instituciones", { consulta: { q: codigoAmie } });
  e.igual("instituciones con el código", porCodigo.datos.contenido, [practica]);

  const registros = await e.consultar("marina", "GET", "/api/auditoria", { consulta: deHoy });
  e.igual("registros INSTITUCION_CREADA", registros.datos.totalElementos, registrosPrevios.totalElementos);
});

caso("CU-006-EE-3-PP-1", async (e) => {
  const { id, datos } = await crearInstitucion(e, "006-3-1", "09H99823");
  const previa = await e.previo("marina", "GET", "/api/instituciones/{id}", { ruta: { id } });
  e.exigir(previa.estadoAdhesion === "PENDIENTE" && previa.fechaAdhesion === undefined, "la institución está Pendiente y sin fecha de adhesión");

  const cambio = await e.paso(1, "marina", "PUT", "/api/instituciones/{id}", {
    ruta: { id },
    cuerpo: { ...datos, estadoAdhesion: "ADHERIDA", fechaAdhesion: hoy() },
  });
  e.igual("institución actualizada", cambio.datos, { ...previa, estadoAdhesion: "ADHERIDA", fechaAdhesion: hoy() });

  const auditoria = await e.paso(2, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "INSTITUCION_ACTUALIZADA", entidadId: id },
  });
  e.auditoria(auditoria, "INSTITUCION_ACTUALIZADA", "marina", "'PENDIENTE' -> 'ADHERIDA'");
});

caso("CU-006-EE-3-PP-2", async (e) => {
  const { id, datos } = await crearInstitucion(e, "006-3-2", "09H99824");
  const previa = await e.previo("marina", "GET", "/api/instituciones/{id}", { ruta: { id } });

  const cambio = await e.paso(1, "marina", "PUT", "/api/instituciones/{id}", {
    ruta: { id },
    cuerpo: { ...datos, estadoAdhesion: "ADHERIDA" },
  });
  e.mensaje(cambio, "La fecha de adhesión es obligatoria cuando el estado es ADHERIDA.");

  const actual = await e.paso(2, "marina", "GET", "/api/instituciones/{id}", { ruta: { id } });
  e.igual("estado de adhesión", actual.datos.estadoAdhesion, "PENDIENTE");
  e.igual("institución", actual.datos, previa);
});

caso("CU-006-EE-3-PP-3", async (e) => {
  const { id, datos } = await crearInstitucion(e, "006-3-3", "09H99825");
  const practica = await institucionDePractica(e, 1);
  e.exigir(practica.codigoAmie === "09H99801", "la Práctica 01 tiene el código 09H99801");

  const cambio = await e.paso(1, "marina", "PUT", "/api/instituciones/{id}", {
    ruta: { id },
    cuerpo: { ...datos, codigoAmie: "09H99801" },
  });
  e.mensaje(cambio, "Ya existe otra institución con el código AMIE 09H99801.");

  const actual = await e.paso(2, "marina", "GET", "/api/instituciones/{id}", { ruta: { id } });
  e.igual("código AMIE", actual.datos.codigoAmie, datos.codigoAmie);
  e.igual("Práctica 01", await institucionDePractica(e, 1), practica);
});

caso("CU-006-EE-4-PP-1", async (e) => {
  const { id } = await crearInstitucion(e, "006-4-1", "09H99826");
  const cuenta = await crearCuenta(e, "oscar", e.usuario("omedina.cp006-4-1"), { institucionId: id });
  const persona = await e.previo("marina", "GET", "/api/usuarios/{id}", { ruta: { id: cuenta.id } });
  e.exigir(persona.nombres === "Óscar" && persona.apellidos === "Medina", "la cuenta está a nombre de Óscar Medina");

  const asignacion = await e.paso(1, "marina", "PUT", "/api/instituciones/{id}/responsable", {
    ruta: { id },
    cuerpo: { usuarioId: cuenta.id },
  });
  e.igual("responsable", asignacion.datos.responsableId, cuenta.id);

  const actual = await e.paso(2, "marina", "GET", "/api/instituciones/{id}", { ruta: { id } });
  e.igual("responsable", actual.datos.responsableId, cuenta.id);

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "INSTITUCION_RESPONSABLE_ASIGNADO", entidadId: id },
  });
  e.auditoria(auditoria, "INSTITUCION_RESPONSABLE_ASIGNADO", "marina", String(cuenta.id));
});

caso("CU-006-EE-4-PP-2", async (e) => {
  const { id } = await crearInstitucion(e, "006-4-2", "09H99827");
  const oscar = await crearCuenta(e, "oscar", e.usuario("omedina.cp006-4-2"), { institucionId: id });
  const ivan = await crearCuenta(e, "ivan", e.usuario("iarboleda.cp006-4-2"), { institucionId: id });
  const elena = await e.previo("elena", "GET", "/api/auth/me", {});
  await e.previo("marina", "PUT", "/api/instituciones/{id}/responsable", { ruta: { id }, cuerpo: { usuarioId: oscar.id } });

  const intentos = [
    { paso: 1, valor: "Otro rol", usuarioId: ivan.id },
    { paso: 2, valor: "Otra institución", usuarioId: elena.id ?? 0 },
  ];
  for (const { paso, valor, usuarioId } of intentos) {
    await e.variante(valor, async () => {
      const asignacion = await e.paso(paso, "marina", "PUT", "/api/instituciones/{id}/responsable", {
        ruta: { id },
        cuerpo: { usuarioId },
      });
      e.mensaje(asignacion, CUENTA_NO_ADMITIDA);
    });
  }

  const actual = await e.paso(3, "marina", "GET", "/api/instituciones/{id}", { ruta: { id } });
  e.igual("responsable", actual.datos.responsableId, oscar.id);
});

caso("CU-006-EE-4-PP-3", async (e) => {
  const { id } = await crearInstitucion(e, "006-4-3", "09H99828");
  const cuenta = await crearCuenta(e, "oscar", e.usuario("omedina.cp006-4-3"), { institucionId: id });
  await e.previo("marina", "PATCH", "/api/usuarios/{id}/estado", { ruta: { id: cuenta.id }, cuerpo: { activo: false } });

  const asignacion = await e.paso(1, "marina", "PUT", "/api/instituciones/{id}/responsable", {
    ruta: { id },
    cuerpo: { usuarioId: cuenta.id },
  });
  e.mensaje(asignacion, "El usuario indicado está inactivo.");

  const actual = await e.paso(2, "marina", "GET", "/api/instituciones/{id}", { ruta: { id } });
  e.igual("responsable", actual.datos.responsableId, undefined);
});

caso("CU-006-EE-5-PP-1", async (e) => {
  const { id, datos } = await crearInstitucion(e, "006-5-1", "09H99829", { direccion: "Calle Primera 100" });
  const cuenta = await crearCuenta(e, "elena", e.usuario("ecardenas.cp006-5-1"), { institucionId: id });
  await e.previo("marina", "PUT", "/api/instituciones/{id}/responsable", { ruta: { id }, cuerpo: { usuarioId: cuenta.id } });
  const contacto = {
    direccion: "Avenida Segunda 200",
    telefono: "042000651",
    correoContacto: "contacto.006-5-1@practica.tipi.test",
    autoridadNombre: "Julia Paredes Mite",
    autoridadCargo: "Rectora",
  };
  const loDelContacto = (institucion: Partial<typeof contacto>) =>
    Object.fromEntries(Object.keys(contacto).map((campo) => [campo, institucion[campo as keyof typeof contacto]]));

  const cambio = await e.paso(1, cuenta, "PUT", "/api/instituciones/{id}/contacto", { ruta: { id }, cuerpo: contacto });
  e.igual("datos de contacto", loDelContacto(cambio.datos), contacto);

  const actual = await e.paso(2, cuenta, "GET", "/api/instituciones/{id}", { ruta: { id } });
  e.igual("datos de contacto", loDelContacto(actual.datos), contacto);
  e.igual("nombre y código AMIE", [actual.datos.nombre, actual.datos.codigoAmie], [datos.nombre, datos.codigoAmie]);

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "INSTITUCION_CONTACTO_ACTUALIZADO", entidadId: id },
  });
  e.auditoria(auditoria, "INSTITUCION_CONTACTO_ACTUALIZADO", cuenta, "'Calle Primera 100' -> 'Avenida Segunda 200'");
});

caso("CU-006-EE-5-PP-2", async (e) => {
  const practica = await institucionDePractica(e, 2);

  const cambio = await e.paso(1, "elena", "PUT", "/api/instituciones/{id}/contacto", {
    ruta: { id: practica.id },
    cuerpo: { direccion: "Avenida Ajena 652" },
  });
  e.mensaje(cambio, "No tiene permisos sobre esta institución.");

  const actual = await e.paso(2, "marina", "GET", "/api/instituciones/{id}", { ruta: { id: practica.id } });
  e.igual("dirección", actual.datos.direccion, practica.direccion);
  e.igual("Práctica 02", actual.datos, practica);
});
