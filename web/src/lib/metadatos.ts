import type { Metadata } from "next";
import { NOMBRE_CORTO } from "./proyecto";

type DatosDePagina = {
  titulo: string;
  descripcion: string;
  ruta: string;
};

export const TEXTO_DE_LA_IMAGEN =
  "TIPI 3.0, sistema de gestión de los clubes de robótica y programación de las unidades educativas fiscales de la Zona 8";

export const MEDIDAS_DE_LA_IMAGEN = { width: 1200, height: 630 } as const;

const IMAGEN_PARA_COMPARTIR = {
  url: "/opengraph-image",
  ...MEDIDAS_DE_LA_IMAGEN,
  alt: TEXTO_DE_LA_IMAGEN,
  type: "image/png",
};

export const GRAFICO_BASE: NonNullable<Metadata["openGraph"]> = {
  type: "website",
  locale: "es_EC",
  siteName: NOMBRE_CORTO,
};

export function metadatosDePagina({ titulo, descripcion, ruta }: DatosDePagina): Metadata {
  return {
    title: titulo,
    description: descripcion,
    alternates: { canonical: ruta },
    openGraph: {
      ...GRAFICO_BASE,
      title: `${titulo} · ${NOMBRE_CORTO}`,
      description: descripcion,
      url: ruta,
      images: [IMAGEN_PARA_COMPARTIR],
    },
    twitter: {
      card: "summary_large_image",
      title: `${titulo} · ${NOMBRE_CORTO}`,
      description: descripcion,
      images: [IMAGEN_PARA_COMPARTIR],
    },
  };
}
