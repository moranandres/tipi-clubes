import type { Caso } from "../apoyo/caso.ts";
import { crearCursoTerminado, emitirCertificadoDeCurso } from "../apoyo/datos.ts";
import type { Ventana } from "../apoyo/portal/ventana.ts";
import { defecto } from "./defecto.ts";

const CAMPO = "Código de verificación";
const NOMBRE = "certificado.pdf";
const RESULTADO = /certificado\.pdf|Huella calculada|supera los 10 MB|no pudo leer/;
const REPOSO = 1_000;

type ConPausa = Window & { seguir?: () => void };

async function prepararCertificado(e: Caso, numero: number, apellidos: string) {
  const { inscripcionCursoId } = await crearCursoTerminado(e, `${e.ficha.id}-${numero}`, "Samanta", apellidos);
  const { id, codigoVerificacion } = await emitirCertificadoDeCurso(e, "PARTICIPACION_CURSO", inscripcionCursoId);
  const { bytes } = await e.consultar("elena", "GET", "/api/certificados/{id}/pdf", { ruta: { id } });
  return { codigo: codigoVerificacion, pdf: bytes };
}

async function verEn(v: Ventana, codigo: string): Promise<void> {
  await v.pagina.waitForURL((direccion) => direccion.searchParams.get("codigo") === codigo);
  await v.contenido.getByRole("definition").filter({ hasText: codigo, visible: true }).first().waitFor();
}

async function pedir(v: Ventana, codigo: string): Promise<void> {
  await v.escribir(CAMPO, codigo);
  await v.campo(CAMPO).press("Enter");
}

async function consultar(v: Ventana, codigo: string): Promise<void> {
  await pedir(v, codigo);
  await verEn(v, codigo);
}

async function elegirPdf(v: Ventana, contenido: Buffer): Promise<void> {
  const elegido = v.pagina.waitForEvent("filechooser");
  await v.pulsar(v.boton("Elegir el PDF del certificado"));
  await (await elegido).setFiles({ name: NOMBRE, mimeType: "application/pdf", buffer: contenido });
}

async function comprobarEstadoInicial(e: Caso, v: Ventana, momento: string): Promise<void> {
  await v.noMuestra(`resultado de la comprobación ${momento}`, v.contenido.getByText(RESULTADO));
  const boton = v.boton("Elegir el PDF del certificado").filter({ visible: true });
  e.igual(`botón listo ${momento}`, [await boton.count(), await boton.isEnabled()], [1, true]);
}

defecto(
  "BUG-017",
  "La comprobación del PDF empieza de nuevo con cada certificado",
  [
    { cuenta: "nadia", texto: "Comprueba el PDF de un certificado y consulta otro" },
    { cuenta: "nadia", texto: "Comprueba el PDF del segundo, retrocede y avanza" },
    { cuenta: "nadia", texto: "Consulta otro certificado mientras la comprobación sigue en curso" },
  ],
  async (e) => {
    const a = await prepararCertificado(e, 1, "Pincay Morales");
    const b = await prepararCertificado(e, 2, "Suárez Plúas");
    const coincide = `«${NOMBRE}» coincide con el certificado emitido.`;

    await e.enPantalla(1, "nadia", async (v) => {
      await v.pagina.addInitScript(() => {
        const original = File.prototype.arrayBuffer;
        File.prototype.arrayBuffer = async function (this: File) {
          if (sessionStorage.getItem("pausar") === "sí") {
            await new Promise<void>((resolver) => ((window as ConPausa).seguir = resolver));
          }
          return original.call(this);
        };
      });
      await v.ir("/verificar");
      await consultar(v, a.codigo);
      await elegirPdf(v, a.pdf);
      await v.aviso(coincide);
      await consultar(v, b.codigo);
      await comprobarEstadoInicial(e, v, "al consultar el segundo");
    });

    await e.enPantalla(2, "nadia", async (v) => {
      await elegirPdf(v, b.pdf);
      await v.aviso(coincide);
      await v.pagina.goBack();
      await verEn(v, a.codigo);
      await comprobarEstadoInicial(e, v, "al retroceder");
      await v.pagina.goForward();
      await verEn(v, b.codigo);
      await comprobarEstadoInicial(e, v, "al avanzar");
    });

    await e.enPantalla(3, "nadia", async (v) => {
      await v.pagina.evaluate(() => sessionStorage.setItem("pausar", "sí"));
      await elegirPdf(v, b.pdf);
      await v.pagina.waitForFunction(() => (window as ConPausa).seguir !== undefined);
      await pedir(v, a.codigo);
      await v.pagina.evaluate(() => (window as ConPausa).seguir?.());
      await verEn(v, a.codigo);
      await v.pagina.waitForTimeout(REPOSO);
      await comprobarEstadoInicial(e, v, "al terminar la comprobación anterior");
    });
  },
);
