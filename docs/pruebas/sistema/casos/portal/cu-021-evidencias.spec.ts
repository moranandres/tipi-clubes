import { archivoDeMuestra } from "../../apoyo/archivos.ts";
import { caso } from "../../apoyo/caso.ts";
import { crearClub, crearEjecutada, crearEvidencia, crearIntegrantes, otorgarAutorizacion } from "../../apoyo/datos.ts";
import { fechaDe, hoy } from "../../apoyo/fechas.ts";
import type { Ventana } from "../../apoyo/portal/ventana.ts";

function tarjeta(v: Ventana, titulo: string) {
  return v.pagina.getByRole("article", { name: titulo, exact: true });
}

caso("CU-021-EE-1-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 021-1-1"));
  const integrantes = await crearIntegrantes(e, club, [
    ["Odalys", "Jaramillo Proaño"],
    ["Patricio", "Palma Terán"],
  ]);
  for (const integrante of integrantes) {
    await otorgarAutorizacion(e, integrante.id, "USO_IMAGEN");
  }
  const tema = e.nombre("Sesión de ensayo CP 021-1-1");
  const { id } = await crearEjecutada(e, club, tema);
  const texto = "Equipo con su robot";

  await e.enPantalla(1, "lucia", async (v) => {
    await v.abrirDelMenu("Evidencias");
    await v.navegar(v.enlace("Registrar evidencia", v.contenido));
    await v.navegarEnLaLista(v.enlace(`Cargar evidencias de la sesión ${tema}`));
  });

  await e.enPantalla(2, "lucia", async (v) => {
    const formulario = v.pagina.getByRole("form", { name: "Nueva evidencia" });
    await v.mano.marcar(formulario.getByRole("radio", { name: /^Fotografía/ }));
    await v.escribir(v.campo("Título", formulario), texto);
    await v.escribir(v.campo("Descripción", formulario), texto);
    await v.mano.adjuntar(formulario.getByLabel("Archivo", { exact: true }), archivoDeMuestra("foto-taller.jpg"));
    for (const { apellidos } of integrantes) {
      await v.mano.marcar(formulario.getByRole("checkbox", { name: new RegExp(`^${apellidos}`) }));
    }
    await v.capturar("Formulario completo");
    await e.laApiResponde("POST", `/api/actividades/${id}/evidencias`, () => v.pulsar(v.boton("Registrar evidencia", formulario)));
    await v.aviso("La evidencia quedó registrada en la sesión.");
    await v.muestra("evidencia en la sesión", tarjeta(v, texto));
  });

  const { datos } = await e.paso(3, "lucia", "GET", "/api/actividades/{id}/evidencias", { ruta: { id } });
  e.igual("activas", datos.activas, 1);
  const [evidencia] = datos.evidencias ?? [];
  e.igual("tipo y estado", [evidencia?.tipo, evidencia?.estado], ["FOTOGRAFIA", "ACTIVA"]);
  e.igual(
    "estudiantes de la evidencia",
    evidencia?.estudiantes?.map(({ estudianteId }) => estudianteId).toSorted(),
    integrantes.map((integrante) => integrante.id).toSorted(),
  );

  const auditoria = await e.paso(4, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "EVIDENCIA_REGISTRADA", entidadId: evidencia?.id ?? 0 },
  });
  e.auditoriaDelPortal(auditoria, "EVIDENCIA_REGISTRADA", "lucia");
});

caso("CU-021-EE-5-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 021-5-1"));
  const tema = e.nombre("Sesión de ensayo CP 021-5-1");
  const actividad = await crearEjecutada(e, club, tema);
  const titulo = "Robot en la pista";
  const motivo = "La imagen salió borrosa";
  const { id } = await crearEvidencia(
    e,
    actividad.id,
    { tipo: "FOTOGRAFIA", titulo, descripcion: titulo, sinEstudiantesIdentificables: true },
    archivoDeMuestra("prototipo.png"),
  );
  e.exigir(id !== undefined, "la fotografía quedó registrada");
  const ruta = { id: id ?? 0 };

  await e.enPantalla(1, "lucia", async (v) => {
    await v.abrirDelMenu("Evidencias");
    await v.navegarEnLaLista(v.enlace(tema, tarjeta(v, titulo)));
  });

  await e.enPantalla(2, "lucia", async (v) => {
    await v.pulsar(v.boton(`Retirar ${titulo}`));
    await v.escribir("Motivo del retiro", motivo);
    await v.capturar("Motivo escrito");
    await e.laApiResponde("POST", `/api/evidencias/${id}/retiro`, () => v.pulsar(v.boton("Sí, retirar")));
    await v.aviso("La evidencia se retiró y su archivo se eliminó del repositorio.");
  });

  const { datos } = await e.paso(3, "lucia", "GET", "/api/evidencias/{id}", { ruta });
  e.igual("estado", datos.estado, "RETIRADA");
  e.igual("motivo", datos.motivoRetiro, motivo);
  e.igual("fecha del retiro", fechaDe(new Date(datos.fechaRetiro ?? 0)), hoy());
  e.contiene("quien la retiró", datos.retiradaPorNombre, "Lucía", "Cordero");

  const archivo = await e.paso(4, "lucia", "GET", "/api/evidencias/{id}/archivo", { ruta });
  e.mensaje(archivo, "La evidencia fue retirada y su archivo se eliminó.");

  const auditoria = await e.paso(5, "marina", "GET", "/api/auditoria", { consulta: { accion: "EVIDENCIA_RETIRADA", entidadId: ruta.id } });
  e.auditoriaDelPortal(auditoria, "EVIDENCIA_RETIRADA", "lucia");
});
