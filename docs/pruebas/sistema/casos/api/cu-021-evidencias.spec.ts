import type { Esquemas } from "../../apoyo/api.ts";
import { archivoDeTamano, jpg, pdf, type ArchivoDePrueba } from "../../apoyo/archivos.ts";
import { caso, type Caso } from "../../apoyo/caso.ts";
import { crearClub, crearEjecutada, crearEvidencia, crearIntegrante } from "../../apoyo/datos.ts";

const SEIS_MEGABYTES = 6 * 1024 * 1024;
const FOTO_DEL_TALLER = jpg("foto-taller.jpg", 11);

function adjuntar(e: Caso, paso: number, id: number, formulario: Esquemas["EvidenciaCrearRequest"], archivo?: ArchivoDePrueba) {
  return e.paso(paso, "lucia", "POST", "/api/actividades/{id}/evidencias", {
    ruta: { id },
    formulario,
    ...(archivo ? { archivo } : {}),
  });
}

async function comprobarActivas(e: Caso, paso: number, id: number, activas: number) {
  const { datos } = await e.paso(paso, "lucia", "GET", "/api/actividades/{id}/evidencias", { ruta: { id } });
  e.igual("activas", datos.activas, activas);
  return datos;
}

caso("CU-021-EE-1-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 021-1-2"));
  const integrante = await crearIntegrante(e, club, "Greta", "Palma Cobo");
  const { id } = await crearEjecutada(e, club, e.nombre("Sesión de ensayo CP 021-1-2"));
  const descripcion = "Material de la sesión";
  const guardadas: number[] = [];

  await e.variante("Documento", async () => {
    const documento = await adjuntar(
      e,
      1,
      id,
      { tipo: "DOCUMENTO", titulo: "Guía de la sesión", descripcion },
      pdf("guia-021-1-2.pdf", "Guía de ensayo 021-1-2"),
    );
    guardadas.push(e.creado(documento, "/api/evidencias"));
    e.igual("estudiantes", documento.datos.estudiantes, []);
    e.igual("archivo", documento.datos.archivoNombre, "guia-021-1-2.pdf");
  });

  await e.variante("Producto", async () => {
    const producto = await adjuntar(
      e,
      2,
      id,
      { tipo: "PRODUCTO", titulo: "Manual del robot", descripcion, estudianteIds: [integrante.id] },
      pdf("manual-021-1-2.pdf", "Manual de ensayo 021-1-2"),
    );
    guardadas.push(e.creado(producto, "/api/evidencias"));
    e.igual("estudiantes", producto.datos.estudiantes?.map(({ estudianteId }) => estudianteId), [integrante.id]);
    e.igual("archivo", producto.datos.archivoNombre, "manual-021-1-2.pdf");
  });

  const { evidencias } = await comprobarActivas(e, 3, id, 2);
  e.igual("evidencias guardadas", evidencias?.map((evidencia) => evidencia.id).sort(), guardadas.toSorted());
});

caso("CU-021-EE-1-PP-3", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 021-1-3"));
  const { id } = await crearEjecutada(e, club, e.nombre("Sesión de ensayo CP 021-1-3"));
  const url = "https://example.com/ensayo/021-1-3";

  const enlace = await adjuntar(e, 1, id, {
    tipo: "ENLACE",
    titulo: "Video de la sesión",
    descripcion: "Recorrido del robot en la pista",
    url,
  });
  const evidenciaId = e.creado(enlace, "/api/evidencias");
  e.igual("url", enlace.datos.url, url);
  e.igual("archivoNombre y archivoHash", [enlace.datos.archivoNombre ?? null, enlace.datos.archivoHash ?? null], [null, null]);

  const archivo = await e.paso(2, "lucia", "GET", "/api/evidencias/{id}/archivo", { ruta: { id: evidenciaId } });
  e.mensaje(archivo, "La evidencia es un enlace y no tiene un archivo.");

  const { datos } = await e.consultar("lucia", "GET", "/api/actividades/{id}/evidencias", { ruta: { id } });
  e.igual("activas", datos.activas, 1);
});

caso("CU-021-EE-1-PP-4", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 021-1-4"));
  const { id } = await crearEjecutada(e, club, e.nombre("Sesión de ensayo CP 021-1-4"));
  const enlace = (numero: number) => ({
    tipo: "ENLACE",
    titulo: `Enlace ${numero}`,
    descripcion: "Material de apoyo",
    url: `https://example.com/ensayo/021-1-4/${numero}`,
  });
  for (let numero = 1; numero <= 29; numero += 1) {
    await crearEvidencia(e, id, enlace(numero));
  }

  await e.variante("Evidencia 30", async () => {
    const treinta = await adjuntar(e, 1, id, enlace(30));
    e.creado(treinta, "/api/evidencias");
  });
  await e.variante("Evidencia 31", async () => {
    const treintaYUno = await adjuntar(e, 2, id, enlace(31));
    e.mensaje(treintaYUno, "La actividad ya tiene 30 evidencias activas, el máximo permitido. Retire alguna antes de agregar otra.");
  });

  await comprobarActivas(e, 3, id, 30);
});

caso("CU-021-EE-2-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 021-2-2"));
  const { id } = await crearEjecutada(e, club, e.nombre("Sesión de ensayo CP 021-2-2"));

  const carga = await adjuntar(
    e,
    1,
    id,
    { tipo: "DOCUMENTO", titulo: "Informe completo", descripcion: "Informe de la sesión" },
    archivoDeTamano("grande-021-2-2.pdf", SEIS_MEGABYTES),
  );
  e.mensaje(carga, "El archivo supera el tamaño máximo permitido de 5 MB.");

  const { evidencias } = await comprobarActivas(e, 2, id, 0);
  e.igual("evidencias guardadas", evidencias, []);
});

caso("CU-021-EE-3-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 021-3-1"));
  const { id: estudianteId } = await crearIntegrante(e, club, "Bruno", "Ubilla Proaño");
  const { id } = await crearEjecutada(e, club, e.nombre("Sesión de ensayo CP 021-3-1"));
  const autorizaciones = await e.previo("lucia", "GET", "/api/estudiantes/{estudianteId}/autorizaciones", { ruta: { estudianteId } });
  e.exigir(
    autorizaciones.find(({ tipo }) => tipo === "USO_IMAGEN")?.estado === "PENDIENTE",
    "la autorización de uso de imagen está Pendiente",
  );

  const fotografia = await adjuntar(
    e,
    1,
    id,
    { tipo: "FOTOGRAFIA", titulo: "Trabajo en equipo", descripcion: "Prueba del robot", estudianteIds: [estudianteId] },
    FOTO_DEL_TALLER,
  );
  e.mensaje(
    fotografia,
    `El estudiante con id ${estudianteId} no tiene otorgada la autorización de uso de imagen; no puede aparecer en una fotografía de evidencia.`,
  );

  const { evidencias } = await comprobarActivas(e, 2, id, 0);
  e.igual("evidencias guardadas", evidencias, []);
});

caso("CU-021-EE-4-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 021-4-1"));
  const { id } = await crearEjecutada(e, club, e.nombre("Sesión de ensayo CP 021-4-1"));
  const primera = await crearEvidencia(
    e,
    id,
    { tipo: "FOTOGRAFIA", titulo: "Equipo con su robot", descripcion: "Prueba del robot", sinEstudiantesIdentificables: true },
    FOTO_DEL_TALLER,
  );

  const repetida = await adjuntar(
    e,
    1,
    id,
    { tipo: "FOTOGRAFIA", titulo: "Otra foto del equipo", descripcion: "La misma imagen", sinEstudiantesIdentificables: true },
    FOTO_DEL_TALLER,
  );
  e.mensaje(repetida, "Este archivo ya está registrado como evidencia de la actividad («Equipo con su robot»).");

  const { evidencias } = await comprobarActivas(e, 2, id, 1);
  e.igual("evidencia conservada", evidencias?.map((evidencia) => evidencia.id), [primera.id]);
});

caso("CU-021-EE-4-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 021-4-2"));
  const { id } = await crearEjecutada(e, club, e.nombre("Sesión de ensayo CP 021-4-2"));
  const url = "https://example.com/ensayo/021-4-2";
  const primera = await crearEvidencia(e, id, { tipo: "ENLACE", titulo: "Video de la sesión", descripcion: "Recorrido del robot", url });

  const repetido = await adjuntar(e, 1, id, { tipo: "ENLACE", titulo: "Video repetido", descripcion: "El mismo video", url });
  e.mensaje(repetido, "Este enlace ya está registrado como evidencia de la actividad («Video de la sesión»).");

  const { evidencias } = await comprobarActivas(e, 2, id, 1);
  e.igual("evidencia conservada", evidencias?.map((evidencia) => evidencia.id), [primera.id]);
});

caso("CU-021-EE-5-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 021-5-2"));
  const actividad = await crearEjecutada(e, club, e.nombre("Sesión de ensayo CP 021-5-2"));
  const { id = 0 } = await crearEvidencia(e, actividad.id, {
    tipo: "ENLACE",
    titulo: "Video de la sesión",
    descripcion: "Recorrido del robot",
    url: "https://example.com/ensayo/021-5-2",
  });
  await e.previo("lucia", "POST", "/api/evidencias/{id}/retiro", { ruta: { id }, cuerpo: { motivo: "Enlace equivocado" } });

  const retiro = await e.paso(1, "lucia", "POST", "/api/evidencias/{id}/retiro", {
    ruta: { id },
    cuerpo: { motivo: "Segundo intento de retiro" },
  });
  e.mensaje(retiro, "La evidencia ya fue retirada y no se modifica.");

  const { datos } = await e.paso(2, "lucia", "GET", "/api/evidencias/{id}", { ruta: { id } });
  e.igual("estado y motivo", [datos.estado, datos.motivoRetiro], ["RETIRADA", "Enlace equivocado"]);
});
