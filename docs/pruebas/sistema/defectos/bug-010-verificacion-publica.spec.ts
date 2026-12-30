import type { Page } from "@playwright/test";
import { anularCertificado, crearCursoTerminado, emitirCertificadoDeCurso } from "../apoyo/datos.ts";
import type { Caso } from "../apoyo/caso.ts";
import { esperarUnMomento } from "../apoyo/contenedores.ts";
import type { Ventana } from "../apoyo/portal/ventana.ts";
import { defecto } from "./defecto.ts";

const INEXISTENTE = "TIPI-5A1C-8E0G-7JZS";
const MAL_ESCRITO = "TIPI-123";
const CAMPO = "Código de verificación";
const PLAZO = 20_000;
const REPOSO = 700;

type ConAnuncios = Window & { anuncios?: string[] };

async function vigilarAnuncios(pagina: Page): Promise<void> {
  await pagina.addInitScript(() => {
    const ventana = window as Window & { anuncios?: string[] };
    ventana.anuncios = [];
    const regiones = '[role="status"], [role="alert"], [aria-live="polite"], [aria-live="assertive"]';
    const observador = new MutationObserver((cambios) => {
      const textos = new Set<string>();
      for (const { target, addedNodes, type } of cambios) {
        const cambiado = target instanceof Element ? target : target.parentElement;
        const region = cambiado?.closest(regiones);
        if (type === "characterData" && region) {
          textos.add(region.textContent ?? "");
          continue;
        }
        for (const nodo of Array.from(addedNodes)) {
          if (region && document.readyState !== "loading") {
            textos.add(nodo.textContent ?? "");
          } else if (nodo instanceof Element) {
            const alertas = nodo.matches('[role="alert"]') ? [nodo] : Array.from(nodo.querySelectorAll('[role="alert"]'));
            alertas.forEach((alerta) => textos.add(alerta.textContent ?? ""));
          }
        }
      }
      const limpios = [...textos].map((texto) => texto.replace(/\s+/g, " ").trim()).filter((texto) => texto !== "");
      ventana.anuncios?.push(...limpios);
    });
    observador.observe(document, { childList: true, characterData: true, subtree: true });
  });
}

async function anunciosNuevos(v: Ventana, accion: () => Promise<void>, visible: string): Promise<string[]> {
  await v.pagina.evaluate(() => ((window as ConAnuncios).anuncios = [])).catch(() => undefined);
  await accion();
  await v.contenido.getByText(visible, { exact: true }).first().waitFor({ timeout: PLAZO });
  await v.boton("Verificar").and(v.pagina.locator('[aria-busy="false"]')).waitFor();
  await esperarUnMomento(REPOSO);
  return v.pagina.evaluate(() => (window as ConAnuncios).anuncios ?? []);
}

async function consultar(v: Ventana, codigo: string): Promise<void> {
  await v.escribir(CAMPO, codigo);
  await v.campo(CAMPO).press("Enter");
}

async function comprobarConsulta(e: Caso, v: Ventana, resultado: string, codigo: string, visible: string, inicio: string, ...partes: string[]): Promise<void> {
  await e.variante(resultado, async () => {
    const anuncios = await anunciosNuevos(v, () => consultar(v, codigo), visible);
    e.igual("cantidad de anuncios", anuncios.length, 1);
    e.empieza("anuncio", anuncios[0] ?? "", inicio);
    e.contiene("anuncio", anuncios[0] ?? "", ...partes);
    e.igual("el foco sigue en el campo", await v.campo(CAMPO).evaluate((campo) => campo === document.activeElement), true);
    e.igual("código en el campo", await v.campo(CAMPO).inputValue(), codigo);
    e.igual("región de estado disponible", (await v.contenido.getByRole("status").count()) >= 1, true);
    e.igual("alertas dentro de una región de estado", await v.pagina.locator('[role="status"] [role="alert"]').count(), 0);
  });
}

async function prepararCertificados(e: Caso, apellidos: [delVigente: string, delAnulado: string]) {
  const valido = await crearCursoTerminado(e, `${e.ficha.id}-1`, "Lisandro", apellidos[0], "APROBADO");
  const vigente = await emitirCertificadoDeCurso(e, "APROBACION_CURSO", valido.inscripcionCursoId);
  const otro = await crearCursoTerminado(e, `${e.ficha.id}-2`, "Mireya", apellidos[1]);
  const anulado = await emitirCertificadoDeCurso(e, "PARTICIPACION_CURSO", otro.inscripcionCursoId);
  await anularCertificado(e, anulado.id, "Emitido con un dato equivocado");
  return { vigente, anulado };
}

defecto(
  "BUG-010-A",
  "La verificación anuncia una vez cada resultado y no mueve el foco",
  [
    { cuenta: "nadia", texto: "Consulta un certificado válido, uno anulado, uno inexistente y un código mal escrito" },
    { cuenta: "nadia", texto: "Consulta otra vez el mismo código" },
  ],
  async (e) => {
    const { vigente, anulado } = await prepararCertificados(e, ["Zambrano Pita", "Alcívar Tomalá"]);
    const { institucionNombre = "", archivoHash = "" } = vigente;

    await e.enPantalla(1, "nadia", async (v) => {
      await vigilarAnuncios(v.pagina);
      await v.ir("/verificar");
      e.igual("región de estado antes de consultar", await v.contenido.getByRole("status").count(), 1);
      await comprobarConsulta(e, v, "válido", vigente.codigoVerificacion, "Certificado válido", "Certificado válido.", "Aprobación de curso", institucionNombre);
      const anuncio = await v.contenido.getByRole("status").first().textContent();
      e.igual("la huella no está en el anuncio", anuncio?.includes(archivoHash), false);
      await comprobarConsulta(e, v, "anulado", anulado.codigoVerificacion, "Certificado anulado", "Certificado anulado.", institucionNombre);
      await comprobarConsulta(e, v, "inexistente", INEXISTENTE, "No encontramos ese certificado", "No encontramos ese certificado.");
      await comprobarConsulta(e, v, "mal escrito", MAL_ESCRITO, "No encontramos ese certificado", "No encontramos ese certificado.", "formato");
    });

    await e.enPantalla(2, "nadia", async (v) => {
      await comprobarConsulta(e, v, "válido", vigente.codigoVerificacion, "Certificado válido", "Certificado válido.");
      await comprobarConsulta(e, v, "el mismo código", vigente.codigoVerificacion, "Certificado válido", "Certificado válido.");
    });
  },
);

defecto(
  "BUG-010-B",
  "El campo muestra el código de la dirección",
  [
    { cuenta: "nadia", texto: "Llega con el enlace del código QR" },
    { cuenta: "nadia", texto: "Consulta otro código, retrocede y avanza" },
    { cuenta: "nadia", texto: "Va al inicio y retrocede" },
    { cuenta: "nadia", texto: "Consulta sin JavaScript" },
  ],
  async (e) => {
    const { vigente, anulado } = await prepararCertificados(e, ["Bravo Cedeño", "Chalén Rizzo"]);
    const mostrado = async (v: Ventana) => ({
      campo: await v.campo(CAMPO).inputValue(),
      direccion: new URL(v.pagina.url()).searchParams.get("codigo"),
    });
    const esperado = (codigo: string) => ({ campo: codigo, direccion: codigo });

    await e.enPantalla(1, "nadia", async (v) => {
      await vigilarAnuncios(v.pagina);
      const anuncios = await anunciosNuevos(v, () => v.ir(`/verificar?codigo=${vigente.codigoVerificacion}`), "Certificado válido");
      e.igual("cantidad de anuncios al llegar", anuncios.length, 1);
      e.igual("al llegar con el enlace", await mostrado(v), esperado(vigente.codigoVerificacion));
    });

    await e.enPantalla(2, "nadia", async (v) => {
      await anunciosNuevos(v, () => consultar(v, anulado.codigoVerificacion), "Certificado anulado");
      const alRetroceder = await anunciosNuevos(v, async () => void (await v.pagina.goBack()), "Certificado válido");
      e.igual("cantidad de anuncios al retroceder", alRetroceder.length, 1);
      e.igual("al retroceder", await mostrado(v), esperado(vigente.codigoVerificacion));
      await anunciosNuevos(v, async () => void (await v.pagina.goForward()), "Certificado anulado");
      e.igual("al avanzar", await mostrado(v), esperado(anulado.codigoVerificacion));
    });

    await e.enPantalla(3, "nadia", async (v) => {
      await v.escribir(CAMPO, "TIPI-SIN-ENVIAR");
      await v.pulsar(v.enlace("Volver al inicio"));
      await v.pagina.waitForURL((direccion) => direccion.pathname === "/");
      await v.pagina.goBack();
      await v.contenido.getByText("Certificado anulado", { exact: true }).filter({ visible: true }).first().waitFor();
      e.igual("al volver desde el inicio", await mostrado(v), esperado(anulado.codigoVerificacion));
    });

    await e.enPantalla(4, "nadia", async (v) => {
      const contexto = await v.pagina.context().browser()?.newContext({ javaScriptEnabled: false, ignoreHTTPSErrors: true, locale: "es-EC" });
      if (!contexto) {
        throw new Error("No se pudo abrir una ventana sin JavaScript.");
      }
      try {
        const pagina = await contexto.newPage();
        await pagina.goto(`${e.ensayo.portal}/verificar`);
        await pagina.getByLabel(CAMPO).fill(vigente.codigoVerificacion);
        await pagina.getByRole("button", { name: "Verificar", exact: true }).click();
        await pagina.waitForURL((direccion) => direccion.searchParams.get("codigo") === vigente.codigoVerificacion);
        e.igual("resultado sin JavaScript", await pagina.getByText("Certificado válido", { exact: true }).isVisible(), true);
        e.igual("código en el campo sin JavaScript", await pagina.getByLabel(CAMPO).inputValue(), vigente.codigoVerificacion);
      } finally {
        await contexto.close();
      }
    });
  },
);

defecto(
  "BUG-010-C",
  "La verificación anuncia una vez que el servidor no responde",
  [{ cuenta: "nadia", texto: "Consulta un código con el servidor detenido" }],
  async (e) => {
    e.alTerminar("Iniciar otra vez el servidor", () => e.contenedores.restablecer());
    await e.enPantalla(1, "nadia", async (v) => {
      await vigilarAnuncios(v.pagina);
      await v.ir("/verificar");
      await e.contenedores.detener("backend");
      await comprobarConsulta(e, v, "sin respuesta", INEXISTENTE, "No pudimos consultar el certificado", "No pudimos consultar el certificado.");
    });
  },
  6,
);
