import { ImageResponse } from "next/og";
import { MEDIDAS_DE_LA_IMAGEN, TEXTO_DE_LA_IMAGEN } from "@/lib/metadatos";

export const alt = TEXTO_DE_LA_IMAGEN;

export const size = { ...MEDIDAS_DE_LA_IMAGEN };

export const contentType = "image/png";

const FONDO = "#0a0d14";
const SUPERFICIE = "#121826";
const TINTA = "#eef0f3";
const TENUE = "#97a0b3";
const ACENTO = "#5ab9fc";

export default function ImagenParaCompartir() {
  return new ImageResponse(
    (
      <div
        style={{
          width: "100%",
          height: "100%",
          display: "flex",
          flexDirection: "column",
          justifyContent: "space-between",
          padding: "72px 80px",
          background: FONDO,
          color: TINTA,
        }}
      >
        <div style={{ display: "flex", alignItems: "center", gap: 24 }}>
          <svg width="88" height="88" viewBox="0 0 32 32">
            <rect width="32" height="32" rx="8" fill={SUPERFICIE} />
            <path d="M9 10h14v3.4h-5.2V23h-3.6v-9.6H9z" fill={ACENTO} />
          </svg>
          <div style={{ display: "flex", alignItems: "baseline", gap: 14, fontSize: 52, fontWeight: 600 }}>
            <span>TIPI</span>
            <span style={{ color: ACENTO }}>3.0</span>
          </div>
        </div>
        <div style={{ display: "flex", flexDirection: "column", gap: 24 }}>
          <div style={{ display: "flex", fontSize: 76, fontWeight: 600, lineHeight: 1.05, letterSpacing: -2 }}>
            Clubes de robótica y programación
          </div>
          <div style={{ display: "flex", fontSize: 34, lineHeight: 1.3, color: TENUE, maxWidth: 940 }}>
            Gestión administrativa de los clubes de las unidades educativas fiscales de la Zona 8,
            Guayaquil.
          </div>
        </div>
        <div style={{ display: "flex", height: 6, width: 160, background: ACENTO, borderRadius: 3 }} />
      </div>
    ),
    size,
  );
}
