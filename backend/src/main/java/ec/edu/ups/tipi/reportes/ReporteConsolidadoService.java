package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.asistencias.AsistenciaService;
import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.avances.ResultadosService;
import ec.edu.ups.tipi.avances.dto.ConteoAvances;
import ec.edu.ups.tipi.avances.dto.ConteoProyectos;
import ec.edu.ups.tipi.avances.dto.ResumenResultadosResponse;
import ec.edu.ups.tipi.clubes.EstadoClub;
import ec.edu.ups.tipi.clubes.dto.ClubResponse;
import ec.edu.ups.tipi.evidencias.EvidenciaService;
import ec.edu.ups.tipi.evidencias.dto.ClubEvidenciasResponse;
import ec.edu.ups.tipi.evidencias.dto.ResumenEvidenciasResponse;
import ec.edu.ups.tipi.inscripciones.ConteoParticipantes;
import ec.edu.ups.tipi.inscripciones.InscripcionService;
import ec.edu.ups.tipi.instituciones.EstadoAdhesion;
import ec.edu.ups.tipi.reportes.AmbitoReportes.Ambito;
import ec.edu.ups.tipi.reportes.AsistenciaDelPeriodo.Acumulado;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.seguimiento.SeguimientoService;
import ec.edu.ups.tipi.seguimiento.dto.IndicadoresSeguimiento;
import ec.edu.ups.tipi.seguimiento.dto.InstitucionSeguimientoResponse;
import ec.edu.ups.tipi.seguimiento.dto.ResumenSeguimientoResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import static ec.edu.ups.tipi.reportes.ApoyoReportes.ACCION;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.ENTIDAD;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.ZONA;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.datosAl;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.fila;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.generado;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.texto;

@Service
@RequiredArgsConstructor
public class ReporteConsolidadoService {

    public static final String TITULO = "TIPI 3.0 · Informe consolidado";
    public static final String NOTA = "Abarca el período completo, con lo registrado hasta la fecha de los datos. La "
            + "última tabla explica cómo se calcula cada indicador.";
    public static final String DEL_PERIODO = "Período del informe";
    public static final String ESTADO_ACTUAL = "Estado actual: no depende del período";

    private final AmbitoReportes ambitos;
    private final ReporteInstitucionesService instituciones;
    private final InscripcionService inscripcionService;
    private final SeguimientoService seguimientoService;
    private final AsistenciaService asistenciaService;
    private final ResultadosService resultadosService;
    private final EvidenciaService evidenciaService;
    private final ApoyoReportes apoyo;
    private final AuditoriaService auditoria;

    public ArchivoReporte generar(FormatoReporte formato, Integer periodoId, Long institucionId,
                                  UsuarioPrincipal usuario) {
        Ambito ambito = ambitos.resolver(periodoId, institucionId, null, usuario);
        Datos datos = datos(ambito, institucionId, usuario);
        LocalDateTime ahora = LocalDateTime.now(ZONA);

        DocumentoReporte documento = documento(ambito, datos, usuario, ahora);
        byte[] contenido = apoyo.generar(documento, formato);
        String nombre = ambito.nombreArchivo("consolidado", ahora, formato);

        auditoria.registrar(ACCION, ENTIDAD, null, "reporte=CONSOLIDADO, formato=" + formato
                + ", periodoId=" + ambito.periodoId()
                + ", institucionId=" + ambito.institucion().filtroAuditoria() + ", archivo=" + nombre);
        return new ArchivoReporte(nombre, formato, contenido);
    }

    private Datos datos(Ambito ambito, Long institucionId, UsuarioPrincipal usuario) {
        Integer periodoId = ambito.periodoId();
        ResumenSeguimientoResponse seguimiento = seguimientoService.resumen(periodoId, institucionId, null, null,
                usuario);
        return new Datos(
                instituciones.instituciones(institucionId, EstadoAdhesion.ADHERIDA, usuario).size(),
                inscripcionService.contarParticipantes(
                        ambito.clubesIniciados().stream().map(ClubResponse::id).toList(), null, usuario),
                seguimiento,
                AsistenciaDelPeriodo.calcular(seguimiento, asistenciaService, usuario),
                resultadosService.resumen(periodoId, institucionId, usuario),
                evidenciaService.resumen(periodoId, institucionId, usuario));
    }

    DocumentoReporte documento(Ambito ambito, Datos datos, UsuarioPrincipal usuario, LocalDateTime ahora) {
        List<String> encabezado = List.of(
                "Período: " + texto(ambito.periodoNombre()),
                "Institución: " + ambito.institucion().etiqueta(),
                datosAl(ahora),
                generado(usuario, ahora),
                NOTA);

        List<SeccionReporte> secciones = new ArrayList<>();
        secciones.add(indicadores("Cobertura", cobertura(ambito, datos)));
        secciones.add(indicadores("Participación", participacion(datos.asistencia().total())));
        secciones.add(indicadores("Ejecución", ejecucion(datos.seguimiento().totales())));
        secciones.add(indicadores("Resultados", resultados(datos)));
        if (ambito.porInstitucion()) {
            secciones.add(new SeccionReporte("Por institución", tablaInstituciones(ambito, datos)));
        }
        secciones.add(new SeccionReporte("Cómo se calcula", tablaFormulas()));
        return new DocumentoReporte(TITULO, encabezado, secciones, ahora);
    }

    private static List<List<Object>> cobertura(Ambito ambito, Datos datos) {
        List<ClubResponse> clubes = ambito.clubes();
        return List.of(
                fila("Instituciones adheridas", datos.adheridas()),
                fila("Instituciones con clubes en el período",
                        clubes.stream().map(ClubResponse::institucionId).distinct().count()),
                fila("Clubes creados", (long) clubes.size()),
                fila("Clubes activos", contar(clubes, EstadoClub.ACTIVO)),
                fila("Clubes cerrados", contar(clubes, EstadoClub.CERRADO)),
                fila("Clubes suspendidos", contar(clubes, EstadoClub.SUSPENDIDO)),
                fila("Clubes planificados", contar(clubes, EstadoClub.PLANIFICADO)),
                fila("Estudiantes únicos", unicos(datos.participantes(), null)),
                fila("Docentes responsables", docentes(clubes)));
    }

    private static List<List<Object>> participacion(Acumulado a) {
        return List.of(
                fila("% de asistencia", a.asistencia()),
                fila("Presentes", a.presentes()),
                fila("Atrasados", a.atrasados()),
                fila("Ausentes", a.ausentes()),
                fila("Justificados", a.justificados()));
    }

    private static List<List<Object>> ejecucion(IndicadoresSeguimiento i) {
        return List.of(
                fila("Actividades planificadas", i.planificadas()),
                fila("Actividades canceladas", i.canceladas()),
                fila("Actividades ejecutadas", i.ejecutadas()),
                fila("Actividades pendientes", i.pendientes()),
                fila("% de ejecución", Porcentaje.de(i.porcentajeEjecucion())));
    }

    private static List<List<Object>> resultados(Datos datos) {
        ResumenResultadosResponse r = datos.resultados();
        ResumenEvidenciasResponse e = datos.evidencias();
        return List.of(
                fila("Proyectos desarrollados", r.proyectosDesarrollados()),
                fila("Prototipos desarrollados", r.proyectos().prototiposFinalizados()),
                fila("Avances registrados", r.avances().total()),
                fila("Clubes con evidencias", e.clubesConEvidencia()),
                fila("% de clubes con evidencias", Porcentaje.de(e.porcentajeClubesConEvidencia())));
    }

    private static TablaReporte tablaInstituciones(Ambito ambito, Datos datos) {
        Map<Long, List<ClubResponse>> clubes = ambito.clubes().stream().collect(Collectors.groupingBy(
                ClubResponse::institucionId, LinkedHashMap::new, Collectors.toList()));
        Map<Long, Acumulado> asistencia = datos.asistencia().porInstitucion();
        Map<Long, IndicadoresSeguimiento> ejecucion = datos.seguimiento().instituciones().stream().collect(
                Collectors.toMap(InstitucionSeguimientoResponse::institucionId,
                        InstitucionSeguimientoResponse::indicadores));
        Map<Long, ResultadosDeInstitucion> resultados = ResultadosDeInstitucion.agrupar(datos.resultados().clubes());
        Map<Long, List<ClubEvidenciasResponse>> evidencias = datos.evidencias().clubes().stream()
                .collect(Collectors.groupingBy(ClubEvidenciasResponse::institucionId));

        List<List<Object>> filas = new ArrayList<>();
        clubes.forEach((id, suyos) -> {
            Acumulado a = asistencia.get(id);
            IndicadoresSeguimiento i = ejecucion.get(id);
            ResultadosDeInstitucion r = resultados.getOrDefault(id, new ResultadosDeInstitucion(null, 0,
                    new ConteoProyectos(0, 0, 0, 0), new ConteoAvances(0, 0, 0)));
            List<ClubEvidenciasResponse> e = evidencias.getOrDefault(id, List.of());
            long conEvidencias = e.stream().filter(ClubEvidenciasResponse::conEvidencia).count();
            filas.add(fila(suyos.get(0).institucionNombre(), (long) suyos.size(), contar(suyos, EstadoClub.ACTIVO),
                    contar(suyos, EstadoClub.CERRADO), unicos(datos.participantes(), id), docentes(suyos),
                    a == null ? null : a.asistencia(), i == null ? 0L : i.ejecutadas(),
                    i == null ? null : Porcentaje.de(i.porcentajeEjecucion()), r.proyectos().finalizados(),
                    r.proyectos().prototiposFinalizados(), r.avances().total(), conEvidencias,
                    Porcentaje.de(conEvidencias, e.size())));
        });
        return new TablaReporte(List.of(
                ColumnaReporte.texto("Institución", 3f),
                ColumnaReporte.numerica("Clubes creados", 0.9f),
                ColumnaReporte.numerica("Clubes activos", 0.9f),
                ColumnaReporte.numerica("Clubes cerrados", 0.9f),
                ColumnaReporte.numerica("Estudiantes únicos", 1f),
                ColumnaReporte.numerica("Docentes responsables", 1f),
                ColumnaReporte.numerica("% de asistencia", 1f),
                ColumnaReporte.numerica("Actividades ejecutadas", 1f),
                ColumnaReporte.numerica("% de ejecución", 1f),
                ColumnaReporte.numerica("Proyectos desarrollados", 1f),
                ColumnaReporte.numerica("Prototipos desarrollados", 1f),
                ColumnaReporte.numerica("Avances registrados", 1f),
                ColumnaReporte.numerica("Clubes con evidencias", 1f),
                ColumnaReporte.numerica("% de clubes con evidencias", 1f)), filas);
    }

    private static TablaReporte tablaFormulas() {
        return new TablaReporte(List.of(
                ColumnaReporte.texto("Indicador", 2.4f),
                ColumnaReporte.texto("Cómo se calcula", 6f),
                ColumnaReporte.texto("Período", 2f)), List.of(
                fila("Instituciones adheridas", "Instituciones con estado de adhesión Adherida.", ESTADO_ACTUAL),
                fila("Instituciones con clubes en el período", "Instituciones distintas con al menos un club creado en "
                        + "el período, en cualquier estado.", DEL_PERIODO),
                fila("Clubes creados", "Todos los clubes del período: activos + cerrados + suspendidos + planificados, "
                        + "según su estado actual.", DEL_PERIODO),
                fila("Estudiantes únicos", "Personas distintas con alguna inscripción, en cualquier estado, en clubes "
                        + "que no están en Planificado. Cada persona cuenta una sola vez.", DEL_PERIODO),
                fila("Docentes responsables", "Docentes distintos a cargo de los clubes creados.", DEL_PERIODO),
                fila("% de asistencia", "(presentes + atrasados) / (registros de asistencia − justificados).",
                        DEL_PERIODO),
                fila("Actividades pendientes", "Actividades planificadas − canceladas − ejecutadas.", DEL_PERIODO),
                fila("% de ejecución", "Actividades ejecutadas / (planificadas − canceladas).", DEL_PERIODO),
                fila("Proyectos desarrollados", "Proyectos finalizados en clubes que no están en Planificado.",
                        DEL_PERIODO),
                fila("Prototipos desarrollados", "Proyectos finalizados de tipo prototipo. Ya están contados entre los "
                        + "proyectos desarrollados.", DEL_PERIODO),
                fila("Avances registrados", "Avances activos de club, de estudiantes y de proyectos.", DEL_PERIODO),
                fila("Clubes con evidencias", "Clubes que no están en Planificado con al menos una evidencia activa.",
                        DEL_PERIODO),
                fila("% de clubes con evidencias", "Clubes con evidencias / clubes que no están en Planificado.",
                        DEL_PERIODO)));
    }

    private static SeccionReporte indicadores(String titulo, List<List<Object>> filas) {
        return new SeccionReporte(titulo, new TablaReporte(List.of(
                ColumnaReporte.texto("Indicador", 3f),
                ColumnaReporte.numerica("Valor", 1.5f)), filas));
    }

    private static long contar(List<ClubResponse> clubes, EstadoClub estado) {
        return clubes.stream().filter(c -> c.estado() == estado).count();
    }

    private static long docentes(List<ClubResponse> clubes) {
        return clubes.stream().map(ClubResponse::docenteId).filter(Objects::nonNull).distinct().count();
    }

    private static long unicos(List<ConteoParticipantes> conteos, Long institucionId) {
        return conteos.stream()
                .filter(c -> c.curso() == null && c.clubId() == null
                        && Objects.equals(c.institucionId(), institucionId))
                .mapToLong(ConteoParticipantes::estudiantes).sum();
    }

    record Datos(long adheridas, List<ConteoParticipantes> participantes, ResumenSeguimientoResponse seguimiento,
                 AsistenciaDelPeriodo asistencia, ResumenResultadosResponse resultados,
                 ResumenEvidenciasResponse evidencias) {
    }
}
