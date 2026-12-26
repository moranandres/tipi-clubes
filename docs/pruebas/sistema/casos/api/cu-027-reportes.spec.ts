import type { Respuesta } from "../../apoyo/api.ts";
import { hojasDelXlsx } from "../../apoyo/archivos.ts";
import { caso, type Caso } from "../../apoyo/caso.ts";
import {
  crearClub,
  crearCurso,
  crearEjecutada,
  crearIntegrante,
  emitirCertificadoDeCurso,
  periodoVigente,
  registrarAsistencia,
  terminarCurso,
} from "../../apoyo/datos.ts";
import { hoy } from "../../apoyo/fechas.ts";

const XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

async function reportesExportados(e: Caso): Promise<number | undefined> {
  const { datos } = await e.consultar("marina", "GET", "/api/auditoria", {
    consulta: { accion: "REPORTE_EXPORTADO", usuario: e.usuarioDe("tomas"), desde: hoy(), hasta: hoy() },
  });
  return datos.totalElementos;
}

function filasDelClub(contenido: Buffer, hoja: string, club: string): Record<string, string>[] {
  const filas = hojasDelXlsx(contenido).find(({ nombre }) => nombre === hoja)?.filas ?? [];
  const inicio = filas.findIndex((fila) => fila.includes("Club"));
  const titulos = filas[inicio] ?? [];
  return filas
    .slice(inicio + 1)
    .map((fila) => Object.fromEntries(titulos.map((titulo, columna) => [titulo, fila[columna] ?? ""])))
    .filter((fila) => fila["Club"] === club);
}

caso("CU-027-EE-1-PP-2", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 027-1-2"));
  const curso = await crearCurso(e, club, e.nombre("Curso de ensayo CP 027-1-2"));
  const integrante = await crearIntegrante(e, club, "Nahuel", "Carpio Terán", curso);
  const actividad = await crearEjecutada(e, club, e.nombre("Sesión de ensayo CP 027-1-2"));
  await registrarAsistencia(e, actividad.id, [{ estudianteId: integrante.id, estado: "PRESENTE" }]);
  await emitirCertificadoDeCurso(e, "PARTICIPACION_CURSO", await terminarCurso(e, curso, integrante));
  const consulta = { formato: "XLSX", periodoId: (await periodoVigente(e, "tomas")).id } as const;
  const exportadosAntes = (await reportesExportados(e)) ?? 0;

  const comprobarArchivo = (reporte: Respuesta<unknown>) => {
    e.igual("tipo del archivo", reporte.tipo.split(";", 1)[0], XLSX);
    return reporte.bytes;
  };
  const seguimiento = comprobarArchivo(await e.paso(1, "tomas", "GET", "/api/reportes/seguimiento", { consulta }));
  const asistencia = comprobarArchivo(await e.paso(2, "tomas", "GET", "/api/reportes/asistencia", { consulta }));
  const certificados = comprobarArchivo(await e.paso(3, "tomas", "GET", "/api/reportes/certificados", { consulta }));

  await e.pasoManual(4, async () => {
    await e.variante("Seguimiento", async () => {
      const filas = filasDelClub(seguimiento, "Por club", club.nombre);
      e.igual(
        "actividades ejecutadas y cumplimiento",
        filas.map((fila) => [Number(fila["Ejecutadas"]), Number(fila["% cumplimiento"])]),
        [[1, 1]],
      );
    });
    await e.variante("Asistencia", async () => {
      const filas = filasDelClub(asistencia, "Por club", club.nombre);
      e.igual(
        "sesiones ejecutadas, presentes y asistencia",
        filas.map((fila) => [Number(fila["Sesiones ejecutadas"]), Number(fila["Presentes"]), Number(fila["% asistencia"])]),
        [[1, 1, 1]],
      );
    });
    await e.variante("Certificados", async () => {
      const filas = filasDelClub(certificados, "Por club", club.nombre);
      e.igual("certificados y anulados", filas.map((fila) => [Number(fila["Total"]), Number(fila["Anulados"])]), [[1, 0]]);
      const detalle = filasDelClub(certificados, "Certificados", club.nombre);
      e.igual("estado de los certificados", detalle.map((fila) => fila["Estado"]), ["Vigente"]);
    });
  });
  e.igual("registros REPORTE_EXPORTADO", await reportesExportados(e), exportadosAntes + 3);
});
