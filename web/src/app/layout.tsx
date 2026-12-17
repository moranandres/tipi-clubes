import type { Metadata, Viewport } from "next";
import { DM_Mono, Instrument_Sans } from "next/font/google";
import { ThemeProvider } from "next-themes";
import { GRAFICO_BASE } from "@/lib/metadatos";
import { NOMBRE_CORTO, TITULO_DEL_SITIO, URL_DEL_SITIO } from "@/lib/proyecto";
import "./globals.css";

const fuenteTexto = Instrument_Sans({
  variable: "--fuente-texto",
  subsets: ["latin"],
  axes: ["wdth"],
  display: "swap",
});

const fuenteMono = DM_Mono({
  variable: "--fuente-mono",
  subsets: ["latin"],
  weight: ["400", "500"],
  display: "swap",
});

const DESCRIPCION_DEL_SITIO =
  "TIPI 3.0 registra instituciones, clubes, sesiones y evidencias de los clubes de robótica y programación de las unidades educativas fiscales de la Zona 8.";

export const metadata: Metadata = {
  metadataBase: new URL(URL_DEL_SITIO),
  applicationName: NOMBRE_CORTO,
  title: {
    default: TITULO_DEL_SITIO,
    template: `%s · ${NOMBRE_CORTO}`,
  },
  description: DESCRIPCION_DEL_SITIO,
  openGraph: {
    ...GRAFICO_BASE,
    title: TITULO_DEL_SITIO,
    description: DESCRIPCION_DEL_SITIO,
  },
  twitter: {
    card: "summary_large_image",
    title: TITULO_DEL_SITIO,
    description: DESCRIPCION_DEL_SITIO,
  },
};

export const viewport: Viewport = {
  themeColor: [
    { media: "(prefers-color-scheme: dark)", color: "#0a0d14" },
    { media: "(prefers-color-scheme: light)", color: "#eef0f3" },
  ],
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html
      lang="es"
      data-scroll-behavior="smooth"
      className={`${fuenteTexto.variable} ${fuenteMono.variable} antialiased`}
      suppressHydrationWarning
    >
      <body className="flex min-h-dvh flex-col">
        <ThemeProvider
          attribute="data-theme"
          defaultTheme="system"
          enableSystem
          disableTransitionOnChange
          storageKey="tipi-tema"
        >
          <a
            href="#contenido"
            className="sr-only focus-visible:not-sr-only focus-visible:fixed focus-visible:left-4 focus-visible:top-4 focus-visible:z-50 focus-visible:rounded-control focus-visible:bg-acento focus-visible:px-4 focus-visible:py-2 focus-visible:text-sobre-acento"
          >
            Saltar al contenido
          </a>
          {children}
        </ThemeProvider>
      </body>
    </html>
  );
}
