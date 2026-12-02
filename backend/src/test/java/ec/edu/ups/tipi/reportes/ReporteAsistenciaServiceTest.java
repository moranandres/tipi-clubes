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
import ec.edu.ups.tipi.clubes.EstadoClub;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.docentes.Docente;
import ec.edu.ups.tipi.docentes.DocenteRepository;
import ec.edu.ups.tipi.estudiantes.Estudiante;
import ec.edu.ups.tipi.instituciones.Institucion;
import ec.edu.ups.tipi.instituciones.InstitucionRepository;
import ec.edu.ups.tipi.periodos.PeriodoAcademico;
import ec.edu.ups.tipi.periodos.PeriodoRepository;
import ec.edu.ups.tipi.security.AlcanceInstitucional;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.seguimiento.SeguimientoService;
import ec.edu.ups.tipi.seguimiento.dto.ClubSeguimientoResponse;
import ec.edu.ups.tipi.seguimiento.dto.InstitucionSeguimientoResponse;
import ec.edu.ups.tipi.seguimiento.dto.ResumenSeguimientoResponse;
import ec.edu.ups.tipi.usuarios.Rol;
import ec.edu.ups.tipi.usuarios.Usuario;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReporteAsistenciaServiceTest {

    private static final String ELOY = "Unidad Educativa Fiscal \"Eloy Alfaro\"";
    private static final String ROLDOS = "Unidad Educativa \"Jaime Roldós\"";
    private static final LocalDate DESDE = LocalDate.of(2026, 9, 1);
    private static final LocalDate HASTA = LocalDate.of(2026, 10, 31);
    private static final List<String> NOMBRES = List.of("Ana Lucía", "Mora Vera", "Luis", "Zambrano");

    private SeguimientoService seguimiento;
    private AsistenciaService asistencia;
    private ClubRepository clubRepository;
    private InstitucionRepository institucionRepository;
    private DocenteRepository docenteRepository;
    private PeriodoRepository periodoRepository;
    private GeneradorPdfReporte generadorPdf;
    private GeneradorXlsxReporte generadorXlsx;
    private AuditoriaService auditoria;
    private ReporteAsistenciaService service;

    @BeforeEach
    void preparar() {
        seguimiento = mock(SeguimientoService.class);
        asistencia = mock(AsistenciaService.class);
        clubRepository = mock(ClubRepository.class);
        institucionRepository = mock(InstitucionRepository.class);
        docenteRepository = mock(DocenteRepository.class);
        periodoRepository = mock(PeriodoRepository.class);
        generadorPdf = mock(GeneradorPdfReporte.class);
        generadorXlsx = mock(GeneradorXlsxReporte.class);
        auditoria = mock(AuditoriaService.class);
        service = servicio(generadorPdf, generadorXlsx);
        when(generadorPdf.generar(any())).thenReturn(new byte[]{1});
        when(generadorXlsx.generar(any())).thenReturn(new byte[]{2});
        prepararClub();
    }

    @Test
    void consolidadoGlobalSumaAntesDeCalcularLosPorcentajes() {
        UsuarioPrincipal admin = usuario("ADMIN", null);
        when(seguimiento.resumen(null, null, null, null, admin)).thenReturn(resumenSeguimiento(null, List.of(
                clubSeguimiento(7L, "Robótica básica", 8L, ELOY),
                clubSeguimiento(9L, "Programación creativa", 9L, ROLDOS))));
        when(asistencia.resumen(7L, null, DESDE, HASTA, admin)).thenReturn(resumenClub(7L, 2, 10, 10,
                new ConteoAsistencia(9, 0, 1, 0), 100.0, 90.0, List.of()));
        when(asistencia.resumen(9L, null, DESDE, HASTA, admin)).thenReturn(resumenClub(9L, 3, 90, 45,
                new ConteoAsistencia(10, 5, 25, 5), 50.0, 37.5, List.of()));

        ArchivoReporte archivo = service.resumen(FormatoReporte.PDF, null, null, null, null, admin);

        DocumentoReporte documento = documento(generadorPdf);
        assertThat(documento.titulo()).isEqualTo("TIPI 3.0 · Reporte de asistencia");
        assertThat(documento.secciones()).extracting(SeccionReporte::titulo)
                .containsExactly("Totales", "Por institución", "Por club");
        assertThat(documento.encabezado()).contains(
                "Período: 2026-2027 Sierra",
                "Institución: Todas las instituciones",
                "Rango: 01/09/2026 – 31/10/2026",
                "Asistencia = (presentes + atrasados) / (registros − justificados)");
        assertThat(documento.encabezado()).anyMatch(l -> l.matches(
                "Generado el \\d{2}/\\d{2}/\\d{4} \\d{2}:\\d{2} \\(America/Guayaquil\\) por admin"));

        assertThat(documento.secciones().get(0).tabla().filas()).containsExactly(List.of(2L, 5L, 100L, 55L, 45L,
                new Porcentaje(55.0), 19L, 5L, 26L, 5L, new Porcentaje(48.0)));
        assertThat(documento.secciones().get(1).tabla().filas()).containsExactly(
                List.of(ELOY, 1L, 2L, 10L, 10L, 0L, new Porcentaje(100.0), 9L, 0L, 1L, 0L, new Porcentaje(90.0)),
                List.of(ROLDOS, 1L, 3L, 90L, 45L, 45L, new Porcentaje(50.0), 10L, 5L, 25L, 5L,
                        new Porcentaje(37.5)));
        assertThat(documento.secciones().get(2).tabla().columnas()).extracting(ColumnaReporte::titulo)
                .containsExactly("Institución", "Club", "Docente", "Sesiones ejecutadas", "Registros esperados",
                        "Registros tomados", "% completitud", "Presentes", "Atrasados", "Ausentes", "Justificados",
                        "% asistencia");
        assertThat(documento.secciones().get(2).tabla().filas().get(1)).containsExactly(ROLDOS,
                "Programación creativa", "Pérez Ana", 3L, 90L, 45L, new Porcentaje(50.0), 10L, 5L, 25L, 5L,
                new Porcentaje(37.5));

        assertThat(archivo.nombre()).matches("asistencia_2026-2027-sierra_todas_\\d{8}-\\d{4}\\.pdf");
        ArgumentCaptor<String> detalle = ArgumentCaptor.forClass(String.class);
        verify(auditoria).registrar(eq("REPORTE_EXPORTADO"), eq("REPORTE"), isNull(), detalle.capture());
        assertThat(detalle.getValue()).startsWith("reporte=ASISTENCIA_RESUMEN, formato=PDF, periodoId=2, "
                + "institucionId=todas, desde=2026-09-01, hasta=2026-10-31, archivo=asistencia_");
        verifyNoInteractions(generadorXlsx);
    }

    @Test
    void consolidadoDelResponsableNoRepiteLaSeccionPorInstitucion() {
        UsuarioPrincipal responsable = usuario("RESP_INSTITUCIONAL", 8L);
        when(seguimiento.resumen(null, null, null, null, responsable)).thenReturn(resumenSeguimiento(8L, List.of(
                clubSeguimiento(7L, "Robótica básica", 8L, ELOY),
                clubSeguimiento(11L, "Robótica avanzada", 8L, ELOY))));
        when(asistencia.resumen(any(), isNull(), eq(DESDE), eq(HASTA), eq(responsable))).thenReturn(
                resumenClub(7L, 1, 4, 4, new ConteoAsistencia(4, 0, 0, 0), 100.0, 100.0, List.of()));

        ArchivoReporte archivo = service.resumen(FormatoReporte.XLSX, null, null, null, null, responsable);

        DocumentoReporte documento = documento(generadorXlsx);
        assertThat(documento.encabezado()).contains("Institución: " + ELOY);
        assertThat(documento.secciones()).extracting(SeccionReporte::titulo).containsExactly("Totales", "Por club");
        assertThat(archivo.nombre())
                .matches("asistencia_2026-2027-sierra_unidad-educativa-fiscal-eloy-alfaro_\\d{8}-\\d{4}\\.xlsx");
        verify(auditoria).registrar(eq("REPORTE_EXPORTADO"), eq("REPORTE"), isNull(),
                contains("institucionId=8"));
    }

    @Test
    void consolidadoDelDocenteMuestraSusClubesSinSeccionPorInstitucion() {
        UsuarioPrincipal docente = usuario("DOCENTE", 8L);
        when(seguimiento.resumen(null, null, null, null, docente)).thenReturn(resumenSeguimiento(null, List.of(
                clubSeguimiento(7L, "Robótica básica", 8L, ELOY),
                clubSeguimiento(9L, "Programación creativa", 9L, ROLDOS))));
        when(asistencia.resumen(any(), isNull(), eq(DESDE), eq(HASTA), eq(docente))).thenReturn(
                resumenClub(7L, 1, 4, 2, new ConteoAsistencia(1, 1, 0, 0), 50.0, 100.0, List.of()));

        ArchivoReporte archivo = service.resumen(FormatoReporte.PDF, null, null, null, null, docente);

        DocumentoReporte documento = documento(generadorPdf);
        assertThat(documento.encabezado()).contains("Institución: Clubes que coordina el docente");
        assertThat(documento.secciones()).extracting(SeccionReporte::titulo).containsExactly("Totales", "Por club");
        assertThat(archivo.nombre()).matches("asistencia_2026-2027-sierra_mis-clubes_\\d{8}-\\d{4}\\.pdf");
        verify(auditoria).registrar(eq("REPORTE_EXPORTADO"), eq("REPORTE"), isNull(),
                contains("institucionId=clubes del docente"));
    }

    @Test
    void detalleConDatosCompletosTieneApellidosYNombres() {
        UsuarioPrincipal admin = usuario("ADMIN", null);
        when(asistencia.resumen(7L, 4L, null, null, admin)).thenReturn(resumenCurso(completos()));

        ArchivoReporte archivo = service.club(FormatoReporte.XLSX, 7L, 4L, null, null, admin);

        DocumentoReporte documento = documento(generadorXlsx);
        assertThat(documento.titulo()).isEqualTo("TIPI 3.0 · Reporte de asistencia del club");
        assertThat(documento.encabezado()).containsSubsequence("Club: Robótica básica", "Institución: " + ELOY,
                "Docente: Pérez Ana", "Período: 2026-2027 Sierra", "Curso: Programación I",
                "Rango: 01/09/2026 – 31/10/2026");
        assertThat(documento.encabezado()).contains(
                "Asistencia = (presentes + atrasados) / (registros − justificados)");
        assertThat(documento.secciones()).extracting(SeccionReporte::titulo)
                .containsExactly("Resumen del club", "Asistencia por estudiante");
        assertThat(documento.secciones().get(0).tabla().filas()).contains(
                List.of("Registros pendientes", 2L), List.of("% asistencia", new Porcentaje(87.5)));

        TablaReporte tabla = documento.secciones().get(1).tabla();
        assertThat(tabla.columnas()).extracting(ColumnaReporte::titulo).containsExactly("Código", "Apellidos",
                "Nombres", "Sesiones esperadas", "Registradas", "Sin registro", "Presentes", "Atrasados", "Ausentes",
                "Justificados", "% asistencia");
        assertThat(tabla.filas().get(0)).containsExactly("EST-0001", "Mora Vera", "Ana Lucía", 5L, 5L, 0L, 4L, 0L, 1L,
                0L, new Porcentaje(80.0));
        assertThat(archivo.nombre()).matches("asistencia-club_7_curso-4_\\d{8}-\\d{4}\\.xlsx");
        verify(auditoria).registrar(eq("REPORTE_EXPORTADO"), eq("REPORTE"), eq(7L),
                startsWith("reporte=ASISTENCIA_CLUB, formato=XLSX, clubId=7, cursoId=4, "
                        + "desde=2026-09-01, hasta=2026-10-31, archivo=asistencia-club_7_curso-4_"));
    }

    @Test
    void detalleConDatosMinimosNoTieneColumnasNiCeldasConNombres() {
        UsuarioPrincipal coordinador = usuario("COORDINADOR", null);
        when(asistencia.resumen(7L, null, null, null, coordinador)).thenReturn(resumenTodos(minimos()));

        ArchivoReporte archivo = service.club(FormatoReporte.PDF, 7L, null, null, null, coordinador);

        DocumentoReporte documento = documento(generadorPdf);
        assertThat(documento.encabezado()).contains("Curso: Todos los cursos");
        TablaReporte tabla = documento.secciones().get(1).tabla();
        assertThat(tabla.columnas()).extracting(ColumnaReporte::titulo)
                .noneMatch(t -> t.contains("Nombres") || t.contains("Apellidos"))
                .startsWith("Código", "Sesiones esperadas");
        assertThat(tabla.filas()).extracting(f -> f.get(0)).containsExactly("EST-0001", "EST-0002");
        assertThat(celdas(documento)).noneMatch(c -> NOMBRES.stream().anyMatch(c::contains));
        assertThat(archivo.nombre()).matches("asistencia-club_7_\\d{8}-\\d{4}\\.pdf");
        verify(auditoria).registrar(eq("REPORTE_EXPORTADO"), eq("REPORTE"), eq(7L),
                contains("cursoId=todos"));
    }

    @Test
    void estudianteAnonimizadoApareceComoTal() {
        UsuarioPrincipal admin = usuario("ADMIN", null);
        when(asistencia.resumen(7L, null, null, null, admin)).thenReturn(resumenTodos(List.of(
                new EstudianteAsistenciaResponse(3L, "EST-0003", Estudiante.NOMBRE_ANONIMIZADO, "", 4, 4, 0,
                        new ConteoAsistencia(4, 0, 0, 0), 100.0))));

        service.club(FormatoReporte.PDF, 7L, null, null, null, admin);

        List<Object> fila = documento(generadorPdf).secciones().get(1).tabla().filas().get(0);
        assertThat(fila.subList(0, 3)).containsExactly("EST-0003", "", "Estudiante anonimizado");
        assertThat(FormatoValores.texto(fila.get(1))).isEqualTo("—");
    }

    @Test
    void sinPermisoNoSeGeneraNiSeAudita() {
        UsuarioPrincipal docente = usuario("DOCENTE", 8L);
        UsuarioPrincipal responsable = usuario("RESP_INSTITUCIONAL", 8L);
        when(asistencia.resumen(63L, null, null, null, docente)).thenThrow(new ApiException(HttpStatus.FORBIDDEN,
                "Solo puede consultar el resumen de asistencia de los clubes que coordina."));
        when(seguimiento.resumen(null, 2L, null, null, responsable))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "No tiene permisos sobre esta institución."));
        when(seguimiento.resumen(null, null, null, null, docente)).thenReturn(resumenSeguimiento(null,
                List.of(clubSeguimiento(63L, "Ajeno", 8L, ELOY))));
        when(asistencia.resumen(63L, null, DESDE, HASTA, docente)).thenThrow(new ApiException(HttpStatus.FORBIDDEN,
                "Solo puede consultar el resumen de asistencia de los clubes que coordina."));

        assertThatThrownBy(() -> service.club(FormatoReporte.PDF, 63L, null, null, null, docente))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThatThrownBy(() -> service.resumen(FormatoReporte.XLSX, null, 2L, null, null, responsable))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThatThrownBy(() -> service.resumen(FormatoReporte.PDF, null, null, null, null, docente))
                .isInstanceOf(ApiException.class);
        verifyNoInteractions(auditoria, generadorPdf, generadorXlsx);
    }

    @Test
    void laAuditoriaNoLlevaNombresNiCodigosDeEstudiantes() {
        UsuarioPrincipal admin = usuario("ADMIN", null);
        when(asistencia.resumen(7L, 4L, null, null, admin)).thenReturn(resumenCurso(completos()));
        when(seguimiento.resumen(null, null, null, null, admin)).thenReturn(resumenSeguimiento(null,
                List.of(clubSeguimiento(7L, "Robótica básica", 8L, ELOY))));
        when(asistencia.resumen(7L, null, DESDE, HASTA, admin)).thenReturn(resumenTodos(completos()));

        service.club(FormatoReporte.PDF, 7L, 4L, null, null, admin);
        service.resumen(FormatoReporte.XLSX, null, null, null, null, admin);

        ArgumentCaptor<String> detalle = ArgumentCaptor.forClass(String.class);
        verify(auditoria, times(2)).registrar(eq("REPORTE_EXPORTADO"), eq("REPORTE"), any(),
                detalle.capture());
        assertThat(detalle.getAllValues()).hasSize(2).allSatisfy(d -> {
            assertThat(d).doesNotContain("EST-");
            NOMBRES.forEach(n -> assertThat(d).doesNotContain(n));
        });
    }

    @Test
    void elArchivoMinimoNoTieneColumnasDeNombresEnPdfNiEnXlsx() throws Exception {
        ReporteAsistenciaService real = servicio(new GeneradorPdfReporte(), new GeneradorXlsxReporte());
        UsuarioPrincipal consulta = usuario("CONSULTA", null);
        when(asistencia.resumen(7L, null, null, null, consulta)).thenReturn(resumenTodos(minimos()));

        ArchivoReporte xlsx = real.club(FormatoReporte.XLSX, 7L, null, null, null, consulta);
        ArchivoReporte pdf = real.club(FormatoReporte.PDF, 7L, null, null, null, consulta);

        try (XSSFWorkbook libro = new XSSFWorkbook(new ByteArrayInputStream(xlsx.contenido()))) {
            Sheet hoja = libro.getSheet("Asistencia por estudiante");
            Row titulos = null;
            for (Row fila : hoja) {
                Cell primera = fila.getCell(0);
                if (primera != null && "Código".equals(primera.getStringCellValue())) {
                    titulos = fila;
                }
            }
            assertThat(titulos).isNotNull();
            List<String> textos = new ArrayList<>();
            titulos.forEach(c -> textos.add(c.getStringCellValue()));
            assertThat(textos).doesNotContain("Nombres", "Apellidos").contains("Código", "% asistencia");
            assertThat(hoja.getRow(titulos.getRowNum() + 1).getCell(0).getStringCellValue()).isEqualTo("EST-0001");
        }
        try (PDDocument documento = Loader.loadPDF(pdf.contenido())) {
            String texto = new PDFTextStripper().getText(documento);
            assertThat(texto).contains("EST-0001", "Asistencia por estudiante",
                    "Asistencia = (presentes + atrasados) / (registros - justificados)")
                    .doesNotContain("Nombres", "Apellidos");
            NOMBRES.forEach(n -> assertThat(texto).doesNotContain(n));
        }
    }

    private ReporteAsistenciaService servicio(GeneradorPdfReporte pdf, GeneradorXlsxReporte xlsx) {
        return new ReporteAsistenciaService(seguimiento, asistencia, clubRepository, institucionRepository,
                docenteRepository, periodoRepository,
                new ApoyoReportes(institucionRepository, new AlcanceInstitucional(), pdf, xlsx), auditoria);
    }

    private void prepararClub() {
        Club club = new Club();
        club.setId(7L);
        club.setNombre("Robótica básica");
        club.setInstitucionId(8L);
        club.setDocenteId(5L);
        club.setPeriodoId(2);
        club.setEstado(EstadoClub.ACTIVO);
        Institucion institucion = new Institucion();
        institucion.setNombre(ELOY);
        Docente docente = new Docente();
        docente.setNombres("Ana");
        docente.setApellidos("Pérez");
        PeriodoAcademico periodo = new PeriodoAcademico();
        periodo.setNombre("2026-2027 Sierra");
        when(clubRepository.findById(7L)).thenReturn(Optional.of(club));
        when(institucionRepository.findById(8L)).thenReturn(Optional.of(institucion));
        when(docenteRepository.findById(5L)).thenReturn(Optional.of(docente));
        when(periodoRepository.findById(2)).thenReturn(Optional.of(periodo));
    }

    private DocumentoReporte documento(GeneradorPdfReporte generador) {
        ArgumentCaptor<DocumentoReporte> captor = ArgumentCaptor.forClass(DocumentoReporte.class);
        verify(generador).generar(captor.capture());
        return captor.getValue();
    }

    private DocumentoReporte documento(GeneradorXlsxReporte generador) {
        ArgumentCaptor<DocumentoReporte> captor = ArgumentCaptor.forClass(DocumentoReporte.class);
        verify(generador).generar(captor.capture());
        return captor.getValue();
    }

    private List<String> celdas(DocumentoReporte documento) {
        List<String> textos = new ArrayList<>(documento.encabezado());
        for (SeccionReporte seccion : documento.secciones()) {
            seccion.tabla().columnas().forEach(c -> textos.add(c.titulo()));
            seccion.tabla().filas().forEach(f -> f.stream().filter(Objects::nonNull)
                    .forEach(v -> textos.add(String.valueOf(v))));
        }
        return textos;
    }

    private List<EstudianteAsistenciaVista> completos() {
        return List.of(
                new EstudianteAsistenciaResponse(1L, "EST-0001", "Ana Lucía", "Mora Vera", 5, 5, 0,
                        new ConteoAsistencia(4, 0, 1, 0), 80.0),
                new EstudianteAsistenciaResponse(2L, "EST-0002", "Luis", "Zambrano", 5, 3, 2,
                        new ConteoAsistencia(2, 1, 0, 0), 100.0));
    }

    private List<EstudianteAsistenciaVista> minimos() {
        return List.of(
                new EstudianteAsistenciaMinimaResponse(1L, "EST-0001", 5, 5, 0, new ConteoAsistencia(4, 0, 1, 0), 80.0),
                new EstudianteAsistenciaMinimaResponse(2L, "EST-0002", 5, 3, 2, new ConteoAsistencia(2, 1, 0, 0),
                        100.0));
    }

    private ResumenAsistenciaResponse resumenCurso(List<EstudianteAsistenciaVista> estudiantes) {
        return new ResumenAsistenciaResponse(7L, "Robótica básica", 4L, "Programación I", DESDE, HASTA, 5, 10, 8, 2,
                80.0, new ConteoAsistencia(6, 1, 1, 0), 87.5, estudiantes);
    }

    private ResumenAsistenciaResponse resumenTodos(List<EstudianteAsistenciaVista> estudiantes) {
        return new ResumenAsistenciaResponse(7L, "Robótica básica", null, null, DESDE, HASTA, 5, 10, 8, 2, 80.0,
                new ConteoAsistencia(6, 1, 1, 0), 87.5, estudiantes);
    }

    private ResumenAsistenciaResponse resumenClub(Long clubId, long sesiones, long esperados, long tomados,
                                                  ConteoAsistencia conteo, Double completitud, Double asistencia,
                                                  List<EstudianteAsistenciaVista> estudiantes) {
        return new ResumenAsistenciaResponse(clubId, "Club " + clubId, null, null, DESDE, HASTA, sesiones, esperados,
                tomados, esperados - tomados, completitud, conteo, asistencia, estudiantes);
    }

    private ResumenSeguimientoResponse resumenSeguimiento(Long institucionId, List<ClubSeguimientoResponse> clubes) {
        List<InstitucionSeguimientoResponse> instituciones = clubes.stream()
                .map(c -> new InstitucionSeguimientoResponse(c.institucionId(), c.institucionNombre(), 1, null))
                .distinct()
                .toList();
        return new ResumenSeguimientoResponse(2, "2026-2027 Sierra", institucionId, DESDE, HASTA,
                LocalDate.of(2026, 10, 15), LocalDate.of(2026, 10, 11), null, clubes.size(), 0, 0, 0, 0, null,
                instituciones, clubes, List.of());
    }

    private ClubSeguimientoResponse clubSeguimiento(Long clubId, String nombre, Long institucionId,
                                                    String institucion) {
        return new ClubSeguimientoResponse(clubId, nombre, EstadoClub.ACTIVO, institucionId, institucion, "Pérez Ana",
                null, null, null);
    }

    private UsuarioPrincipal usuario(String rolCodigo, Long institucionId) {
        Rol rol = new Rol();
        rol.setCodigo(rolCodigo);
        Usuario usuario = new Usuario();
        usuario.setId(10L);
        usuario.setUsername(rolCodigo.equals("ADMIN") ? "admin" : "prueba");
        usuario.setRol(rol);
        usuario.setInstitucionId(institucionId);
        return new UsuarioPrincipal(usuario);
    }
}
