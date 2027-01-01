import type { NextRequest } from "next/server";
import { descargarReporte } from "@/lib/api/reportes";

export function GET(request: NextRequest) {
  return descargarReporte(request, "participantes");
}
