import { createHash } from "node:crypto";
import { readFileSync } from "node:fs";
import { extname } from "node:path";
import { deflateSync, inflateSync } from "node:zlib";
import { strFromU8, strToU8, unzipSync, zipSync } from "fflate";

export interface ArchivoDePrueba {
  nombre: string;
  tipo: string;
  contenido: Buffer;
}

export const CINCO_MEGABYTES = 5 * 1024 * 1024;

const OBJETOS_ANTES_DEL_CONTENIDO = 4;
const LADO_DEL_BLOQUE = 8;
const CUADROS_MINIMOS_DEL_QR = 150;

const TIPOS: Record<string, string> = { ".jpg": "image/jpeg", ".png": "image/png", ".pdf": "application/pdf" };

export function archivoDeMuestra(nombre: string): ArchivoDePrueba {
  return {
    nombre,
    tipo: TIPOS[extname(nombre)] ?? "application/octet-stream",
    contenido: readFileSync(new URL(`../../archivos_s11/${nombre}`, import.meta.url)),
  };
}

function textoDePdf(texto: string): Buffer {
  return Buffer.from(texto.replace(/[\\()]/g, (caracter) => `\\${caracter}`), "latin1");
}

export function pdf(nombre: string, texto: string): ArchivoDePrueba {
  const flujo = Buffer.concat([Buffer.from("BT /F1 16 Tf 60 760 Td ("), textoDePdf(texto), Buffer.from(") Tj ET")]);
  const objetos: Buffer[] = [
    Buffer.from("<< /Type /Catalog /Pages 2 0 R >>"),
    Buffer.from("<< /Type /Pages /Kids [3 0 R] /Count 1 >>"),
    Buffer.from(
      "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>",
    ),
    Buffer.from("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"),
    Buffer.concat([Buffer.from(`<< /Length ${flujo.length} >>\nstream\n`), flujo, Buffer.from("\nendstream")]),
  ];
  const partes: Buffer[] = [Buffer.from("%PDF-1.4\n")];
  const posiciones: number[] = [];
  let largo = partes[0]?.length ?? 0;
  objetos.forEach((objeto, indice) => {
    const parte = Buffer.concat([Buffer.from(`${indice + 1} 0 obj\n`), objeto, Buffer.from("\nendobj\n")]);
    posiciones.push(largo);
    partes.push(parte);
    largo += parte.length;
  });
  const total = OBJETOS_ANTES_DEL_CONTENIDO + 2;
  const tabla = posiciones.map((posicion) => `${String(posicion).padStart(10, "0")} 00000 n \n`).join("");
  partes.push(
    Buffer.from(
      `xref\n0 ${total}\n0000000000 65535 f \n${tabla}trailer\n<< /Size ${total} /Root 1 0 R >>\nstartxref\n${largo}\n%%EOF\n`,
    ),
  );
  return { nombre, tipo: "application/pdf", contenido: Buffer.concat(partes) };
}

export function documentoDeWord(nombre: string, texto: string): ArchivoDePrueba {
  const encabezado = '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>';
  const tipos = "http://schemas.openxmlformats.org/package/2006/content-types";
  const relaciones = "http://schemas.openxmlformats.org/package/2006/relationships";
  const principal = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument";
  const palabras = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
  const partes = {
    "[Content_Types].xml": `<Types xmlns="${tipos}"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>`,
    "_rels/.rels": `<Relationships xmlns="${relaciones}"><Relationship Id="rId1" Type="${principal}" Target="word/document.xml"/></Relationships>`,
    "word/document.xml": `<w:document xmlns:w="${palabras}"><w:body><w:p><w:r><w:t>${texto}</w:t></w:r></w:p></w:body></w:document>`,
  };
  const comprimidas = Object.fromEntries(Object.entries(partes).map(([ruta, xml]) => [ruta, strToU8(`${encabezado}${xml}`)]));
  return { nombre, tipo: TIPOS[extname(nombre)] ?? "application/octet-stream", contenido: Buffer.from(zipSync(comprimidas)) };
}

const RELLENO_DE_CLAVE = Buffer.from("28bf4e5e4e758a4164004e56fffa01082e2e00b6d0683e802f0ca9fe6453697a", "hex");
const PERMISOS_DEL_PDF = -4;

function rc4(clave: Buffer, datos: Buffer): Buffer {
  const estado = Array.from({ length: 256 }, (_, indice) => indice);
  const cambiar = (uno: number, otro: number) => ([estado[uno], estado[otro]] = [estado[otro]!, estado[uno]!]);
  for (let i = 0, j = 0; i < 256; i += 1) {
    j = (j + estado[i]! + clave[i % clave.length]!) & 0xff;
    cambiar(i, j);
  }
  let i = 0;
  let j = 0;
  return Buffer.from(
    datos.map((octeto) => {
      i = (i + 1) & 0xff;
      j = (j + estado[i]!) & 0xff;
      cambiar(i, j);
      return octeto ^ estado[(estado[i]! + estado[j]!) & 0xff]!;
    }),
  );
}

export function pdfConClave(nombre: string, clave: string): ArchivoDePrueba {
  const resumen = (...partes: Buffer[]) => createHash("md5").update(Buffer.concat(partes)).digest();
  const rellena = Buffer.concat([Buffer.from(clave, "latin1"), RELLENO_DE_CLAVE]).subarray(0, 32);
  const identificador = resumen(Buffer.from(nombre, "utf8"));
  const permisos = Buffer.alloc(4);
  permisos.writeInt32LE(PERMISOS_DEL_PDF);
  const propietario = rc4(resumen(rellena).subarray(0, 5), rellena);
  const usuario = rc4(resumen(rellena, propietario, permisos, identificador).subarray(0, 5), RELLENO_DE_CLAVE);
  const objetos = [
    "<< /Type /Catalog /Pages 2 0 R >>",
    "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
    "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] >>",
    `<< /Filter /Standard /V 1 /R 2 /O <${propietario.toString("hex")}> /U <${usuario.toString("hex")}> /P ${PERMISOS_DEL_PDF} >>`,
  ];
  let texto = "%PDF-1.4\n";
  const posiciones = objetos.map((objeto, indice) => {
    const posicion = texto.length;
    texto += `${indice + 1} 0 obj\n${objeto}\nendobj\n`;
    return `${String(posicion).padStart(10, "0")} 00000 n \n`;
  });
  const tabla = texto.length;
  const cantidad = objetos.length + 1;
  const id = `<${identificador.toString("hex")}>`;
  texto += `xref\n0 ${cantidad}\n0000000000 65535 f \n${posiciones.join("")}`;
  texto += `trailer\n<< /Size ${cantidad} /Root 1 0 R /Encrypt 4 0 R /ID [${id} ${id}] >>\nstartxref\n${tabla}\n%%EOF\n`;
  return { nombre, tipo: "application/pdf", contenido: Buffer.from(texto, "latin1") };
}

export function pdfConAdjuntos(nombre: string): ArchivoDePrueba {
  const original = archivoDeMuestra("informe-con-script.pdf").contenido.toString("latin1");
  const cambiado = original.replace("/JavaScript 4 0 R", "/EmbeddedFiles 4 0 R");
  if (cambiado === original) {
    throw new Error("informe-con-script.pdf ya no contiene /JavaScript 4 0 R.");
  }
  return { nombre, tipo: "application/pdf", contenido: Buffer.from(cambiado, "latin1") };
}

export function informeDeTamano(nombre: string, bytes: number): ArchivoDePrueba {
  const { contenido } = archivoDeMuestra("informe-sesion.pdf");
  const tabla = /startxref\s+(\d+)\s+%%EOF\s*$/.exec(contenido.toString("latin1"))?.[1];
  if (tabla === undefined) {
    throw new Error("informe-sesion.pdf no termina con la posición de su tabla.");
  }
  const final = Buffer.from(`\nstartxref\n${tabla}\n%%EOF`, "latin1");
  const relleno = Buffer.alloc(bytes - contenido.length - final.length, " ");
  return { nombre, tipo: "application/pdf", contenido: Buffer.concat([contenido, relleno, final]) };
}

export function archivoDeTamano(nombre: string, bytes: number): ArchivoDePrueba {
  return { nombre, tipo: "application/pdf", contenido: Buffer.alloc(bytes) };
}

function sumaDeControl(datos: Buffer): number {
  let suma = 0xffffffff;
  for (const octeto of datos) {
    suma ^= octeto;
    for (let bit = 0; bit < 8; bit += 1) {
      suma = (suma >>> 1) ^ (suma & 1 ? 0xedb88320 : 0);
    }
  }
  return (suma ^ 0xffffffff) >>> 0;
}

function bloqueDePng(tipo: string, datos: Buffer): Buffer {
  const contenido = Buffer.concat([Buffer.from(tipo, "latin1"), datos]);
  const largo = Buffer.alloc(4);
  largo.writeUInt32BE(datos.length);
  const control = Buffer.alloc(4);
  control.writeUInt32BE(sumaDeControl(contenido));
  return Buffer.concat([largo, contenido, control]);
}

export function png(nombre: string, semilla: number): ArchivoDePrueba {
  const ancho = 96;
  const alto = 64;
  const filas = Buffer.alloc(alto * (ancho * 3 + 1));
  for (let y = 0; y < alto; y += 1) {
    for (let x = 0; x < ancho; x += 1) {
      const inicio = y * (ancho * 3 + 1) + 1 + x * 3;
      filas[inicio] = (x * 2 + semilla * 17) % 256;
      filas[inicio + 1] = (y * 3 + semilla * 29) % 256;
      filas[inicio + 2] = (x + y + semilla * 43) % 256;
    }
  }
  const cabecera = Buffer.alloc(13);
  cabecera.writeUInt32BE(ancho, 0);
  cabecera.writeUInt32BE(alto, 4);
  cabecera.set([8, 2, 0, 0, 0], 8);
  return {
    nombre,
    tipo: "image/png",
    contenido: Buffer.concat([
      Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
      bloqueDePng("IHDR", cabecera),
      bloqueDePng("IDAT", deflateSync(filas)),
      bloqueDePng("IEND", Buffer.alloc(0)),
    ]),
  };
}

function segmentoDeJpeg(marca: number, datos: number[]): Buffer {
  const largo = datos.length + 2;
  return Buffer.from([0xff, marca, largo >> 8, largo & 0xff, ...datos]);
}

function bitsDeGrises(columnas: number, filas: number, semilla: number): string {
  let anterior = 0;
  let bits = "";
  for (let bloque = 0; bloque < columnas * filas; bloque += 1) {
    const nivel = ((bloque * 13 + semilla * 31) % 101) - 50;
    const diferencia = nivel - anterior;
    anterior = nivel;
    const categoria = diferencia === 0 ? 0 : Math.floor(Math.log2(Math.abs(diferencia))) + 1;
    bits += categoria.toString(2).padStart(4, "0");
    if (categoria > 0) {
      const valor = diferencia > 0 ? diferencia : diferencia + 2 ** categoria - 1;
      bits += valor.toString(2).padStart(categoria, "0");
    }
    bits += "0";
  }
  return bits.padEnd(Math.ceil(bits.length / 8) * 8, "1");
}

export function jpg(nombre: string, semilla: number): ArchivoDePrueba {
  const columnas = 12;
  const filas = 8;
  const ancho = columnas * LADO_DEL_BLOQUE;
  const alto = filas * LADO_DEL_BLOQUE;
  const bits = bitsDeGrises(columnas, filas, semilla);
  const datos: number[] = [];
  for (let inicio = 0; inicio < bits.length; inicio += 8) {
    const octeto = Number.parseInt(bits.slice(inicio, inicio + 8), 2);
    datos.push(octeto);
    if (octeto === 0xff) {
      datos.push(0);
    }
  }
  const doceCategorias = Array.from({ length: 12 }, (_, categoria) => categoria);
  return {
    nombre,
    tipo: "image/jpeg",
    contenido: Buffer.concat([
      Buffer.from([0xff, 0xd8]),
      segmentoDeJpeg(0xe0, [0x4a, 0x46, 0x49, 0x46, 0, 1, 1, 0, 0, 1, 0, 1, 0, 0]),
      segmentoDeJpeg(0xdb, [0, ...Array.from({ length: 64 }, () => 16)]),
      segmentoDeJpeg(0xc0, [8, alto >> 8, alto & 0xff, ancho >> 8, ancho & 0xff, 1, 1, 0x11, 0]),
      segmentoDeJpeg(0xc4, [0x00, 0, 0, 0, 12, ...Array.from({ length: 12 }, () => 0), ...doceCategorias]),
      segmentoDeJpeg(0xc4, [0x10, 1, ...Array.from({ length: 15 }, () => 0), 0]),
      segmentoDeJpeg(0xda, [1, 1, 0x00, 0, 63, 0]),
      Buffer.from(datos),
      Buffer.from([0xff, 0xd9]),
    ]),
  };
}

export async function textoDelPdf(contenido: Buffer): Promise<string> {
  const { getDocument } = await import("pdfjs-dist/legacy/build/pdf.mjs");
  const lectura = getDocument({ data: new Uint8Array(contenido), verbosity: 0 });
  const documento = await lectura.promise;
  const paginas: string[] = [];
  for (let numero = 1; numero <= documento.numPages; numero += 1) {
    const pagina = await documento.getPage(numero);
    const { items } = await pagina.getTextContent();
    paginas.push(items.map((parte) => ("str" in parte ? parte.str : "")).join(" "));
  }
  await lectura.destroy();
  return paginas.join(" ").replace(/\s+/g, " ").trim();
}

function flujosDelPdf(contenido: Buffer): string[] {
  const flujos: string[] = [];
  const texto = contenido.toString("latin1");
  for (const marca of texto.matchAll(/stream\r?\n/g)) {
    const inicio = marca.index + marca[0].length;
    const final = texto.indexOf("endstream", inicio);
    if (texto.slice(marca.index - 3, marca.index) === "end" || final < 0) {
      continue;
    }
    try {
      flujos.push(inflateSync(contenido.subarray(inicio, final)).toString("latin1"));
    } catch {
      continue;
    }
  }
  return flujos;
}

export function modulosDelQr(contenido: Buffer): number {
  for (const flujo of flujosDelPdf(contenido)) {
    const cuadros = [...flujo.matchAll(/([\d.-]+) ([\d.-]+) ([\d.-]+) ([\d.-]+) re\b/g)]
      .map((cuadro) => cuadro.slice(1).map(Number) as [number, number, number, number])
      .filter(([, , ancho, alto]) => ancho > 0 && Math.abs(ancho - alto) < 0.001);
    const lado = cuadros[0]?.[2] ?? 0;
    const iguales = cuadros.filter(([, , ancho]) => Math.abs(ancho - lado) < 0.001);
    if (iguales.length >= CUADROS_MINIMOS_DEL_QR) {
      const izquierdas = iguales.map(([x]) => x);
      return Math.round((Math.max(...izquierdas) - Math.min(...izquierdas)) / lado) + 1;
    }
  }
  return 0;
}

export function esLadoDeQr(modulos: number): boolean {
  return modulos >= 21 && (modulos - 17) % 4 === 0;
}

function sinEntidades(texto: string): string {
  return texto
    .replace(/&#(\d+);/g, (_, codigo: string) => String.fromCodePoint(Number(codigo)))
    .replace(/&#x([0-9a-f]+);/gi, (_, codigo: string) => String.fromCodePoint(Number.parseInt(codigo, 16)))
    .replaceAll("&lt;", "<")
    .replaceAll("&gt;", ">")
    .replaceAll("&quot;", '"')
    .replaceAll("&apos;", "'")
    .replaceAll("&amp;", "&");
}

function textosDe(xml: string): string {
  return sinEntidades([...xml.matchAll(/<t(?:\s[^>]*)?>([\s\S]*?)<\/t>/g)].map((parte) => parte[1] ?? "").join(""));
}

export type HojaDeCalculo = { nombre: string; filas: string[][] };

export function hojasDelXlsx(contenido: Buffer): HojaDeCalculo[] {
  const partes = unzipSync(new Uint8Array(contenido));
  const leer = (ruta: string): string => {
    const parte = partes[ruta];
    return parte ? strFromU8(parte) : "";
  };
  const comunes = [...leer("xl/sharedStrings.xml").matchAll(/<si>([\s\S]*?)<\/si>/g)].map((parte) => textosDe(parte[1] ?? ""));
  const relaciones = new Map(
    [...leer("xl/_rels/workbook.xml.rels").matchAll(/<Relationship\s[^>]*>/g)].map(([relacion]) => [
      /\bId="([^"]*)"/.exec(relacion)?.[1] ?? "",
      (/\bTarget="([^"]*)"/.exec(relacion)?.[1] ?? "").replace(/^\/?(?:xl\/)?/, ""),
    ]),
  );
  return [...leer("xl/workbook.xml").matchAll(/<sheet\s[^>]*>/g)].map(([hoja]) => {
    const xml = leer(`xl/${relaciones.get(/\br:id="([^"]*)"/.exec(hoja)?.[1] ?? "") ?? ""}`);
    const filas = [...xml.matchAll(/<row\b[^>]*>([\s\S]*?)<\/row>/g)].map((fila) => {
      const celdas: string[] = [];
      for (const celda of (fila[1] ?? "").matchAll(/<c\b([^>]*?)(?:\/>|>([\s\S]*?)<\/c>)/g)) {
        const letras = /\br="([A-Z]+)\d+"/.exec(celda[1] ?? "")?.[1] ?? "A";
        const columna = [...letras].reduce((suma, letra) => suma * 26 + letra.charCodeAt(0) - 64, 0) - 1;
        const interior = celda[2] ?? "";
        const valor = /<v>([\s\S]*?)<\/v>/.exec(interior)?.[1] ?? "";
        const tipo = /\bt="([^"]*)"/.exec(celda[1] ?? "")?.[1];
        while (celdas.length < columna) {
          celdas.push("");
        }
        celdas[columna] = tipo === "s" ? (comunes[Number(valor)] ?? "") : tipo === "inlineStr" ? textosDe(interior) : sinEntidades(valor);
      }
      return celdas;
    });
    return { nombre: sinEntidades(/\bname="([^"]*)"/.exec(hoja)?.[1] ?? ""), filas };
  });
}
