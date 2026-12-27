import { archivoDeMuestra, archivoDeTamano, CINCO_MEGABYTES, documentoDeWord } from "../../apoyo/archivos.ts";
import { caso, type Caso } from "../../apoyo/caso.ts";
import { crearClub, crearEstudiante, crearHabilitado, crearIntegrante, REPRESENTANTE, type Estudiante } from "../../apoyo/datos.ts";
import { fechaDe, hoy } from "../../apoyo/fechas.ts";

type Tipo = "PARTICIPACION" | "USO_IMAGEN";

async function consultarAutorizacion(e: Caso, estudianteId: number, tipo: Tipo) {
  const { datos } = await e.consultar("lucia", "GET", "/api/estudiantes/{estudianteId}/autorizaciones", { ruta: { estudianteId } });
  return datos.find((autorizacion) => autorizacion.tipo === tipo);
}

const DOCUMENTO = "informe-sesion.pdf";

function cargarDocumento(e: Caso, estudianteId: number, tipo: Tipo) {
  return e.previo("lucia", "POST", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}/documento", {
    ruta: { estudianteId, tipo },
    formulario: {},
    archivo: archivoDeMuestra(DOCUMENTO),
  });
}

async function crearRevocado(e: Caso, nombres: string, apellidos: string): Promise<Estudiante> {
  const estudiante = await crearEstudiante(e, nombres, apellidos);
  const ruta = { estudianteId: estudiante.id, tipo: "PARTICIPACION" } as const;
  await cargarDocumento(e, estudiante.id, "PARTICIPACION");
  await e.previo("lucia", "PUT", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}", {
    ruta,
    cuerpo: { estado: "OTORGADA", fechaRegistro: hoy(), representante: REPRESENTANTE },
  });
  await e.previo("lucia", "PUT", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}", {
    ruta,
    cuerpo: { estado: "REVOCADA", observacion: "El representante retira el permiso", representante: REPRESENTANTE },
  });
  return estudiante;
}

caso("CU-013-EE-1-PP-1", async (e) => {
  const { id: estudianteId } = await crearEstudiante(e, "Alondra", "Valarezo Segarra");
  const ruta = { estudianteId, tipo: "PARTICIPACION" } as const;

  const carga = await e.paso(1, "lucia", "POST", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}/documento", {
    ruta,
    formulario: {},
    archivo: archivoDeMuestra(DOCUMENTO),
  });
  e.igual("documento", [carga.datos.tieneDocumento, carga.datos.documentoNombre], [true, DOCUMENTO]);

  const otorgamiento = await e.paso(2, "lucia", "PUT", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}", {
    ruta,
    cuerpo: { estado: "OTORGADA", fechaRegistro: hoy(), representante: REPRESENTANTE },
  });
  e.igual("estado", otorgamiento.datos.estado, "OTORGADA");

  const consulta = await e.paso(3, "lucia", "GET", "/api/estudiantes/{estudianteId}/autorizaciones", { ruta: { estudianteId } });
  e.igual("estados de las autorizaciones", consulta.datos.map(({ tipo, estado }) => `${tipo} ${estado}`).toSorted(), [
    "PARTICIPACION OTORGADA",
    "USO_IMAGEN PENDIENTE",
  ]);
  const cedula = consulta.datos.find(({ tipo }) => tipo === "PARTICIPACION")?.representante?.cedula;
  e.igual("dígitos visibles de la cédula", cedula?.replace(/\D/g, ""), REPRESENTANTE.cedula?.slice(-4));
  e.igual("cédula completa en la respuesta", consulta.bytes.toString("utf8").includes(REPRESENTANTE.cedula ?? ""), false);

  const auditoria = await e.paso(4, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "AUTORIZACION_ACTUALIZADA", entidadId: estudianteId },
  });
  const asiento = e.auditoria(auditoria, "AUTORIZACION_ACTUALIZADA", "lucia");
  const { nombres, apellidos, cedula: completa = "", telefono = "" } = REPRESENTANTE;
  e.igual(
    "datos del representante en el registro",
    [nombres, apellidos, completa, completa.slice(-4), telefono].filter((dato) => dato !== undefined && asiento?.detalle?.includes(dato)),
    [],
  );
});

caso("CU-013-EE-1-PP-2", async (e) => {
  const { id: estudianteId } = await crearEstudiante(e, "Ximena", "Andrade Falcones");
  await cargarDocumento(e, estudianteId, "PARTICIPACION");
  const previa = await consultarAutorizacion(e, estudianteId, "PARTICIPACION");
  const cedulaInvalida = "La cédula no es válida: debe tener 10 dígitos, un código de provincia existente y un dígito verificador correcto";
  const telefonoInvalido = "El teléfono debe ser un celular de 10 dígitos (09…) o un fijo de 9 dígitos con código de provincia";
  const intentos = [
    { paso: 1, valor: "Cédula inválida", cedula: "3059999990", telefono: "0990000000", errores: { "representante.cedula": cedulaInvalida } },
    { paso: 2, valor: "Teléfono inválido", cedula: "3059999999", telefono: "12345", errores: { "representante.telefono": telefonoInvalido } },
    {
      paso: 3,
      valor: "Los dos",
      cedula: "3059999990",
      telefono: "12345",
      errores: { "representante.cedula": cedulaInvalida, "representante.telefono": telefonoInvalido },
    },
  ];
  for (const { paso, valor, cedula, telefono, errores } of intentos) {
    await e.variante(valor, async () => {
      const respuesta = await e.paso(paso, "lucia", "PUT", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}", {
        ruta: { estudianteId, tipo: "PARTICIPACION" },
        cuerpo: { estado: "OTORGADA", fechaRegistro: hoy(), representante: { ...REPRESENTANTE, cedula, telefono } },
      });
      e.igual("detalle", respuesta.problema.detail, "Datos inválidos.");
      e.igual("campos con error", respuesta.problema.errores, errores);
    });
  }

  const { datos } = await e.paso(4, "lucia", "GET", "/api/estudiantes/{estudianteId}/autorizaciones", { ruta: { estudianteId } });
  const autorizacion = datos.find(({ tipo }) => tipo === "PARTICIPACION");
  e.igual("estado", autorizacion?.estado, "PENDIENTE");
  e.igual("autorización", autorizacion, previa);
});

caso("CU-013-EE-2-PP-1", async (e) => {
  const { id: estudianteId } = await crearRevocado(e, "Esther", "Barzola Jácome");
  const previa = await consultarAutorizacion(e, estudianteId, "PARTICIPACION");

  const otorgamiento = await e.paso(1, "lucia", "PUT", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}", {
    ruta: { estudianteId, tipo: "PARTICIPACION" },
    cuerpo: { estado: "OTORGADA", fechaRegistro: hoy(), representante: REPRESENTANTE },
  });
  e.mensaje(otorgamiento, "Para otorgar nuevamente una autorización revocada, cargue un documento firmado nuevo.");

  const { datos } = await e.paso(2, "lucia", "GET", "/api/estudiantes/{estudianteId}/autorizaciones", { ruta: { estudianteId } });
  const autorizacion = datos.find(({ tipo }) => tipo === "PARTICIPACION");
  e.igual("estado", autorizacion?.estado, "REVOCADA");
  e.igual("autorización", autorizacion, previa);
});

caso("CU-013-EE-2-PP-2", async (e) => {
  const { id: estudianteId } = await crearRevocado(e, "Wilmer", "Galarza Rosero");
  const previa = await consultarAutorizacion(e, estudianteId, "PARTICIPACION");

  const carga = await e.paso(1, "lucia", "POST", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}/documento", {
    ruta: { estudianteId, tipo: "PARTICIPACION" },
    formulario: {},
    archivo: archivoDeMuestra(DOCUMENTO),
  });
  e.mensaje(carga, "Ese documento es el de la autorización revocada. Cargue uno firmado después de la revocación.");

  const { datos } = await e.paso(2, "lucia", "GET", "/api/estudiantes/{estudianteId}/autorizaciones", { ruta: { estudianteId } });
  const autorizacion = datos.find(({ tipo }) => tipo === "PARTICIPACION");
  e.igual("estado", autorizacion?.estado, "REVOCADA");
  e.igual("autorización", autorizacion, previa);
});

caso("CU-013-EE-3-PP-1", async (e) => {
  const { id: estudianteId } = await crearEstudiante(e, "Odalys", "Macías Donoso");
  const previa = await consultarAutorizacion(e, estudianteId, "USO_IMAGEN");

  const otorgamiento = await e.paso(1, "lucia", "PUT", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}", {
    ruta: { estudianteId, tipo: "USO_IMAGEN" },
    cuerpo: { estado: "OTORGADA", fechaRegistro: hoy(), representante: REPRESENTANTE },
  });
  e.mensaje(otorgamiento, "Cargue primero el documento firmado por el representante legal.");

  const { datos } = await e.paso(2, "lucia", "GET", "/api/estudiantes/{estudianteId}/autorizaciones", { ruta: { estudianteId } });
  const autorizacion = datos.find(({ tipo }) => tipo === "USO_IMAGEN");
  e.igual("estado", autorizacion?.estado, "PENDIENTE");
  e.igual("autorización", autorizacion, previa);
});

caso("CU-013-EE-4-PP-1", async (e) => {
  const { id: estudianteId } = await crearEstudiante(e, "Greta", "Rendón Narváez");

  const carga = await e.paso(1, "lucia", "POST", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}/documento", {
    ruta: { estudianteId, tipo: "USO_IMAGEN" },
    formulario: {},
    archivo: documentoDeWord("autorizacion-013-4-1.pdf", "Autorización de uso de imagen"),
  });
  e.mensaje(carga, "Tipo de archivo no permitido. Formatos aceptados: JPG, PDF, PNG.");

  const { datos } = await e.paso(2, "lucia", "GET", "/api/estudiantes/{estudianteId}/autorizaciones", { ruta: { estudianteId } });
  const autorizacion = datos.find(({ tipo }) => tipo === "USO_IMAGEN");
  e.igual("estado", autorizacion?.estado, "PENDIENTE");
  e.igual("tieneDocumento", autorizacion?.tieneDocumento, false);
});

caso("CU-013-EE-4-PP-2", async (e) => {
  const { id: estudianteId } = await crearEstudiante(e, "Damián", "Valarezo Aguayo");

  const carga = await e.paso(1, "lucia", "POST", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}/documento", {
    ruta: { estudianteId, tipo: "USO_IMAGEN" },
    formulario: {},
    archivo: archivoDeTamano("grande-013-4-2.pdf", CINCO_MEGABYTES + 1),
  });
  e.mensaje(carga, "El archivo supera el tamaño máximo permitido de 5 MB.");

  const { datos } = await e.paso(2, "lucia", "GET", "/api/estudiantes/{estudianteId}/autorizaciones", { ruta: { estudianteId } });
  const autorizacion = datos.find(({ tipo }) => tipo === "USO_IMAGEN");
  e.igual("estado", autorizacion?.estado, "PENDIENTE");
  e.igual("tieneDocumento", autorizacion?.tieneDocumento, false);
});

caso("CU-013-EE-5-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 013-5-1"));
  const integrante = await crearIntegrante(e, club, "Violeta", "Balseca Herdoíza");

  const revocacion = await e.paso(1, "lucia", "PUT", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}", {
    ruta: { estudianteId: integrante.id, tipo: "PARTICIPACION" },
    cuerpo: {
      estado: "REVOCADA",
      observacion: "El representante retira el permiso por cambio de horario",
      representante: REPRESENTANTE,
    },
  });
  e.igual(
    "aviso",
    revocacion.datos.advertencia,
    "La autorización quedó revocada. El estudiante tiene 1 inscripción(es) activa(s) en clubes que deben tramitarse como retiro.",
  );

  const { datos } = await e.paso(2, "lucia", "GET", "/api/inscripciones", { consulta: { estudianteId: integrante.id } });
  e.igual("inscripciones", datos.contenido?.map(({ id, estado }) => [id, estado]), [[integrante.inscripcionId, "ACTIVA"]]);

  const autorizacion = await consultarAutorizacion(e, integrante.id, "PARTICIPACION");
  e.igual("estado de la autorización", autorizacion?.estado, "REVOCADA");
  e.igual("fecha de la revocación", fechaDe(new Date(autorizacion?.revocadoEn ?? 0)), hoy());
});

caso("CU-013-EE-5-PP-2", async (e) => {
  const { id: estudianteId } = await crearHabilitado(e, "Nahuel", "Guaranda Robalino");
  const previa = await consultarAutorizacion(e, estudianteId, "PARTICIPACION");

  const revocacion = await e.paso(1, "lucia", "PUT", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}", {
    ruta: { estudianteId, tipo: "PARTICIPACION" },
    cuerpo: { estado: "REVOCADA", observacion: "", representante: REPRESENTANTE },
  });
  e.mensaje(revocacion, "Indique en la observación el motivo de la revocación.");

  const { datos } = await e.paso(2, "lucia", "GET", "/api/estudiantes/{estudianteId}/autorizaciones", { ruta: { estudianteId } });
  const autorizacion = datos.find(({ tipo }) => tipo === "PARTICIPACION");
  e.igual("estado", autorizacion?.estado, "OTORGADA");
  e.igual("autorización", autorizacion, previa);
});
