import { createHash } from "node:crypto";
import { textoDelPdf, type ArchivoDePrueba } from "../../apoyo/archivos.ts";
import { caso, type Caso } from "../../apoyo/caso.ts";
import { anularCertificado, crearCursoTerminado, emitirCertificadoDeCurso, REPRESENTANTE } from "../../apoyo/datos.ts";
import { enTexto, fechaCorta, hoy } from "../../apoyo/fechas.ts";
import type { Ventana } from "../../apoyo/portal/ventana.ts";

const CAMPOS_PUBLICOS = [
  "codigoVerificacion",
  "valido",
  "estado",
  "tipo",
  "titulo",
  "institucionNombre",
  "fechaEmision",
  "fechaAnulacion",
  "archivoHash",
  "mensaje",
];

async function descargarPdf(e: Caso, id: number): Promise<Buffer> {
  const { bytes } = await e.consultar("elena", "GET", "/api/certificados/{id}/pdf", { ruta: { id } });
  e.exigir(bytes.subarray(0, 4).toString("latin1") === "%PDF", "Elena descargó el PDF del certificado");
  return bytes;
}

async function verificarEnLaPagina(v: Ventana, codigo: string): Promise<void> {
  await v.ir("/verificar");
  await v.escribir("Código de verificación", codigo);
  await v.pulsar(v.boton("Verificar"));
  await v.pagina.waitForURL((direccion) => direccion.searchParams.get("codigo") === codigo);
}

async function elegirElPdf(v: Ventana, archivo: ArchivoDePrueba): Promise<void> {
  const selector = v.pagina.waitForEvent("filechooser");
  await v.pulsar(v.boton("Elegir el PDF del certificado"));
  await (await selector).setFiles({ name: archivo.nombre, mimeType: archivo.tipo, buffer: archivo.contenido });
}

caso("CU-026-EE-1-PP-1", async (e) => {
  const { curso, inscripcionCursoId } = await crearCursoTerminado(e, "026-1-1", "Alondra", "Rendón Viteri", "APROBADO");
  const { id, codigoVerificacion, titulo = "", institucionNombre = "", archivoHash = "" } = await emitirCertificadoDeCurso(e, "APROBACION_CURSO", inscripcionCursoId);
  const contenido = await descargarPdf(e, id);
  const texto = await textoDelPdf(contenido);
  e.contiene("código impreso en el PDF", texto, codigoVerificacion);
  const direccion = /https?:\/\/\S+\?codigo=TIPI-[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4}/.exec(texto)?.[0] ?? "";
  e.igual("dirección impresa en el PDF", direccion, `${e.ensayo.portal}/verificar?codigo=${codigoVerificacion}`);
  e.contiene("título del certificado", titulo, curso.nombre);

  await e.enPantalla(1, "nadia", async (v) => {
    await v.ir(direccion);
    e.igual("página que se abre", new URL(v.pagina.url()).pathname, "/verificar");
    const resultado = v.pagina.getByRole("region", { name: "Certificado válido" });
    await v.muestra("Certificado válido", resultado.getByText("Certificado válido", { exact: true }));
    await v.muestra("título", resultado.getByRole("heading", { name: titulo, exact: true }));
    await v.muestra("tipo", resultado.getByText("Aprobación de curso", { exact: true }));
    await v.muestra("institución", resultado.getByText(institucionNombre, { exact: true }));
    await v.muestra("fecha de emisión", resultado.getByText(fechaCorta(hoy()), { exact: true }));
    await v.muestra("huella", resultado.getByText(archivoHash, { exact: true }));
  });

  const { datos } = await e.paso(2, "nadia", "GET", "/api/publico/certificados/{codigo}", { ruta: { codigo: codigoVerificacion } });
  e.igual("valido", datos.valido, true);
  e.igual("tipo, título e institución", [datos.tipo, datos.titulo, datos.institucionNombre], ["APROBACION_CURSO", titulo, institucionNombre]);
  e.igual("fecha de emisión", datos.fechaEmision, hoy());
  e.igual("archivoHash", datos.archivoHash, createHash("sha256").update(contenido).digest("hex"));

  await e.enPantalla(3, "nadia", async (v) => {
    await elegirElPdf(v, { nombre: "certificado.pdf", tipo: "application/pdf", contenido });
    await v.aviso("«certificado.pdf» coincide con el certificado emitido.");
  });
});

caso("CU-026-EE-2-PP-1", async (e) => {
  const { inscripcionCursoId } = await crearCursoTerminado(e, "026-2-1", "Patricio", "Balseca Quinde");
  const { id, codigoVerificacion } = await emitirCertificadoDeCurso(e, "PARTICIPACION_CURSO", inscripcionCursoId);
  const motivo = "Motivo reservado 026-2-1";
  await anularCertificado(e, id, motivo);

  await e.enPantalla(1, "nadia", async (v) => {
    await verificarEnLaPagina(v, codigoVerificacion);
    await v.muestra("Certificado anulado", v.contenido.getByText("Certificado anulado", { exact: true }));
    await v.noMuestra("comparar un PDF", v.boton("Elegir el PDF del certificado"));
    await v.noMuestra("motivo de la anulación", v.contenido.getByText(motivo));
  });

  const respuesta = await e.paso(2, "nadia", "GET", "/api/publico/certificados/{codigo}", { ruta: { codigo: codigoVerificacion } });
  e.igual("valido", respuesta.datos.valido, false);
  e.igual("archivoHash", respuesta.datos.archivoHash ?? null, null);
  e.igual("mensaje", respuesta.datos.mensaje, `Este certificado fue anulado el ${enTexto(hoy())} y ya no tiene validez.`);
  e.igual("motivo en la respuesta", respuesta.bytes.toString("utf8").includes(motivo), false);
});

caso("CU-026-EE-3-PP-1", async (e) => {
  const { inscripcionCursoId } = await crearCursoTerminado(e, "026-3-1", "Horacio", "Guaranda Dávila");
  const { id, codigoVerificacion } = await emitirCertificadoDeCurso(e, "PARTICIPACION_CURSO", inscripcionCursoId);
  const modificado = Buffer.concat([await descargarPdf(e, id), Buffer.from(" ")]);
  const huella = createHash("sha256").update(modificado).digest("hex");

  await e.enPantalla(1, "nadia", async (v) => {
    await e.laApiResponde("GET", `/api/publico/certificados/${codigoVerificacion}`, () => verificarEnLaPagina(v, codigoVerificacion));
    await v.muestra("Certificado válido", v.contenido.getByText("Certificado válido", { exact: true }));
  });

  await e.enPantalla(2, "nadia", async (v) => {
    const enviadas: string[] = [];
    v.pagina.on("request", (peticion) => enviadas.push(`${peticion.method()} ${new URL(peticion.url()).pathname}`));
    await elegirElPdf(v, { nombre: "certificado-modificado.pdf", tipo: "application/pdf", contenido: modificado });
    await v.aviso("«certificado-modificado.pdf» no coincide: es otro documento o fue modificado después de emitirse.");
    await v.muestra("huella calculada", v.contenido.getByText(`Huella calculada: ${huella}`));
    e.igual("peticiones del navegador al comparar el archivo", enviadas, []);
  });
});

caso("CU-026-EE-4-PP-1", async (e) => {
  const codigo = "TIPI-5A1C-8E0G-7JZS";

  await e.enPantalla(1, "nadia", async (v) => {
    await verificarEnLaPagina(v, codigo);
    await v.aviso("No encontramos ese certificado");
  });

  const respuesta = await e.paso(2, "nadia", "GET", "/api/publico/certificados/{codigo}", { ruta: { codigo } });
  e.mensaje(respuesta, `No existe un certificado con el código ${codigo}.`);
});

caso("CU-026-EE-1-PP-2", async (e) => {
  const { integrante, inscripcionCursoId } = await crearCursoTerminado(e, "026-1-2", "Ximena", "Valarezo Granja");
  const { codigoVerificacion: codigo } = await emitirCertificadoDeCurso(e, "PARTICIPACION_CURSO", inscripcionCursoId);
  const buscados = ["Ximena", "Valarezo Granja", integrante.codigo, REPRESENTANTE.cedula ?? ""];
  e.exigir(buscados.every((texto) => texto !== ""), "se anotaron los textos que se buscan");

  const respuesta = await e.paso(1, "nadia", "GET", "/api/publico/certificados/{codigo}", { ruta: { codigo } });
  e.igual("campos de la respuesta", Object.keys(JSON.parse(respuesta.bytes.toString("utf8"))).sort(), [...CAMPOS_PUBLICOS].sort());

  const paginas: string[] = [];
  await e.enPantalla(2, "nadia", async (v) => {
    v.pagina.on("response", (recibida) => {
      if (recibida.request().isNavigationRequest()) {
        void recibida.text().then((texto) => paginas.push(texto)).catch(() => undefined);
      }
    });
    await verificarEnLaPagina(v, codigo);
    await v.muestra("Certificado válido", v.contenido.getByText("Certificado válido", { exact: true }));
    paginas.push(await v.pagina.content());
  });

  await e.pasoManual(3, async () => {
    const fuentes = [
      { valor: "Respuesta de la API", texto: respuesta.bytes.toString("utf8") },
      { valor: "Página", texto: paginas.join("\n") },
    ];
    for (const { valor, texto } of fuentes) {
      await e.variante(valor, async () => {
        e.comprobar("texto revisado", texto.includes(codigo), "contiene el código del certificado", texto.length);
        e.igual("textos que identifican al estudiante", buscados.filter((buscado) => texto.includes(buscado)), []);
      });
    }
  });
});
