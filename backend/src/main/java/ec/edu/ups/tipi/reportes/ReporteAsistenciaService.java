package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.asistencias.AsistenciaService;
import ec.edu.ups.tipi.asistencias.dto.ConteoAsistencia;
import ec.edu.ups.tipi.asistencias.dto.EstudianteAsistenciaMinimaResponse;
import ec.edu.ups.tipi.asistencias.dto.EstudianteAsistenciaResponse;
import ec.edu.ups.tipi.asistencias.dto.EstudianteAsistenciaVista;
import ec.edu.ups.tipi.asistencias.dto.ResumenAsistenciaResponse;
import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.clubes.Club;
import ec.edu.ups.tipi.clubes.ClubRepository;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.docentes.DocenteRepository;
import ec.edu.ups.tipi.instituciones.Institucion;
import ec.edu.ups.tipi.instituciones.InstitucionRepository;
import ec.edu.ups.tipi.periodos.PeriodoAcademico;
import ec.edu.ups.tipi.periodos.PeriodoRepository;
import ec.edu.ups.tipi.reportes.ApoyoReportes.InstitucionReporte;
import ec.edu.ups.tipi.reportes.AsistenciaDelPeriodo.Acumulado;
import ec.edu.ups.tipi.reportes.AsistenciaDelPeriodo.ClubAsistencia;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.seguimiento.SeguimientoService;
import ec.edu.ups.tipi.seguimiento.dto.ClubSeguimientoResponse;
import ec.edu.ups.tipi.seguimiento.dto.ResumenSeguimientoResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static ec.edu.ups.tipi.reportes.ApoyoReportes.ACCION;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.ENTIDAD;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.SELLO;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.ZONA;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.fila;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.generado;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.slug;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.texto;

@Service
@RequiredArgsConstructor
public class ReporteAsistenciaService {

    public static final String TITULO_RESUMEN = "TIPI 3.0 · Reporte de asistencia";
    public static final String TITULO_CLUB = "TIPI 3.0 · Reporte de asistencia del club";
    public static final String NOTA_CALCULO = "Asistencia = (presentes + atrasados) / (registros − justificados)";
    public static final String TODOS_LOS_CURSOS = "Todos los cursos";

    private final SeguimientoService seguimiento;
    private final AsistenciaService asistencia;
    private final ClubRepository clubRepository;
    private final InstitucionRepository institucionRepository;
    private final DocenteRepository docenteRepository;
    private final PeriodoRepository periodoRepository;
    private final ApoyoReportes apoyo;
    private final AuditoriaService auditoria;

    public ArchivoReporte resumen(FormatoReporte formato, Integer periodoId, Long institucionId, LocalDate desde,
                                  LocalDate hasta, UsuarioPrincipal usuario) {
        ResumenSeguimientoResponse r = seguimiento.resumen(periodoId, institucionId, desde, hasta, usuario);
        AsistenciaDelPeriodo calculo = AsistenciaDelPeriodo.calcular(r, asistencia, usuario);
        LocalDateTime ahora = LocalDateTime.now(ZONA);
        InstitucionReporte institucion = apoyo.institucion(r, institucionId, usuario);

        DocumentoReporte documento = documentoResumen(r, institucion, calculo, usuario, ahora);
        byte[] contenido = apoyo.generar(documento, formato);
        String nombre = "asistencia_" + slug(r.periodoNombre()) + "_" + institucion.sufijoArchivo() + "_"
                + ahora.format(SELLO) + "." + formato.extension();

        auditoria.registrar(ACCION, ENTIDAD, null, "reporte=ASISTENCIA_RESUMEN, formato=" + formato
                + ", periodoId=" + r.periodoId()
                + ", institucionId=" + institucion.filtroAuditoria()
                + ", desde=" + r.desde() + ", hasta=" + r.hasta() + ", archivo=" + nombre);
        return new ArchivoReporte(nombre, formato, contenido);
    }

    public ArchivoReporte club(FormatoReporte formato, Long clubId, Long cursoId, LocalDate desde, LocalDate hasta,
                               UsuarioPrincipal usuario) {
        ResumenAsistenciaResponse a = asistencia.resumen(clubId, cursoId, desde, hasta, usuario);
        Club club = clubRepository.findById(a.clubId()).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "Club no encontrado."));
        DatosClub datos = new DatosClub(
                institucionRepository.findById(club.getInstitucionId()).map(Institucion::getNombre).orElse(null),
                club.getDocenteId() == null ? null : docenteRepository.findById(club.getDocenteId())
                        .map(d -> d.getApellidos() + " " + d.getNombres()).orElse(null),
                periodoRepository.findById(club.getPeriodoId()).map(PeriodoAcademico::getNombre).orElse(null));
        LocalDateTime ahora = LocalDateTime.now(ZONA);

        DocumentoReporte documento = documentoClub(a, datos, usuario, ahora);
        byte[] contenido = apoyo.generar(documento, formato);
        String nombre = "asistencia-club_" + a.clubId() + (a.cursoId() == null ? "" : "_curso-" + a.cursoId())
                + "_" + ahora.format(SELLO) + "." + formato.extension();

        auditoria.registrar(ACCION, ENTIDAD, a.clubId(), "reporte=ASISTENCIA_CLUB, formato=" + formato
                + ", clubId=" + a.clubId() + ", cursoId=" + (a.cursoId() == null ? "todos" : a.cursoId())
                + ", desde=" + a.desde() + ", hasta=" + a.hasta() + ", archivo=" + nombre);
        return new ArchivoReporte(nombre, formato, contenido);
    }

    DocumentoReporte documentoResumen(ResumenSeguimientoResponse r, InstitucionReporte institucion,
                                      AsistenciaDelPeriodo calculo, UsuarioPrincipal usuario, LocalDateTime ahora) {
        List<String> encabezado = List.of(
                "Período: " + r.periodoNombre(),
                "Institución: " + institucion.etiqueta(),
                rango(r.desde(), r.hasta()),
                generado(usuario, ahora),
                NOTA_CALCULO);

        Map<Long, String> nombres = new LinkedHashMap<>();
        List<List<Object>> filasClubes = new ArrayList<>();
        for (ClubAsistencia ca : calculo.clubes()) {
            ClubSeguimientoResponse c = ca.club();
            ResumenAsistenciaResponse a = ca.asistencia();
            nombres.putIfAbsent(c.institucionId(), c.institucionNombre());
            ConteoAsistencia conteo = a.conteo();
            filasClubes.add(fila(c.institucionNombre(), c.clubNombre(), c.docenteNombre(), a.sesionesEjecutadas(),
                    a.registrosEsperados(), a.registrosTomados(), Porcentaje.de(a.porcentajeCompletitud()),
                    conteo.presentes(), conteo.atrasados(), conteo.ausentes(), conteo.justificados(),
                    Porcentaje.de(a.porcentajeAsistencia())));
        }

        Map<Long, Acumulado> porInstitucion = calculo.porInstitucion();
        List<SeccionReporte> secciones = new ArrayList<>();
        secciones.add(new SeccionReporte("Totales", new TablaReporte(columnasAgregadas(false),
                List.of(filaAgregada(calculo.total())))));
        if (!institucion.soloDocente() && porInstitucion.size() > 1) {
            List<List<Object>> filas = new ArrayList<>();
            porInstitucion.forEach((id, acumulado) -> {
                List<Object> fila = new ArrayList<>();
                fila.add(nombres.get(id));
                fila.addAll(filaAgregada(acumulado));
                filas.add(fila);
            });
            secciones.add(new SeccionReporte("Por institución", new TablaReporte(columnasAgregadas(true), filas)));
        }
        secciones.add(new SeccionReporte("Por club", new TablaReporte(List.of(
                ColumnaReporte.texto("Institución", 2.6f),
                ColumnaReporte.texto("Club", 2.2f),
                ColumnaReporte.texto("Docente", 2f),
                ColumnaReporte.numerica("Sesiones ejecutadas", 1.1f),
                ColumnaReporte.numerica("Registros esperados", 1.1f),
                ColumnaReporte.numerica("Registros tomados", 1.1f),
                ColumnaReporte.numerica("% completitud", 1.2f),
                ColumnaReporte.numerica("Presentes", 1f),
                ColumnaReporte.numerica("Atrasados", 1f),
                ColumnaReporte.numerica("Ausentes", 1f),
                ColumnaReporte.numerica("Justificados", 1.1f),
                ColumnaReporte.numerica("% asistencia", 1.1f)), filasClubes)));
        return new DocumentoReporte(TITULO_RESUMEN, encabezado, secciones, ahora);
    }

    DocumentoReporte documentoClub(ResumenAsistenciaResponse a, DatosClub datos, UsuarioPrincipal usuario,
                                   LocalDateTime ahora) {
        List<String> encabezado = List.of(
                "Club: " + a.clubNombre(),
                "Institución: " + texto(datos.institucion()),
                "Docente: " + texto(datos.docente()),
                "Período: " + texto(datos.periodo()),
                "Curso: " + (a.cursoId() == null ? TODOS_LOS_CURSOS : texto(a.cursoNombre())),
                rango(a.desde(), a.hasta()),
                generado(usuario, ahora),
                NOTA_CALCULO);

        ConteoAsistencia conteo = a.conteo();
        List<List<Object>> resumen = List.of(
                fila("Sesiones ejecutadas", a.sesionesEjecutadas()),
                fila("Registros esperados", a.registrosEsperados()),
                fila("Registros tomados", a.registrosTomados()),
                fila("Registros pendientes", a.registrosPendientes()),
                fila("% completitud", Porcentaje.de(a.porcentajeCompletitud())),
                fila("Presentes", conteo.presentes()),
                fila("Atrasados", conteo.atrasados()),
                fila("Ausentes", conteo.ausentes()),
                fila("Justificados", conteo.justificados()),
                fila("% asistencia", Porcentaje.de(a.porcentajeAsistencia())));

        return new DocumentoReporte(TITULO_CLUB, encabezado, List.of(
                new SeccionReporte("Resumen del club", new TablaReporte(List.of(
                        ColumnaReporte.texto("Indicador", 3f),
                        ColumnaReporte.numerica("Valor", 1.5f)), resumen)),
                new SeccionReporte("Asistencia por estudiante", tablaEstudiantes(a.estudiantes()))), ahora);
    }

    private TablaReporte tablaEstudiantes(List<EstudianteAsistenciaVista> estudiantes) {
        boolean conNombres = !estudiantes.isEmpty()
                && estudiantes.stream().allMatch(e -> e instanceof EstudianteAsistenciaResponse);
        List<ColumnaReporte> columnas = new ArrayList<>();
        columnas.add(ColumnaReporte.centrada("Código", 1.3f));
        if (conNombres) {
            columnas.add(ColumnaReporte.texto("Apellidos", 2.4f));
            columnas.add(ColumnaReporte.texto("Nombres", 2.4f));
        }
        columnas.add(ColumnaReporte.numerica("Sesiones esperadas", 1.1f));
        columnas.add(ColumnaReporte.numerica("Registradas", 1.1f));
        columnas.add(ColumnaReporte.numerica("Sin registro", 1f));
        columnas.add(ColumnaReporte.numerica("Presentes", 1f));
        columnas.add(ColumnaReporte.numerica("Atrasados", 1f));
        columnas.add(ColumnaReporte.numerica("Ausentes", 1f));
        columnas.add(ColumnaReporte.numerica("Justificados", 1.1f));
        columnas.add(ColumnaReporte.numerica("% asistencia", 1.1f));

        List<List<Object>> filas = new ArrayList<>();
        for (EstudianteAsistenciaVista vista : estudiantes) {
            List<Object> fila = new ArrayList<>();
            if (vista instanceof EstudianteAsistenciaResponse e) {
                fila.add(e.estudianteCodigo());
                if (conNombres) {
                    fila.add(e.estudianteApellidos());
                    fila.add(e.estudianteNombres());
                }
                metricas(fila, e.sesionesEsperadas(), e.registradas(), e.sinRegistro(), e.conteo(),
                        e.porcentajeAsistencia());
            } else if (vista instanceof EstudianteAsistenciaMinimaResponse m) {
                fila.add(m.estudianteCodigo());
                metricas(fila, m.sesionesEsperadas(), m.registradas(), m.sinRegistro(), m.conteo(),
                        m.porcentajeAsistencia());
            }
            filas.add(fila);
        }
        return new TablaReporte(columnas, filas);
    }

    private void metricas(List<Object> fila, long esperadas, long registradas, long sinRegistro,
                          ConteoAsistencia conteo, Double porcentaje) {
        fila.add(esperadas);
        fila.add(registradas);
        fila.add(sinRegistro);
        fila.add(conteo.presentes());
        fila.add(conteo.atrasados());
        fila.add(conteo.ausentes());
        fila.add(conteo.justificados());
        fila.add(Porcentaje.de(porcentaje));
    }

    private List<ColumnaReporte> columnasAgregadas(boolean conInstitucion) {
        List<ColumnaReporte> columnas = new ArrayList<>();
        if (conInstitucion) {
            columnas.add(ColumnaReporte.texto("Institución", 3.2f));
        }
        columnas.add(ColumnaReporte.numerica("Clubes", 0.9f));
        columnas.add(ColumnaReporte.numerica("Sesiones ejecutadas", 1.1f));
        columnas.add(ColumnaReporte.numerica("Registros esperados", 1.1f));
        columnas.add(ColumnaReporte.numerica("Registros tomados", 1.1f));
        columnas.add(ColumnaReporte.numerica("Registros pendientes", 1.1f));
        columnas.add(ColumnaReporte.numerica("% completitud", 1.2f));
        columnas.add(ColumnaReporte.numerica("Presentes", 1f));
        columnas.add(ColumnaReporte.numerica("Atrasados", 1f));
        columnas.add(ColumnaReporte.numerica("Ausentes", 1f));
        columnas.add(ColumnaReporte.numerica("Justificados", 1.1f));
        columnas.add(ColumnaReporte.numerica("% asistencia", 1.1f));
        return columnas;
    }

    private static List<Object> filaAgregada(Acumulado a) {
        return fila(a.clubes(), a.sesiones(), a.esperados(), a.tomados(), a.pendientes(), a.completitud(),
                a.presentes(), a.atrasados(), a.ausentes(), a.justificados(), a.asistencia());
    }

    private static String rango(LocalDate desde, LocalDate hasta) {
        return "Rango: " + FormatoValores.fecha(desde) + " – " + FormatoValores.fecha(hasta);
    }

    record DatosClub(String institucion, String docente, String periodo) {
    }
}
