import { esLadoDeQr, modulosDelQr, textoDelPdf } from "../../apoyo/archivos.ts";
import { caso, type Caso } from "../../apoyo/caso.ts";
import {
  anularCertificado,
  crearClub,
  crearCurso,
  crearCursoTerminado,
  crearIntegrante,
  emitirCertificadoDeCurso,
  terminarCurso,
} from "../../apoyo/datos.ts";
import { fechaCorta, hoy } from "../../apoyo/fechas.ts";
import type { Ventana } from "../../apoyo/portal/ventana.ts";

const CODIGO_DE_VERIFICACION = /TIPI-[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4}/;

async function crearCursoConParticipante(e: Caso, corto: string, nombres: string, apellidos: string) {
  const club = await crearClub(e, e.nombre(`Club de ensayo CP ${corto}`));
  const curso = await crearCurso(e, club, e.nombre(`Curso de ensayo CP ${corto}`));
  const integrante = await crearIntegrante(e, club, nombres, apellidos, curso);
  return { club, curso, integrante };
}

async function verParticipantes(v: Ventana, enlace: string, curso: string, club: string): Promise<void> {
  await v.abrirDelMenu("Certificados");
  await v.navegar(v.enlace(enlace, v.contenido));
  const formulario = v.pagina.getByRole("form", { name: "Elegir curso" });
  await v.elegir(v.campo("Curso", formulario), `${curso} · ${club} · Finalizado`);
  await v.pulsar(v.boton("Ver participantes", formulario));
  await v.pagina.waitForURL(/\/portal\/certificados\/cursos\/\d+/);
}

caso("CU-025-EE-1-PP-1", async (e) => {
  const { club, curso, integrante } = await crearCursoConParticipante(e, "025-1-1", "Bruno", "Tigrero Zavala");
  await terminarCurso(e, curso, integrante, "APROBADO");
  const estudiante = `${integrante.apellidos} ${integrante.nombres}`;
  let id = 0;
  let codigo = "";

  await e.enPantalla(1, "elena", async (v) => {
    await verParticipantes(v, "Emitir certificado", curso.nombre, club.nombre);
    const ficha = v.elemento("listitem", estudiante).first();
    await v.muestra("participante", ficha);
    e.igual("resultado final", await v.campo("Resultado final", ficha).inputValue(), "APROBADO");
  });

  await e.enPantalla(2, "elena", async (v) => {
    const opcion = v.elemento("listitem", estudiante).first().getByRole("listitem").filter({ hasText: "Aprobación de curso" });
    await v.pulsar(v.boton("Emitir certificado", opcion));
    await e.laApiResponde("POST", "/api/certificados", () => v.pulsar(v.boton("Sí, emitir", opcion)));
    await v.pagina.waitForURL(/\/portal\/certificados\/\d+/);
    id = Number(/certificados\/(\d+)/.exec(v.pagina.url())?.[1]);
    const datos = v.pagina.getByRole("region", { name: "Datos del certificado" });
    await v.muestra("certificado vigente", datos.getByText("Vigente", { exact: true }));
    codigo = CODIGO_DE_VERIFICACION.exec(await datos.innerText())?.[0] ?? "";
    e.comprobar("código de verificación", codigo !== "", "TIPI-XXXX-XXXX-XXXX", codigo);
  });

  await e.enPantalla(3, "elena", async (v) => {
    const { contenido } = await v.descargar(() => v.pulsar(v.enlace("Descargar PDF")));
    e.contiene("texto del PDF", await textoDelPdf(contenido), `${integrante.nombres} ${integrante.apellidos}`, curso.nombre, codigo);
    const modulos = modulosDelQr(contenido);
    e.comprobar("código QR del PDF", esLadoDeQr(modulos), "un cuadrado de 21, 25, 29… módulos", modulos);
  });

  const guardado = await e.consultar("elena", "GET", "/api/certificados/{id}", { ruta: { id } });
  e.igual("certificado guardado", [guardado.datos.tipo, guardado.datos.estado, guardado.datos.codigoVerificacion], ["APROBACION_CURSO", "EMITIDO", codigo]);

  const auditoria = await e.paso(4, "marina", "GET", "/api/auditoria", { consulta: { entidad: "CERTIFICADO", entidadId: id } });
  e.igual("acciones del certificado", auditoria.datos.contenido?.map(({ accion }) => accion).toSorted(), ["CERTIFICADO_DESCARGADO", "CERTIFICADO_EMITIDO"]);
});

caso("CU-025-EE-4-PP-1", async (e) => {
  const { club, curso, integrante } = await crearCursoConParticipante(e, "025-4-1", "Celeste", "Quimí Robalino");
  const id = await terminarCurso(e, curso, integrante);
  const estudiante = `${integrante.apellidos} ${integrante.nombres}`;

  await e.enPantalla(1, "lucia", (v) => verParticipantes(v, "Resultados de cursos", curso.nombre, club.nombre));

  await e.enPantalla(2, "lucia", async (v) => {
    const formulario = v.pagina.getByRole("form", { name: `Resultado de ${estudiante}` });
    await v.elegir(v.campo("Resultado final", formulario), "Aprobado");
    await e.laApiResponde("PATCH", `/api/inscripciones-curso/${id}/resultado`, () =>
      v.pulsar(formulario.getByRole("button", { name: /^Guardar/ })),
    );
    await v.aviso("Resultado guardado: Aprobado.");
  });

  const { datos } = await e.paso(3, "elena", "GET", "/api/cursos/{cursoId}/participantes", { ruta: { cursoId: curso.id } });
  e.igual("resultado", datos.find((participante) => participante.estudianteId === integrante.id)?.resultado, "APROBADO");

  const auditoria = await e.paso(4, "marina", "GET", "/api/auditoria", { consulta: { accion: "RESULTADO_CURSO_REGISTRADO", entidadId: id } });
  e.auditoriaDelPortal(auditoria, "RESULTADO_CURSO_REGISTRADO", "lucia");

  const certificados = await e.consultar("elena", "GET", "/api/certificados", { consulta: { estudianteId: integrante.id } });
  e.igual("certificados del estudiante", certificados.datos.totalElementos, 0);
});

caso("CU-025-EE-5-PP-1", async (e) => {
  const { inscripcionCursoId } = await crearCursoTerminado(e, "025-5-1", "Jeremías", "Figueroa Vallejo", "APROBADO");
  const { id, codigoVerificacion } = await emitirCertificadoDeCurso(e, "APROBACION_CURSO", inscripcionCursoId);
  const motivo = "El apellido salió mal escrito";

  await e.enPantalla(1, "elena", async (v) => {
    await v.ir(`/portal/certificados/${id}`);
    await v.pulsar(v.boton("Anular certificado"));
    await v.escribir("Motivo", motivo);
    await e.laApiResponde("PATCH", `/api/certificados/${id}/anulacion`, () => v.pulsar(v.boton("Sí, anular")));
    await v.aviso("El certificado quedó anulado. Su código ya figura como no válido en la verificación pública.");
    const datos = v.pagina.getByRole("region", { name: "Datos del certificado" });
    await v.muestra("estado", datos.getByText("Anulado", { exact: true }).last());
    await v.muestra("fecha de la anulación", datos.getByText(`${fechaCorta(hoy())}`).last());
    await v.muestra("motivo", v.contenido.getByText(motivo));
  });

  const { datos: anulado } = await e.consultar("elena", "GET", "/api/certificados/{id}", { ruta: { id } });
  e.igual("anulación guardada", [anulado.estado, anulado.motivoAnulacion], ["ANULADO", motivo]);

  const emision = await e.paso(2, "elena", "POST", "/api/certificados", { cuerpo: { tipo: "APROBACION_CURSO", inscripcionCursoId } });
  e.creado(emision, "/api/certificados");
  const nuevo = emision.datos.codigoVerificacion ?? "";
  e.comprobar("código nuevo", CODIGO_DE_VERIFICACION.test(nuevo) && nuevo !== codigoVerificacion, `distinto de ${codigoVerificacion}`, nuevo);

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", { consulta: { accion: "CERTIFICADO_ANULADO", entidadId: id } });
  e.auditoriaDelPortal(auditoria, "CERTIFICADO_ANULADO", "elena");
});

caso("CU-025-EE-5-PP-3", async (e) => {
  const { inscripcionCursoId } = await crearCursoTerminado(e, "025-5-3", "Yadira", "Barzola Proaño");
  const { id, codigoVerificacion } = await emitirCertificadoDeCurso(e, "PARTICIPACION_CURSO", inscripcionCursoId);
  await anularCertificado(e, id, "Se emitió con datos incorrectos");

  await e.enPantalla(1, "elena", async (v) => {
    await v.ir(`/portal/certificados/${id}`);
    await v.aviso("El certificado está anulado y su PDF ya no se entrega.");
    await v.noMuestra("Descargar PDF", v.enlace("Descargar PDF"));
  });

  const descarga = await e.paso(2, "elena", "GET", "/api/certificados/{id}/pdf", { ruta: { id } });
  e.mensaje(descarga, `El certificado ${codigoVerificacion} está anulado y su PDF ya no se entrega.`);
  e.igual("archivo en la respuesta", descarga.bytes.subarray(0, 4).toString("latin1") === "%PDF", false);

  const { datos } = await e.consultar("elena", "GET", "/api/certificados/{id}", { ruta: { id } });
  e.igual("estado", datos.estado, "ANULADO");
});
