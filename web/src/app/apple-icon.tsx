import { ImageResponse } from "next/og";

export const size = { width: 180, height: 180 };

export const contentType = "image/png";

export default function IconoDeApple() {
  return new ImageResponse(
    (
      <div
        style={{
          width: "100%",
          height: "100%",
          display: "flex",
          alignItems: "center",
          justifyContent: "center",
          background: "#0a0d14",
        }}
      >
        <svg width="180" height="180" viewBox="0 0 32 32">
          <path d="M9 10h14v3.4h-5.2V23h-3.6v-9.6H9z" fill="#5ab9fc" />
        </svg>
      </div>
    ),
    size,
  );
}
