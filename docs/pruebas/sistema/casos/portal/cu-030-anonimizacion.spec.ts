import { caso } from "../../apoyo/caso.ts";
import { crearRetirado } from "../../apoyo/datos.ts";

const MOTIVO = "Solicitud escrita del representante";

caso("CU-030-EE-1-PP-1", async (e) => {
  const retirada = await crearRetirado(e, "Club de ensayo CP 030-1-1", "Eliana", "Naula Echeverría");
  const { id, codigo, inscripcionId } = retirada;
  const completo = `${retirada.apellidos} ${retirada.nombres}`;
  const retiros = await e.previo("elena", "GET", "/api/solicitudes-retiro", { consulta: { inscripcionId } });

  await e.enPantalla(1, "elena", async (v) => {
    await v.abrirDelMenu("Estudiantes");
    await v.buscar("Buscar por nombre o código", retirada.apellidos);
    await v.navegar(v.enlace(`Ver ficha de ${completo}`));
    await v.muestra("ficha de la estudiante", v.pagina.getByRole("heading", { level: 1, name: completo, exact: true }));
  });

  await e.enPantalla(2, "elena", async (v) => {
    await v.pulsar(v.boton("Anonimizar datos personales"));
    await v.muestra("advertencia", v.contenido.getByText("«Estudiante anonimizado»"));
    await v.escribir("Motivo", MOTIVO);
    await v.capturar("Advertencia y motivo");
    await e.laApiResponde("POST", `/api/estudiantes/${id}/anonimizar`, () => v.pulsar(v.boton("Sí, anonimizar")));
    await v.aviso(
      `Los datos personales se anonimizaron. El estudiante figura ahora como ${codigo} en sus registros históricos. Además, se retiraron 2 textos propios.`,
    );
    await v.noMuestra("nombre de la estudiante", v.contenido.getByText(retirada.apellidos));
  });

  const { datos } = await e.paso(3, "elena", "GET", "/api/estudiantes/{id}", { ruta: { id } });
  e.igual("nombres", datos.nombres, "Estudiante anonimizado");
  e.igual("apellidos", datos.apellidos ?? "", "");
  e.igual("anonimizado y código interno", [datos.anonimizado, datos.codigoInterno], [true, codigo]);

  const auditoria = await e.paso(4, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "ESTUDIANTE_ANONIMIZADO", entidadId: id },
  });
  const asiento = e.auditoriaDelPortal(
    auditoria,
    "ESTUDIANTE_ANONIMIZADO",
    "elena",
    "documentos de autorización eliminados=1;",
    "PDF de certificados eliminados=0;",
    "fotografías eliminadas=0;",
  );
  e.igual("nombre en el registro", ["Eliana", "Naula", "Echeverría"].filter((nombre) => asiento?.detalle?.includes(nombre)), []);

  const inscripciones = await e.consultar("elena", "GET", "/api/inscripciones", { consulta: { estudianteId: id } });
  e.igual("inscripción", inscripciones.datos.contenido?.map((inscripcion) => [inscripcion.id, inscripcion.estado]), [[inscripcionId, "RETIRADA"]]);
  const conservados = await e.consultar("elena", "GET", "/api/solicitudes-retiro", { consulta: { inscripcionId } });
  e.igual(
    "solicitud de retiro",
    conservados.datos.contenido?.map((retiro) => [retiro.id, retiro.estado]),
    retiros.contenido?.map((retiro) => [retiro.id, "APROBADA"]),
  );
});
