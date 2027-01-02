import { createHash } from "node:crypto";
import type { Locator } from "@playwright/test";
import { archivoDeTamano, CINCO_MEGABYTES, pdf, png, type ArchivoDePrueba } from "../apoyo/archivos.ts";
import type { Caso } from "../apoyo/caso.ts";
import { amieLibre, crearInstitucion, institucionDe, type Institucion } from "../apoyo/datos.ts";
import type { Persona } from "../apoyo/ensayo.ts";
import { ayer, dentroDe, hoy } from "../apoyo/fechas.ts";
import { infraccionesGraves, nombresAccesibles, revisarEnLosDosTemas } from "../apoyo/portal/accesibilidad.ts";
import { unaLinea, type Ventana } from "../apoyo/portal/ventana.ts";
import { funcion } from "./funcion.ts";

const SECCION = "Documentación de respaldo de la adhesión";
const FALTA = "Falta la documentación de respaldo de esta adhesión.";
const VACIO = "Todavía no hay documentos de respaldo registrados.";
const REGISTRADO = "El documento de respaldo quedó registrado.";
const RETIRADO = "El documento se retiró y su archivo se eliminó.";
const SIN_PERMISO = "Tu cuenta no tiene permiso para descargar este documento de respaldo.";
const NO_DISPONIBLE = "El documento de respaldo fue retirado y su archivo ya no está disponible.";
const SIN_ARCHIVOS = "Tu rol permite consultar qué documentos hay, pero no abrir sus archivos.";
const AVISO_DEL_RETIRO = "El archivo se elimina y no se puede recuperar desde el portal.";
const MOTIVO = "Se adjuntó el documento de otra institución";

const rutaDe = (id: number) => `/portal/instituciones/${id}`;
const rutaDelArchivo = (id: number, documentoId: number) => `${rutaDe(id)}/documentos/${documentoId}/archivo`;

function huella(contenido: Buffer): string {
  return createHash("sha256").update(contenido).digest("hex");
}

function documentoFicticio(e: Caso, nombre: string): ArchivoDePrueba {
  return pdf(`${nombre}.pdf`, `Documento ficticio ${e.ficha.id} ${e.corrida} ${nombre}`);
}

function seccion(v: Ventana): Locator {
  return v.contenido.getByRole("region", { name: SECCION, exact: true });
}

function tarjeta(v: Ventana, referencia: string): Locator {
  return seccion(v).getByRole("listitem").filter({ hasText: referencia });
}

async function crearAdherida(e: Caso, cambios: Partial<Institucion> = {}) {
  const { id, datos } = await crearInstitucion(e, e.ficha.id, "09H95001", {
    estadoAdhesion: "ADHERIDA",
    fechaAdhesion: hoy(),
    ...cambios,
  });
  return { id, nombre: datos.nombre };
}

async function adjuntar(e: Caso, id: number, referencia: string, archivo: ArchivoDePrueba): Promise<number> {
  const documento = await e.previo("marina", "POST", "/api/instituciones/{id}/documentos-adhesion", {
    ruta: { id },
    formulario: { tipo: "CONVENIO", referencia, fechaDocumento: ayer() },
    archivo,
  });
  return documento.id ?? 0;
}

async function retirar(e: Caso, id: number, documentoId: number): Promise<void> {
  await e.previo("marina", "POST", "/api/instituciones/{id}/documentos-adhesion/{documentoId}/retiro", {
    ruta: { id, documentoId },
    cuerpo: { motivo: MOTIVO },
  });
}

async function documentosDe(e: Caso, quien: Persona, id: number) {
  const { codigo, datos } = await e.consultar(quien, "GET", "/api/instituciones/{id}/documentos-adhesion", { ruta: { id } });
  return { codigo, documentos: codigo === 200 ? datos : [] };
}

async function llenar(v: Ventana, tipo: string, referencia: string, fecha: string, archivo: ArchivoDePrueba): Promise<void> {
  await v.elegir(v.campo("Tipo de documento", seccion(v)), tipo);
  await v.escribir(v.campo("Fecha del documento", seccion(v)), fecha);
  await v.escribir(v.campo("Referencia", seccion(v)), referencia);
  await v.mano.adjuntar(seccion(v).getByLabel("Archivo del documento", { exact: true }), archivo);
}

async function enfocado(v: Ventana): Promise<string> {
  return unaLinea(await v.pagina.evaluate(() => document.activeElement?.textContent ?? ""));
}

async function auditoriaDe(e: Caso, id: number, accion: string): Promise<string[]> {
  const { datos } = await e.consultar("marina", "GET", "/api/auditoria", {
    consulta: { accion, desde: hoy(), hasta: hoy(), tamano: 100 },
  });
  return (datos?.contenido ?? []).filter(({ entidadId }) => String(entidadId) === String(id)).map(({ detalle }) => detalle ?? "");
}

funcion(
  "GP-RF-09-N01",
  "El Administrador adjunta un documento de respaldo y lo descarga sin cambios",
  [
    { cuenta: "marina", texto: "Adjunta un convenio con los datos de la institución escritos sin guardar" },
    { cuenta: "marina", texto: "Guarda los datos de la institución con un documento a medio llenar" },
    { cuenta: "marina", texto: "Descarga el documento y compara su huella" },
  ],
  async (e) => {
    const { id } = await crearAdherida(e);
    const referencia = `Convenio N.º 012-2026 ${e.corto}`;
    const archivo = documentoFicticio(e, "convenio");

    await e.enPantalla(1, "marina", async (v) => {
      await v.ir(rutaDe(id));
      await v.muestra("aviso de documentación faltante", seccion(v).getByText(FALTA, { exact: true }));
      const circuito = v.campo("Circuito (opcional)");
      await v.escribir(circuito, "Circuito sin guardar");
      await v.pulsar(v.boton("Adjuntar documento", seccion(v)));
      await llenar(v, "Convenio", referencia, ayer(), archivo);
      await e.elPortalPide("POST", `/api/instituciones/${id}/documentos-adhesion`, 201, () => v.pulsar(v.boton("Registrar documento", seccion(v))));
      await v.aviso(REGISTRADO, seccion(v));
      await v.muestra("documento en la lista", tarjeta(v, referencia));
      await v.noMuestra("aviso de documentación faltante después de adjuntar", seccion(v).getByText(FALTA));
      e.igual("foco después de registrar", await enfocado(v), "Adjuntar documento");
      e.igual("dato de la institución sin guardar", await circuito.inputValue(), "Circuito sin guardar");
    });

    await e.enPantalla(2, "marina", async (v) => {
      await v.pulsar(v.boton("Adjuntar documento", seccion(v)));
      await v.escribir(v.campo("Referencia", seccion(v)), "Oficio a medio llenar");
      await v.pulsar(v.boton("Guardar cambios"));
      await v.aviso("Los datos de la institución se guardaron.");
      e.igual("referencia escrita del documento", await v.campo("Referencia", seccion(v)).inputValue(), "Oficio a medio llenar");
      await v.pulsar(v.boton("Cancelar", seccion(v)));
      e.igual("foco después de cancelar", await enfocado(v), "Adjuntar documento");
    });

    await e.enPantalla(3, "marina", async (v) => {
      const { nombre, contenido } = await v.descargar(() => v.pulsar(tarjeta(v, referencia).getByRole("link")));
      e.igual("nombre del archivo", nombre, archivo.nombre);
      e.igual("huella del archivo", huella(contenido), huella(archivo.contenido));
      const { documentos } = await documentosDe(e, "marina", id);
      e.igual("huella registrada", documentos[0]?.archivoHash, huella(archivo.contenido));
      const detalles = [...(await auditoriaDe(e, id, "INSTITUCION_DOCUMENTO_CARGADO")), ...(await auditoriaDe(e, id, "INSTITUCION_DOCUMENTO_DESCARGADO"))];
      e.igual("registros de carga y descarga", detalles.length, 2);
      e.igual("referencia o nombre del archivo en la auditoría", detalles.filter((detalle) => detalle.includes(referencia) || detalle.includes(archivo.nombre)), []);
    });
  },
  4,
);

funcion(
  "GP-RF-09-N02",
  "El Administrador retira un documento con su motivo y puede volver a cargarlo",
  [
    { cuenta: "marina", texto: "Intenta retirar sin motivo y después retira el documento" },
    { cuenta: "marina", texto: "Abre la descarga del documento retirado" },
    { cuenta: "marina", texto: "Vuelve a cargar el mismo archivo" },
  ],
  async (e) => {
    const { id } = await crearAdherida(e);
    const referencia = `Acta 03 ${e.corto}`;
    const archivo = documentoFicticio(e, "acta");
    const documentoId = await adjuntar(e, id, referencia, archivo);

    await e.enPantalla(1, "marina", async (v) => {
      await v.ir(rutaDe(id));
      const suya = tarjeta(v, referencia);
      await v.pulsar(v.boton(`Retirar ${referencia}`, suya));
      await v.muestra("advertencia del retiro", suya.getByText(AVISO_DEL_RETIRO));
      await v.pulsar(v.boton("Sí, retirar", suya));
      e.igual("campo marcado sin motivo", await v.campo("Motivo", suya).getAttribute("aria-invalid"), "true");
      await v.escribir(v.campo("Motivo", suya), MOTIVO);
      await e.elPortalPide("POST", `/api/instituciones/${id}/documentos-adhesion/${documentoId}/retiro`, 200, () => v.pulsar(v.boton("Sí, retirar", suya)));
      await v.aviso(RETIRADO, seccion(v));
      e.igual("foco después de retirar", await enfocado(v), SECCION);
      await v.muestra("marca de retirado", suya.getByText("Retirado", { exact: false }));
      await v.muestra("motivo del retiro", suya.getByText(MOTIVO));
      await v.muestra("aviso de documentación faltante", seccion(v).getByText(FALTA, { exact: true }));
      e.igual("acciones del documento retirado", await suya.getByRole("link").count() + await suya.getByRole("button").count(), 0);
      const detalles = await auditoriaDe(e, id, "INSTITUCION_DOCUMENTO_RETIRADO");
      e.igual("registros del retiro", detalles.length, 1);
      e.igual("motivo en la auditoría", detalles.some((detalle) => detalle.includes(MOTIVO)), false);
    });

    await e.enPantalla(2, "marina", async (v) => {
      await v.ir(rutaDelArchivo(id, documentoId));
      await v.muestra("aviso del archivo eliminado", v.contenido.getByText(NO_DISPONIBLE, { exact: true }));
      e.igual("vuelta a la ficha", new URL(v.pagina.url()).pathname, rutaDe(id));
    });

    await e.enPantalla(3, "marina", async (v) => {
      const nueva = `Acta 03 corregida ${e.corto}`;
      await v.ir(rutaDe(id));
      await v.pulsar(v.boton("Adjuntar documento", seccion(v)));
      await llenar(v, "Acta", nueva, hoy(), archivo);
      await v.pulsar(v.boton("Registrar documento", seccion(v)));
      await v.aviso(REGISTRADO, seccion(v));
      const orden = (await seccion(v).getByRole("heading", { level: 3 }).allInnerTexts()).map(unaLinea);
      e.igual("los retirados van después de los vigentes", orden, [nueva, referencia]);
    });
  },
  4,
);

funcion(
  "GP-RF-09-N03",
  "Cada error del documento aparece junto a su campo y no se repite un archivo vigente",
  [
    { cuenta: "marina", texto: "Envía el formulario vacío, con una fecha futura y con archivos no permitidos" },
    { cuenta: "marina", texto: "Adjunta un archivo que ya está vigente" },
  ],
  async (e) => {
    const { id } = await crearAdherida(e);
    const archivo = documentoFicticio(e, "oficio");
    const referencia = `Oficio 07 ${e.corto}`;
    await adjuntar(e, id, referencia, archivo);
    const mensajeDe = (campo: Locator) =>
      campo.evaluate((elemento) =>
        (elemento.getAttribute("aria-describedby") ?? "")
          .split(" ")
          .map((idDelMensaje) => document.getElementById(idDelMensaje)?.textContent ?? "")
          .join(" ")
          .trim(),
      );

    await e.enPantalla(1, "marina", async (v) => {
      await v.ir(rutaDe(id));
      await v.pulsar(v.boton("Adjuntar documento", seccion(v)));
      await v.pulsar(v.boton("Registrar documento", seccion(v)));
      const campos: [etiqueta: string, mensaje: string][] = [
        ["Tipo de documento", "Elige el tipo de documento."],
        ["Fecha del documento", "Indica la fecha que consta en el documento."],
        ["Referencia", "Escribe la referencia que identifica al documento."],
        ["Archivo del documento", "Adjunta el archivo del documento."],
      ];
      for (const [etiqueta, mensaje] of campos) {
        e.igual(`mensaje de ${etiqueta}`, await mensajeDe(seccion(v).getByLabel(etiqueta, { exact: true })), mensaje);
      }
      const delArchivo = seccion(v).getByLabel("Archivo del documento", { exact: true });
      await v.mano.adjuntar(delArchivo, { nombre: "nota.txt", tipo: "text/plain", contenido: Buffer.from("Documento ficticio") });
      await v.muestra("formato no permitido", seccion(v).getByRole("alert").filter({ hasText: "PDF, JPG o PNG" }));
      await v.mano.adjuntar(delArchivo, archivoDeTamano("grande.pdf", CINCO_MEGABYTES + 1));
      await v.muestra("archivo de más de 5 MB", seccion(v).getByRole("alert").filter({ hasText: "5 MB" }));
      await llenar(v, "Oficio", "Oficio con fecha futura", dentroDe(1), png("foto.png", 9));
      await v.pulsar(v.boton("Registrar documento", seccion(v)));
      e.igual("mensaje de la fecha futura", await mensajeDe(v.campo("Fecha del documento", seccion(v))), "La fecha del documento no puede ser futura.");
      e.igual("documentos registrados", (await documentosDe(e, "marina", id)).documentos.length, 1);
    });

    await e.enPantalla(2, "marina", async (v) => {
      await v.ir(rutaDe(id));
      await v.pulsar(v.boton("Adjuntar documento", seccion(v)));
      await llenar(v, "Oficio", `Oficio repetido ${e.corto}`, ayer(), archivo);
      await e.elPortalPide("POST", `/api/instituciones/${id}/documentos-adhesion`, 409, () => v.pulsar(v.boton("Registrar documento", seccion(v))));
      const esperado = `Este archivo ya está registrado como documento de respaldo de la institución («${referencia}»).`;
      await v.muestra("mensaje del archivo repetido", seccion(v).getByText(esperado, { exact: true }));
      e.igual("mensaje junto al archivo", await mensajeDe(seccion(v).getByLabel("Archivo del documento", { exact: true })), esperado);
      e.igual("referencia que se conserva", await v.campo("Referencia", seccion(v)).inputValue(), `Oficio repetido ${e.corto}`);
      e.igual("documentos registrados", (await documentosDe(e, "marina", id)).documentos.length, 1);
    });
  },
  4,
);

funcion(
  "GP-RF-09-N04",
  "Cada rol ve solo lo que le corresponde de la documentación de respaldo",
  [
    { cuenta: "elena", texto: "Ve y descarga los documentos de su institución, y no los de otra" },
    { cuenta: "tomas", texto: "Ve qué documentos hay, sin abrirlos" },
    { cuenta: "diego", texto: "Ve qué documentos hay, sin abrirlos" },
    { cuenta: "lucia", texto: "No ve la sección" },
  ],
  async (e) => {
    const id = await institucionDe(e);
    const ajena = await institucionDe(e, "oscar");
    const archivo = documentoFicticio(e, "carta");
    const equivocado = documentoFicticio(e, "equivocado");
    const referencia = `Carta de compromiso ${e.corto}`;
    const referenciaRetirada = `Carta equivocada ${e.corto}`;
    const documentoId = await adjuntar(e, id, referencia, archivo);
    await retirar(e, id, await adjuntar(e, id, referenciaRetirada, equivocado));
    const documentoAjeno = await adjuntar(e, ajena, `Carta ajena ${e.corto}`, documentoFicticio(e, "ajena"));
    e.alTerminar("Retirar los documentos del caso", async () => {
      await retirar(e, id, documentoId);
      await retirar(e, ajena, documentoAjeno);
    });
    const sinGestion = async (v: Ventana) => {
      e.igual("botones para adjuntar o retirar", await seccion(v).getByRole("button").count(), 0);
    };

    await e.enPantalla(1, "elena", async (v) => {
      await v.ir(rutaDe(id));
      await v.muestra("documento vigente", tarjeta(v, referencia));
      await v.muestra("motivo del documento retirado", tarjeta(v, referenciaRetirada).getByText(MOTIVO));
      await sinGestion(v);
      const { contenido } = await v.descargar(() => v.pulsar(tarjeta(v, referencia).getByRole("link")));
      e.igual("huella del archivo", huella(contenido), huella(archivo.contenido));
      await e.elPortalPide("GET", `/api/instituciones/${ajena}/documentos-adhesion/${documentoAjeno}/archivo`, 403, () => v.ir(rutaDelArchivo(ajena, documentoAjeno)));
      e.igual("documento ajeno en la página", await v.contenido.getByText(`Carta ajena ${e.corto}`).count(), 0);
      e.igual("lista de otra institución", (await documentosDe(e, "elena", ajena)).codigo, 403);
      const cruzado = await e.consultar("elena", "GET", "/api/instituciones/{id}/documentos-adhesion/{documentoId}/archivo", { ruta: { id, documentoId: documentoAjeno } });
      e.igual("documento ajeno con la institución propia", cruzado.codigo, 404);
    });

    for (const [paso, quien] of [[2, "tomas"], [3, "diego"]] as const) {
      await e.enPantalla(paso, quien, async (v) => {
        await v.ir(rutaDe(id));
        await v.muestra("documento vigente", tarjeta(v, referencia));
        await v.muestra("documento retirado", tarjeta(v, referenciaRetirada).getByText("Retirado", { exact: false }));
        await v.muestra("nota del rol", seccion(v).getByText(SIN_ARCHIVOS, { exact: true }));
        await sinGestion(v);
        e.igual("enlaces de descarga", await seccion(v).getByRole("link").count(), 0);
        const texto = unaLinea(await seccion(v).innerText());
        e.igual("datos reservados en la página", [archivo.nombre, equivocado.nombre, MOTIVO, "Marina"].filter((dato) => texto.includes(dato)), []);
        const { documentos } = await documentosDe(e, quien, id);
        const visibles = new Set(documentos.flatMap((documento) => Object.entries(documento).flatMap(([campo, valor]) => (valor === null || valor === undefined ? [] : [campo]))));
        e.igual("campos que envía la API", [...visibles].sort(), ["fechaDocumento", "fechaRegistro", "id", "referencia", "retirado", "tipo"]);
        await e.elPortalPide("GET", `/api/instituciones/${id}/documentos-adhesion/${documentoId}/archivo`, 403, () => v.ir(rutaDelArchivo(id, documentoId)));
        await v.muestra("aviso sin permiso", v.contenido.getByText(SIN_PERMISO, { exact: true }));
      });
    }

    await e.enPantalla(4, "lucia", async (v) => {
      const marca = await e.accesos.marcar();
      await v.ir(rutaDe(id));
      await v.contenido.getByRole("heading", { level: 1 }).waitFor();
      e.igual("sección de documentos", await v.contenido.getByText(SECCION).count(), 0);
      e.igual("lista de documentos por la API", (await documentosDe(e, "lucia", id)).codigo, 403);
      const pedidos = await e.accesos.esperar(marca, "GET", `/api/instituciones/${id}/documentos-adhesion`);
      e.igual("peticiones de la lista, solo la de la comprobación", pedidos.length, 1);
    });
  },
  5,
);

funcion(
  "GP-RF-09-N05",
  "La documentación se consulta y se descarga sin JavaScript",
  [{ cuenta: "elena", texto: "Abre la ficha y descarga el documento sin JavaScript" }],
  async (e) => {
    const id = await institucionDe(e);
    const archivo = documentoFicticio(e, "sin-javascript");
    const referencia = `Convenio sin JavaScript ${e.corto}`;
    const documentoId = await adjuntar(e, id, referencia, archivo);
    e.alTerminar("Retirar el documento del caso", () => retirar(e, id, documentoId));

    await e.enPantalla(1, "elena", async (v) => {
      const contexto = await v.pagina.context().browser()?.newContext({
        javaScriptEnabled: false,
        ignoreHTTPSErrors: true,
        locale: "es-EC",
        acceptDownloads: true,
        viewport: { width: 1280, height: 800 },
        storageState: await v.pagina.context().storageState(),
      });
      if (!contexto) {
        throw new Error("No se pudo abrir una ventana sin JavaScript.");
      }
      try {
        const pagina = await contexto.newPage();
        await pagina.goto(`${e.ensayo.portal}${rutaDe(id)}`);
        const suya = pagina.getByRole("region", { name: SECCION, exact: true }).getByRole("listitem").filter({ hasText: referencia });
        e.igual("documento visible sin JavaScript", await suya.isVisible(), true);
        const [descarga] = await Promise.all([pagina.waitForEvent("download"), suya.getByRole("link").click()]);
        const partes: Buffer[] = [];
        for await (const parte of await descarga.createReadStream()) {
          partes.push(parte as Buffer);
        }
        e.igual("huella del archivo sin JavaScript", huella(Buffer.concat(partes)), huella(archivo.contenido));
        await descarga.delete();
        e.guardarCaptura("Documentación sin JavaScript", await pagina.screenshot({ fullPage: true }));
      } finally {
        await contexto.close();
      }
    });
  },
);

funcion(
  "GP-RF-09-N06",
  "La sección es accesible en los dos temas y cabe en 360 píxeles",
  [
    { cuenta: "marina", texto: "Revisa la lista, el formulario y el retiro en escritorio" },
    { cuenta: "marina", texto: "Revisa lo mismo con 360 píxeles de ancho" },
  ],
  async (e) => {
    const { id } = await crearAdherida(e);
    const referencia = `Carta de compromiso de la máxima autoridad institucional para los clubes de robótica y programación ${e.corto}`;
    const larga = "Acta-de-entrega-y-compromiso-institucional-".repeat(3);
    await adjuntar(e, id, referencia, documentoFicticio(e, larga));
    await retirar(e, id, await adjuntar(e, id, "REFERENCIASINESPACIOS".repeat(7), documentoFicticio(e, "retirado")));
    const revisar = async (v: Ventana, pantalla: string) => {
      await v.ir(rutaDe(id));
      await tarjeta(v, referencia).waitFor();
      await v.pulsar(v.boton(`Retirar ${referencia}`, tarjeta(v, referencia)));
      await v.pulsar(v.boton("Adjuntar documento", seccion(v)));
      await v.pulsar(v.boton("Registrar documento", seccion(v)));
      await v.campo("Referencia", seccion(v)).waitFor();
      await revisarEnLosDosTemas(v, pantalla, false, async (revisada) => {
        e.igual(`infracciones graves, ${pantalla}, tema ${revisada.tema}`, infraccionesGraves(revisada), []);
        const { revisados, sinNombre } = nombresAccesibles(revisada);
        e.comprobar(`campos con nombre, ${pantalla}, tema ${revisada.tema}`, revisados > 0 && sinNombre.length === 0, "todos con nombre", sinNombre);
      });
      e.igual(`desplazamiento horizontal, ${pantalla}`, await v.pagina.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth), 0);
    };

    await e.enPantalla(1, "marina", (v) => revisar(v, "Documentación en escritorio"));
    await e.enPantalla(2, "marina", async (v) => {
      await v.pagina.setViewportSize({ width: 360, height: 740 });
      await revisar(v, "Documentación con 360 píxeles");
      e.igual("ancho de la ventana", await v.pagina.evaluate(() => innerWidth), 360);
    });
  },
  4,
);

funcion(
  "GP-RF-09-N07",
  "Al registrar una institución el aviso invita a adjuntar su documentación",
  [{ cuenta: "marina", texto: "Registra una institución pendiente y sigue el enlace del aviso" }],
  async (e) => {
    const amie = await amieLibre(e, "09H95007");

    await e.enPantalla(1, "marina", async (v) => {
      await v.ir("/portal/instituciones/nueva");
      await v.escribir("Código AMIE", amie);
      await v.escribir("Nombre", e.nombre(`Unidad Educativa de Ensayo ${e.ficha.id}`));
      await v.escribir("Provincia", "Guayas");
      await v.escribir("Cantón", "Guayaquil");
      await v.pulsar(v.boton("Registrar institución"));
      await v.avisoQueEmpieza("La institución se registró.");
      await v.pulsar(v.enlace("adjuntar la documentación de respaldo de su adhesión"));
      e.igual("destino del enlace", new URL(v.pagina.url()).hash, "#documentacion-de-respaldo");
      await v.muestra("vacío de una institución pendiente", seccion(v).getByText(VACIO, { exact: true }));
      await v.noMuestra("aviso de documentación faltante", seccion(v).getByText(FALTA));
    });
  },
);
