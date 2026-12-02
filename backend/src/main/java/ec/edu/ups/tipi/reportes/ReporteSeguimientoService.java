package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.reportes.ApoyoReportes.InstitucionReporte;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.seguimiento.SeguimientoService;
import ec.edu.ups.tipi.seguimiento.dto.ActividadSeguimientoResponse;
import ec.edu.ups.tipi.seguimiento.dto.ClubSeguimientoResponse;
import ec.edu.ups.tipi.seguimiento.dto.IndicadoresSeguimiento;
import ec.edu.ups.tipi.seguimiento.dto.InstitucionSeguimientoResponse;
import ec.edu.ups.tipi.seguimiento.dto.MesSeguimientoResponse;
import ec.edu.ups.tipi.seguimiento.dto.ParametrosSeguimientoResponse;
import ec.edu.ups.tipi.seguimiento.dto.ResumenSeguimientoResponse;
import ec.edu.ups.tipi.seguimiento.dto.SeguimientoClubResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;

import static ec.edu.ups.tipi.reportes.ApoyoReportes.ACCION;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.ENTIDAD;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.ES;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.SELLO;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.ZONA;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.etiqueta;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.fila;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.generado;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.slug;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.texto;

@Service
@RequiredArgsConstructor
public class ReporteSeguimientoService {

    public static final String TITULO_RESUMEN = "TIPI 3.0 · Reporte de seguimiento de actividades";
    public static final String TITULO_CLUB = "TIPI 3.0 · Reporte de seguimiento de actividades del club";

    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

    private final SeguimientoService seguimiento;
    private final ApoyoReportes apoyo;
    private final AuditoriaService auditoria;

    public ArchivoReporte resumen(FormatoReporte formato, Integer periodoId, Long institucionId, LocalDate desde,
                                  LocalDate hasta, UsuarioPrincipal usuario) {
        ResumenSeguimientoResponse r = seguimiento.resumen(periodoId, institucionId, desde, hasta, usuario);
        LocalDateTime ahora = LocalDateTime.now(ZONA);
        InstitucionReporte institucion = apoyo.institucion(r, institucionId, usuario);

        DocumentoReporte documento = documentoResumen(r, institucion.etiqueta(), usuario, ahora);
        byte[] contenido = apoyo.generar(documento, formato);
        String nombre = "seguimiento_" + slug(r.periodoNombre()) + "_" + institucion.sufijoArchivo() + "_"
                + ahora.format(SELLO) + "." + formato.extension();

        auditoria.registrar(ACCION, ENTIDAD, null, "reporte=SEGUIMIENTO_RESUMEN, formato=" + formato
                + ", periodoId=" + r.periodoId()
                + ", institucionId=" + institucion.filtroAuditoria()
                + ", desde=" + r.desde() + ", hasta=" + r.hasta() + ", archivo=" + nombre);
        return new ArchivoReporte(nombre, formato, contenido);
    }

    public ArchivoReporte club(FormatoReporte formato, Long clubId, LocalDate desde, LocalDate hasta,
                               UsuarioPrincipal usuario) {
        SeguimientoClubResponse c = seguimiento.club(clubId, desde, hasta, usuario);
        LocalDateTime ahora = LocalDateTime.now(ZONA);

        DocumentoReporte documento = documentoClub(c, usuario, ahora);
        byte[] contenido = apoyo.generar(documento, formato);
        String nombre = "seguimiento-club_" + c.clubId() + "_" + ahora.format(SELLO) + "." + formato.extension();

        auditoria.registrar(ACCION, ENTIDAD, c.clubId(), "reporte=SEGUIMIENTO_CLUB, formato=" + formato
                + ", clubId=" + c.clubId() + ", periodoId=" + c.periodoId()
                + ", desde=" + c.desde() + ", hasta=" + c.hasta() + ", archivo=" + nombre);
        return new ArchivoReporte(nombre, formato, contenido);
    }

    DocumentoReporte documentoResumen(ResumenSeguimientoResponse r, String institucion, UsuarioPrincipal usuario,
                                      LocalDateTime ahora) {
        List<String> encabezado = List.of(
                "Período: " + r.periodoNombre(),
                "Institución: " + institucion,
                "Rango: " + FormatoValores.fecha(r.desde()) + " – " + FormatoValores.fecha(r.hasta()),
                "Fecha de corte: " + FormatoValores.fecha(r.fechaCorte()),
                umbrales(r.parametros()),
                generado(usuario, ahora));

        List<List<Object>> totales = new ArrayList<>();
        totales.add(fila("Total de clubes", r.totalClubes()));
        totales.add(fila("Clubes adecuados", r.clubesAdecuados()));
        totales.add(fila("Clubes en riesgo", r.clubesEnRiesgo()));
        totales.add(fila("Clubes críticos", r.clubesCriticos()));
        totales.add(fila("Clubes sin datos", r.clubesSinDatos()));
        totales.addAll(indicadores(r.totales()));

        List<List<Object>> instituciones = new ArrayList<>();
        for (InstitucionSeguimientoResponse i : r.instituciones()) {
            IndicadoresSeguimiento ind = i.indicadores();
            instituciones.add(fila(i.institucionNombre(), i.clubes(), ind.planificadas(), ind.ejecutadas(),
                    ind.vencidas(), Porcentaje.de(ind.porcentajeEjecucion()),
                    Porcentaje.de(ind.porcentajeCumplimiento()), Porcentaje.de(ind.porcentajeHoras()),
                    etiqueta(ind.estado())));
        }

        List<List<Object>> clubes = new ArrayList<>();
        for (ClubSeguimientoResponse c : r.clubes()) {
            IndicadoresSeguimiento ind = c.indicadores();
            clubes.add(fila(c.institucionNombre(), c.clubNombre(), c.docenteNombre(), etiqueta(c.estadoClub()),
                    c.ultimaEjecucion(), c.proximaActividad(), ind.planificadas(), ind.ejecutadas(), ind.vencidas(),
                    Porcentaje.de(ind.porcentajeCumplimiento()), Porcentaje.de(ind.porcentajeRegistroOportuno()),
                    etiqueta(ind.estado())));
        }

        return new DocumentoReporte(TITULO_RESUMEN, encabezado, List.of(
                new SeccionReporte("Totales", tablaIndicadores(totales)),
                new SeccionReporte("Por institución", new TablaReporte(List.of(
                        ColumnaReporte.texto("Institución", 4f),
                        ColumnaReporte.numerica("Clubes", 1f),
                        ColumnaReporte.numerica("Planificadas", 1.3f),
                        ColumnaReporte.numerica("Ejecutadas", 1.3f),
                        ColumnaReporte.numerica("Vencidas", 1.2f),
                        ColumnaReporte.numerica("% ejecución", 1.3f),
                        ColumnaReporte.numerica("% cumplimiento", 1.5f),
                        ColumnaReporte.numerica("% horas", 1.2f),
                        ColumnaReporte.centrada("Estado", 1.3f)), instituciones)),
                new SeccionReporte("Por club", new TablaReporte(List.of(
                        ColumnaReporte.texto("Institución", 2.6f),
                        ColumnaReporte.texto("Club", 2.2f),
                        ColumnaReporte.texto("Docente", 2f),
                        ColumnaReporte.centrada("Estado del club", 1.2f),
                        ColumnaReporte.centrada("Última ejecución", 1.2f),
                        ColumnaReporte.centrada("Próxima actividad", 1.2f),
                        ColumnaReporte.numerica("Planificadas", 1.1f),
                        ColumnaReporte.numerica("Ejecutadas", 1.1f),
                        ColumnaReporte.numerica("Vencidas", 1f),
                        ColumnaReporte.numerica("% cumplimiento", 1.2f),
                        ColumnaReporte.numerica("% registro oportuno", 1.2f),
                        ColumnaReporte.centrada("Semáforo", 1.1f)), clubes)),
                new SeccionReporte("Por mes", tablaMeses(r.meses()))), ahora);
    }

    DocumentoReporte documentoClub(SeguimientoClubResponse c, UsuarioPrincipal usuario, LocalDateTime ahora) {
        List<String> encabezado = List.of(
                "Club: " + c.clubNombre(),
                "Institución: " + texto(c.institucionNombre()),
                "Docente: " + texto(c.docenteNombre()),
                "Período: " + c.periodoNombre(),
                "Rango: " + FormatoValores.fecha(c.desde()) + " – " + FormatoValores.fecha(c.hasta()),
                "Fecha de corte: " + FormatoValores.fecha(c.fechaCorte()),
                umbrales(c.parametros()),
                generado(usuario, ahora));

        List<List<Object>> indicadores = new ArrayList<>();
        indicadores.add(fila("Estado del club", etiqueta(c.estadoClub())));
        indicadores.addAll(indicadores(c.indicadores()));

        List<List<Object>> actividades = new ArrayList<>();
        for (ActividadSeguimientoResponse a : c.actividades()) {
            actividades.add(fila(a.fecha(), horario(a.horaInicio(), a.horaFin()), a.tema(), a.cursoNombre(),
                    a.responsableNombre(), etiqueta(a.estado()), etiqueta(a.situacion()), a.reprogramaciones(),
                    a.diasDeAtraso(), a.fechaRegistroEjecucion(), siNo(a.registroOportuno())));
        }

        return new DocumentoReporte(TITULO_CLUB, encabezado, List.of(
                new SeccionReporte("Indicadores del club", tablaIndicadores(indicadores)),
                new SeccionReporte("Por mes", tablaMeses(c.meses())),
                new SeccionReporte("Actividades", new TablaReporte(List.of(
                        ColumnaReporte.centrada("Fecha", 1.1f),
                        ColumnaReporte.centrada("Horario", 1.2f),
                        ColumnaReporte.texto("Tema", 3f),
                        ColumnaReporte.texto("Curso", 2f),
                        ColumnaReporte.texto("Responsable", 2f),
                        ColumnaReporte.centrada("Estado", 1.1f),
                        ColumnaReporte.centrada("Situación", 1.2f),
                        ColumnaReporte.numerica("Reprogramaciones", 1.3f),
                        ColumnaReporte.numerica("Días de atraso", 1.1f),
                        ColumnaReporte.centrada("Fecha de registro", 1.2f),
                        ColumnaReporte.centrada("Registro oportuno", 1.1f)), actividades))), ahora);
    }

    private TablaReporte tablaIndicadores(List<List<Object>> filas) {
        return new TablaReporte(List.of(
                ColumnaReporte.texto("Indicador", 3f),
                ColumnaReporte.numerica("Valor", 1.5f)), filas);
    }

    private TablaReporte tablaMeses(List<MesSeguimientoResponse> meses) {
        List<List<Object>> filas = new ArrayList<>();
        for (MesSeguimientoResponse m : meses) {
            IndicadoresSeguimiento ind = m.indicadores();
            filas.add(fila(mes(m.mes()), m.desde(), m.hasta(), ind.planificadas(), ind.ejecutadas(), ind.vencidas(),
                    Porcentaje.de(ind.porcentajeEjecucion()), Porcentaje.de(ind.porcentajeCumplimiento()),
                    Porcentaje.de(ind.porcentajeHoras()), etiqueta(ind.estado())));
        }
        return new TablaReporte(List.of(
                ColumnaReporte.texto("Mes", 1.8f),
                ColumnaReporte.centrada("Desde", 1.2f),
                ColumnaReporte.centrada("Hasta", 1.2f),
                ColumnaReporte.numerica("Planificadas", 1.2f),
                ColumnaReporte.numerica("Ejecutadas", 1.2f),
                ColumnaReporte.numerica("Vencidas", 1.1f),
                ColumnaReporte.numerica("% ejecución", 1.2f),
                ColumnaReporte.numerica("% cumplimiento", 1.4f),
                ColumnaReporte.numerica("% horas", 1.1f),
                ColumnaReporte.centrada("Estado", 1.2f)), filas);
    }

    private List<List<Object>> indicadores(IndicadoresSeguimiento i) {
        List<List<Object>> filas = new ArrayList<>();
        filas.add(fila("Actividades planificadas", i.planificadas()));
        filas.add(fila("Actividades canceladas", i.canceladas()));
        filas.add(fila("Actividades ejecutadas", i.ejecutadas()));
        filas.add(fila("Actividades pendientes", i.pendientes()));
        filas.add(fila("Actividades vencidas", i.vencidas()));
        filas.add(fila("Actividades reprogramadas", i.reprogramadas()));
        filas.add(fila("Horas planificadas", i.horasPlanificadas()));
        filas.add(fila("Horas ejecutadas", i.horasEjecutadas()));
        filas.add(fila("% de ejecución", Porcentaje.de(i.porcentajeEjecucion())));
        filas.add(fila("% de cumplimiento", Porcentaje.de(i.porcentajeCumplimiento())));
        filas.add(fila("% de horas ejecutadas", Porcentaje.de(i.porcentajeHoras())));
        filas.add(fila("% de reprogramación", Porcentaje.de(i.porcentajeReprogramacion())));
        filas.add(fila("% de apego a la fecha", Porcentaje.de(i.porcentajeApegoFecha())));
        filas.add(fila("% de registro oportuno", Porcentaje.de(i.porcentajeRegistroOportuno())));
        filas.add(fila("Estado del semáforo", etiqueta(i.estado())));
        return filas;
    }

    private String umbrales(ParametrosSeguimientoResponse p) {
        return "Umbrales vigentes: adecuado desde " + FormatoValores.porcentaje(p.umbralAdecuado())
                + "; mínimo " + FormatoValores.porcentaje(p.umbralMinimo())
                + "; días de gracia para registrar: " + p.diasGraciaRegistro();
    }

    private String mes(String valor) {
        YearMonth mes = YearMonth.parse(valor);
        String nombre = mes.getMonth().getDisplayName(TextStyle.FULL_STANDALONE, ES);
        return Character.toUpperCase(nombre.charAt(0)) + nombre.substring(1) + " " + mes.getYear();
    }

    private String horario(LocalTime inicio, LocalTime fin) {
        if (inicio == null) {
            return null;
        }
        return fin == null ? inicio.format(HORA) : inicio.format(HORA) + "–" + fin.format(HORA);
    }

    private String siNo(Boolean valor) {
        return valor == null ? null : valor ? "Sí" : "No";
    }
}
