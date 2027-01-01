package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.avances.ResultadosService;
import ec.edu.ups.tipi.avances.dto.ClubResultadosResponse;
import ec.edu.ups.tipi.avances.dto.CompetenciaResultadoResponse;
import ec.edu.ups.tipi.avances.dto.ConteoAvances;
import ec.edu.ups.tipi.avances.dto.ConteoProyectos;
import ec.edu.ups.tipi.avances.dto.ResumenResultadosResponse;
import ec.edu.ups.tipi.clubes.dto.ClubResponse;
import ec.edu.ups.tipi.proyectos.ProyectoService;
import ec.edu.ups.tipi.proyectos.dto.ProyectoReporteResponse;
import ec.edu.ups.tipi.reportes.AmbitoReportes.Ambito;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static ec.edu.ups.tipi.reportes.ApoyoReportes.ACCION;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.ENTIDAD;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.ZONA;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.datosAl;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.etiqueta;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.fila;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.generado;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.texto;

@Service
@RequiredArgsConstructor
public class ReporteResultadosService {

    public static final String TITULO = "TIPI 3.0 · Reporte de resultados educativos";
    public static final String NOTA_CLUBES = "Incluye los clubes del período que no están en estado Planificado, con "
            + "sus proyectos y sus avances activos.";
    public static final String NOTA_LOGRO = "% de logro = (logrado + destacado) / estudiantes evaluados, con el nivel "
            + "más reciente de cada estudiante en la competencia.";
    public static final String NOTA_FINALIZACION = "% de finalización = proyectos finalizados / (finalizados + en "
            + "desarrollo). Los prototipos finalizados ya están contados entre los finalizados.";

    private final AmbitoReportes ambitos;
    private final ResultadosService resultadosService;
    private final ProyectoService proyectoService;
    private final ApoyoReportes apoyo;
    private final AuditoriaService auditoria;

    public ArchivoReporte generar(FormatoReporte formato, Integer periodoId, Long institucionId, Long clubId,
                                  UsuarioPrincipal usuario) {
        Ambito ambito = ambitos.resolver(periodoId, institucionId, clubId, usuario);
        ResumenResultadosResponse resumen = resultadosService.resumen(ambito.periodoId(), institucionId, clubId,
                usuario);
        List<ProyectoReporteResponse> proyectos = proyectoService.listarDeClubes(
                ambito.clubesIniciados().stream().map(ClubResponse::id).toList(), usuario);
        LocalDateTime ahora = LocalDateTime.now(ZONA);

        DocumentoReporte documento = documento(ambito, resumen, proyectos, usuario, ahora);
        byte[] contenido = apoyo.generar(documento, formato);
        String nombre = ambito.nombreArchivo("resultados", ahora, formato);

        auditoria.registrar(ACCION, ENTIDAD, ambito.clubId(), "reporte=RESULTADOS, formato=" + formato + ", "
                + ambito.filtrosAuditoria() + ", archivo=" + nombre);
        return new ArchivoReporte(nombre, formato, contenido);
    }

    DocumentoReporte documento(Ambito ambito, ResumenResultadosResponse r, List<ProyectoReporteResponse> proyectos,
                               UsuarioPrincipal usuario, LocalDateTime ahora) {
        List<String> encabezado = List.of(
                "Período: " + texto(ambito.periodoNombre()),
                "Institución: " + ambito.institucion().etiqueta(),
                "Club: " + ambito.etiquetaClub(),
                datosAl(ahora),
                generado(usuario, ahora),
                NOTA_CLUBES,
                NOTA_LOGRO,
                NOTA_FINALIZACION);

        List<SeccionReporte> secciones = new ArrayList<>();
        secciones.add(new SeccionReporte("Totales", tablaTotales(r)));
        if (ambito.porInstitucion()) {
            secciones.add(new SeccionReporte("Por institución", tablaInstituciones(r.clubes())));
        }
        secciones.add(new SeccionReporte("Por club", tablaClubes(r.clubes())));
        secciones.add(new SeccionReporte("Competencias", tablaCompetencias(r.competencias())));
        secciones.add(new SeccionReporte("Proyectos", tablaProyectos(ambito.clubesIniciados(), proyectos)));
        return new DocumentoReporte(TITULO, encabezado, secciones, ahora);
    }

    private static TablaReporte tablaTotales(ResumenResultadosResponse r) {
        ConteoProyectos p = r.proyectos();
        ConteoAvances a = r.avances();
        return new TablaReporte(List.of(
                ColumnaReporte.texto("Indicador", 3f),
                ColumnaReporte.numerica("Valor", 1.5f)), List.of(
                fila("Clubes", r.totalClubes()),
                fila("Estudiantes únicos", r.participantesUnicos()),
                fila("Proyectos en desarrollo", p.enDesarrollo()),
                fila("Proyectos finalizados", p.finalizados()),
                fila("Prototipos finalizados", p.prototiposFinalizados()),
                fila("Proyectos cancelados", p.cancelados()),
                fila("% de finalización", Porcentaje.de(r.porcentajeFinalizacion())),
                fila("Estudiantes en proyectos", r.estudiantesEnProyectosUnicos()),
                fila("Avances del club", a.deClub()),
                fila("Avances de estudiantes", a.deEstudiantes()),
                fila("Avances de proyectos", a.deProyectos()),
                fila("Total de avances", a.total()),
                fila("Estudiantes con avance", r.estudiantesConAvanceUnicos()),
                fila("% de estudiantes con avance", Porcentaje.de(r.porcentajeEstudiantesConAvance()))));
    }

    private static TablaReporte tablaInstituciones(List<ClubResultadosResponse> clubes) {
        List<List<Object>> filas = new ArrayList<>();
        ResultadosDeInstitucion.agrupar(clubes).values().forEach(i -> filas.add(fila(i.nombre(), i.clubes(),
                i.proyectos().enDesarrollo(), i.proyectos().finalizados(), i.proyectos().prototiposFinalizados(),
                i.proyectos().cancelados(), i.finalizacion(), i.avances().deClub(), i.avances().deEstudiantes(),
                i.avances().deProyectos())));
        return new TablaReporte(List.of(
                ColumnaReporte.texto("Institución", 3.2f),
                ColumnaReporte.numerica("Clubes", 0.9f),
                ColumnaReporte.numerica("Proyectos en desarrollo", 1.1f),
                ColumnaReporte.numerica("Proyectos finalizados", 1.1f),
                ColumnaReporte.numerica("Prototipos finalizados", 1.1f),
                ColumnaReporte.numerica("Proyectos cancelados", 1.1f),
                ColumnaReporte.numerica("% de finalización", 1.1f),
                ColumnaReporte.numerica("Avances del club", 1f),
                ColumnaReporte.numerica("Avances de estudiantes", 1.1f),
                ColumnaReporte.numerica("Avances de proyectos", 1.1f)), filas);
    }

    private static TablaReporte tablaClubes(List<ClubResultadosResponse> clubes) {
        List<List<Object>> filas = new ArrayList<>();
        for (ClubResultadosResponse c : clubes) {
            filas.add(fila(c.institucionNombre(), c.clubNombre(), etiqueta(c.estadoClub()), c.participantes(),
                    c.proyectos().enDesarrollo(), c.proyectos().finalizados(), c.proyectos().prototiposFinalizados(),
                    c.proyectos().cancelados(), c.avances().deClub(), c.avances().deEstudiantes(),
                    c.avances().deProyectos(), c.estudiantesConAvance(), c.competenciasTrabajadas()));
        }
        return new TablaReporte(List.of(
                ColumnaReporte.texto("Institución", 2.4f),
                ColumnaReporte.texto("Club", 2f),
                ColumnaReporte.centrada("Estado", 1.1f),
                ColumnaReporte.numerica("Estudiantes únicos", 1f),
                ColumnaReporte.numerica("Proyectos en desarrollo", 1f),
                ColumnaReporte.numerica("Proyectos finalizados", 1f),
                ColumnaReporte.numerica("Prototipos finalizados", 1f),
                ColumnaReporte.numerica("Proyectos cancelados", 1f),
                ColumnaReporte.numerica("Avances del club", 0.9f),
                ColumnaReporte.numerica("Avances de estudiantes", 1f),
                ColumnaReporte.numerica("Avances de proyectos", 1f),
                ColumnaReporte.numerica("Estudiantes con avance", 1f),
                ColumnaReporte.numerica("Competencias trabajadas", 1.1f)), filas);
    }

    private static TablaReporte tablaCompetencias(List<CompetenciaResultadoResponse> competencias) {
        List<List<Object>> filas = new ArrayList<>();
        for (CompetenciaResultadoResponse c : competencias) {
            filas.add(fila(c.nombre(), c.sesionesTrabajadas(), c.clubesQueLaTrabajaron(), c.estudiantesEvaluados(),
                    c.nivelesActuales().inicial(), c.nivelesActuales().enProceso(), c.nivelesActuales().logrado(),
                    c.nivelesActuales().destacado(), Porcentaje.de(c.porcentajeLogrado())));
        }
        return new TablaReporte(List.of(
                ColumnaReporte.texto("Competencia", 3.2f),
                ColumnaReporte.numerica("Sesiones en que se trabajó", 1.2f),
                ColumnaReporte.numerica("Clubes que la trabajaron", 1.2f),
                ColumnaReporte.numerica("Estudiantes evaluados", 1.2f),
                ColumnaReporte.numerica("Inicial", 1f),
                ColumnaReporte.numerica("En proceso", 1f),
                ColumnaReporte.numerica("Logrado", 1f),
                ColumnaReporte.numerica("Destacado", 1f),
                ColumnaReporte.numerica("% de logro", 1f)), filas);
    }

    private static TablaReporte tablaProyectos(List<ClubResponse> clubes, List<ProyectoReporteResponse> proyectos) {
        Map<Long, List<ProyectoReporteResponse>> porClub = proyectos.stream()
                .collect(Collectors.groupingBy(ProyectoReporteResponse::clubId));
        List<List<Object>> filas = new ArrayList<>();
        for (ClubResponse club : clubes) {
            porClub.getOrDefault(club.id(), List.of()).forEach(p -> filas.add(fila(club.institucionNombre(),
                    club.nombre(), p.titulo(), etiqueta(p.tipo()), etiqueta(p.estado()), p.docenteNombre(),
                    p.fechaInicio(), p.fechaFinPrevista(), p.fechaFinalizacion())));
        }
        return new TablaReporte(List.of(
                ColumnaReporte.texto("Institución", 2.6f),
                ColumnaReporte.texto("Club", 2.1f),
                ColumnaReporte.texto("Proyecto", 2.8f),
                ColumnaReporte.centrada("Tipo", 1.1f),
                ColumnaReporte.centrada("Estado", 1.2f),
                ColumnaReporte.texto("Docente tutor", 2f),
                ColumnaReporte.centrada("Fecha de inicio", 1.1f),
                ColumnaReporte.centrada("Fecha de fin prevista", 1.1f),
                ColumnaReporte.centrada("Fecha de finalización", 1.2f)), filas);
    }
}
