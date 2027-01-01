package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.clubes.ClubService;
import ec.edu.ups.tipi.clubes.EstadoClub;
import ec.edu.ups.tipi.clubes.dto.ClubResponse;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.common.PaginaResponse;
import ec.edu.ups.tipi.cursos.CursoService;
import ec.edu.ups.tipi.cursos.EstadoCurso;
import ec.edu.ups.tipi.cursos.ModalidadCurso;
import ec.edu.ups.tipi.cursos.NivelCurso;
import ec.edu.ups.tipi.cursos.dto.CursoResponse;
import ec.edu.ups.tipi.estudiantes.CursoEducativo;
import ec.edu.ups.tipi.inscripciones.EstadoInscripcion;
import ec.edu.ups.tipi.inscripciones.EstadoInscripcionCurso;
import ec.edu.ups.tipi.inscripciones.InscripcionService;
import ec.edu.ups.tipi.inscripciones.dto.InscripcionCursoResponse;
import ec.edu.ups.tipi.inscripciones.dto.InscripcionResponse;
import ec.edu.ups.tipi.inscripciones.dto.InscripcionResumenResponse;
import ec.edu.ups.tipi.inscripciones.dto.InscripcionVista;
import ec.edu.ups.tipi.instituciones.Institucion;
import ec.edu.ups.tipi.instituciones.InstitucionRepository;
import ec.edu.ups.tipi.periodos.PeriodoAcademico;
import ec.edu.ups.tipi.periodos.PeriodoRepository;
import ec.edu.ups.tipi.security.AlcanceInstitucional;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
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
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReporteMatriculaServiceTest {

    private static final String ELOY = "Unidad Educativa Fiscal \"Eloy Alfaro\"";
    private static final String ROLDOS = "Unidad Educativa \"Jaime Roldós\"";
    private static final String PERIODO = "2026-2027 Sierra";
    private static final List<String> NOMBRES = List.of("Ana Lucía", "Mora Vera", "Luis", "Zambrano", "Bruno",
            "Álvarez");

    private ClubService clubService;
    private CursoService cursoService;
    private InscripcionService inscripcionService;
    private PeriodoRepository periodoRepository;
    private InstitucionRepository institucionRepository;
    private GeneradorPdfReporte generadorPdf;
    private GeneradorXlsxReporte generadorXlsx;
    private AuditoriaService auditoria;
    private ReporteMatriculaService service;
    private Map<UsuarioPrincipal, Map<Long, Map<EstadoInscripcion, Long>>> conteosSimulados;
    private Map<UsuarioPrincipal, List<CursoResponse>> cursosSimulados;

    @BeforeEach
    void preparar() {
        clubService = mock(ClubService.class);
        cursoService = mock(CursoService.class);
        inscripcionService = mock(InscripcionService.class);
        periodoRepository = mock(PeriodoRepository.class);
        institucionRepository = mock(InstitucionRepository.class);
        generadorPdf = mock(GeneradorPdfReporte.class);
        generadorXlsx = mock(GeneradorXlsxReporte.class);
        auditoria = mock(AuditoriaService.class);
        service = servicio(generadorPdf, generadorXlsx);
        when(generadorPdf.generar(any())).thenReturn(new byte[]{1});
        when(generadorXlsx.generar(any())).thenReturn(new byte[]{2});
        PeriodoAcademico periodo = new PeriodoAcademico();
        periodo.setId(2);
        periodo.setNombre(PERIODO);
        when(periodoRepository.findByActivoTrue()).thenReturn(Optional.of(periodo));
        when(periodoRepository.findById(2)).thenReturn(Optional.of(periodo));
        Institucion eloy = new Institucion();
        eloy.setNombre(ELOY);
        when(institucionRepository.findById(8L)).thenReturn(Optional.of(eloy));
        when(cursoService.listar(isNull(), isNull(), anyLong(), isNull(), isNull(), isNull(), anyInt(), anyInt(),
                any())).thenReturn(pagina(List.of(), 0, 0));
        conteosSimulados = new IdentityHashMap<>();
        cursosSimulados = new IdentityHashMap<>();
        when(inscripcionService.contarPorClubYEstado(anyCollection(), any())).thenAnswer(invocacion -> {
            Collection<Long> ids = invocacion.getArgument(0);
            Map<Long, Map<EstadoInscripcion, Long>> delUsuario =
                    conteosSimulados.getOrDefault(invocacion.getArgument(1), Map.of());
            Map<Long, Map<EstadoInscripcion, Long>> respuesta = new HashMap<>();
            ids.stream().filter(delUsuario::containsKey).forEach(id -> respuesta.put(id, delUsuario.get(id)));
            return respuesta;
        });
        when(cursoService.listarDeClubes(anyCollection(), any())).thenAnswer(invocacion -> {
            Collection<Long> ids = invocacion.getArgument(0);
            return cursosSimulados.getOrDefault(invocacion.getArgument(1), List.of()).stream()
                    .filter(c -> ids.contains(c.clubId()))
                    .toList();
        });
    }

    @Test
    void consolidadoGlobalTieneTodasLasSeccionesYOcupacionDeLasSumas() {
        UsuarioPrincipal admin = usuario("ADMIN", null);
        when(clubService.listar(null, null, 2, null, 0, 100, admin)).thenReturn(pagina(List.of(
                club(7L, "Robótica básica", 8L, ELOY, 10, 9, 1, EstadoClub.ACTIVO),
                club(9L, "Programación creativa", 9L, ROLDOS, 20, 6, 0, EstadoClub.SUSPENDIDO)), 0, 1));
        cursos(admin,
                curso(40L, 7L, "Arduino I", 10, 9, EstadoCurso.EN_CURSO, LocalDate.of(2026, 9, 1)),
                curso(41L, 7L, "Arduino II", 5, 0, EstadoCurso.PLANIFICADO, LocalDate.of(2027, 1, 10)));
        conteos(7L, admin, 9, 2, 1, 0);
        conteos(9L, admin, 6, 1, 0, 3);

        ArchivoReporte archivo = service.resumen(FormatoReporte.PDF, null, null, null, admin);

        DocumentoReporte documento = documento(generadorPdf);
        assertThat(documento.titulo()).isEqualTo("TIPI 3.0 · Reporte de matrícula y cupos");
        assertThat(documento.secciones()).extracting(SeccionReporte::titulo)
                .containsExactly("Totales", "Por institución", "Clubes", "Cursos");
        assertThat(documento.encabezado()).contains("Período: " + PERIODO, "Institución: Todas las instituciones",
                "Ocupación = integrantes activos / cupo máximo. Un club suspendido o cerrado no ofrece cupos "
                        + "disponibles. Puede superar el 100 % si hubo sobrecupo autorizado.");
        assertThat(documento.encabezado()).anyMatch(l -> l.matches("Datos al \\d{2}/\\d{2}/\\d{4} \\d{2}:\\d{2}"));
        assertThat(documento.encabezado()).anyMatch(l -> l.matches(
                "Generado el \\d{2}/\\d{2}/\\d{4} \\d{2}:\\d{2} \\(America/Guayaquil\\) por admin"));

        assertThat(documento.secciones().get(0).tabla().columnas()).extracting(ColumnaReporte::titulo)
                .containsExactly("Clubes", "Cursos", "Cupo total de clubes", "Integrantes activos",
                        "Cupos disponibles", "% ocupación", "Inscripciones activas", "Retiradas", "Trasladadas",
                        "Finalizadas");
        assertThat(documento.secciones().get(0).tabla().filas()).containsExactly(List.of(2L, 2L, 30L, 15L, 1L,
                new Porcentaje(50.0), 15L, 3L, 1L, 3L));
        assertThat(documento.secciones().get(1).tabla().filas()).containsExactly(
                List.of(ROLDOS, 1L, 0L, 20L, 6L, 0L, new Porcentaje(30.0), 6L, 1L, 0L, 3L),
                List.of(ELOY, 1L, 2L, 10L, 9L, 1L, new Porcentaje(90.0), 9L, 2L, 1L, 0L));
        assertThat(documento.secciones().get(2).tabla().columnas()).extracting(ColumnaReporte::titulo)
                .containsExactly("Institución", "Club", "Docente", "Estado", "Cupo máximo", "Integrantes activos",
                        "Cupos disponibles", "% ocupación", "Retiradas", "Trasladadas", "Finalizadas");
        assertThat(documento.secciones().get(2).tabla().filas().get(0)).containsExactly(ROLDOS,
                "Programación creativa", "Pérez Ana", "Suspendido", 20L, 6L, 0L, new Porcentaje(30.0), 1L, 0L, 3L);
        assertThat(documento.secciones().get(3).tabla().columnas()).extracting(ColumnaReporte::titulo)
                .containsExactly("Institución", "Club", "Curso", "Nivel", "Modalidad", "Estado", "Fecha de inicio",
                        "Fecha de fin", "Cupo máximo", "Inscritos activos", "Cupos disponibles", "% ocupación");
        assertThat(documento.secciones().get(3).tabla().filas().get(0)).containsExactly(ELOY, "Robótica básica",
                "Arduino I", "Principiante", "Híbrido", "En curso", LocalDate.of(2026, 9, 1),
                LocalDate.of(2026, 12, 15), 10L, 9L, 1L, new Porcentaje(90.0));
        assertThat(celdas(documento)).noneMatch(c -> c.contains("EST-"));

        assertThat(archivo.nombre()).matches("matricula_2026-2027-sierra_todas_\\d{8}-\\d{4}\\.pdf");
        ArgumentCaptor<String> detalle = ArgumentCaptor.forClass(String.class);
        verify(auditoria).registrar(eq("REPORTE_EXPORTADO"), eq("REPORTE"), isNull(), detalle.capture());
        assertThat(detalle.getValue()).startsWith("reporte=MATRICULA_RESUMEN, formato=PDF, periodoId=2, "
                + "institucionId=todas, archivo=matricula_");
        verifyNoInteractions(generadorXlsx);
    }

    @Test
    void recorreTodasLasPaginasDeClubesEInscripciones() {
        UsuarioPrincipal admin = usuario("ADMIN", null);
        when(clubService.listar(null, 8L, 2, null, 0, 100, admin)).thenReturn(pagina(List.of(
                club(7L, "Robótica básica", 8L, ELOY, 10, 2, 8, EstadoClub.ACTIVO)), 0, 2));
        when(clubService.listar(null, 8L, 2, null, 1, 100, admin)).thenReturn(pagina(List.of(
                club(11L, "Robótica avanzada", 8L, ELOY, 10, 4, 6, EstadoClub.ACTIVO)), 1, 2));

        service.resumen(FormatoReporte.XLSX, 2, 8L, null, admin);

        DocumentoReporte documento = documento(generadorXlsx);
        assertThat(documento.encabezado()).contains("Institución: " + ELOY);
        assertThat(documento.secciones()).extracting(SeccionReporte::titulo)
                .containsExactly("Totales", "Clubes", "Cursos");
        assertThat(documento.secciones().get(1).tabla().filas()).extracting(f -> f.get(1))
                .containsExactly("Robótica avanzada", "Robótica básica");
        verify(clubService).listar(null, 8L, 2, null, 1, 100, admin);
        verify(clubService, never()).listar(null, 8L, 2, null, 2, 100, admin);

        when(clubService.obtener(7L, admin)).thenReturn(club(7L, "Robótica básica", 8L, ELOY, 10, 2, 8,
                EstadoClub.ACTIVO));
        when(inscripcionService.listar(null, 7L, null, null, null, 0, 100, admin)).thenReturn(pagina(List.of(
                completa(1L, "EST-0001", "Luis", "Zambrano", false)), 0, 2));
        when(inscripcionService.listar(null, 7L, null, null, null, 1, 100, admin)).thenReturn(pagina(List.of(
                completa(2L, "EST-0002", "Ana Lucía", "Mora Vera", true)), 1, 2));

        service.club(FormatoReporte.PDF, 7L, null, admin);

        TablaReporte inscritos = documento(generadorPdf).secciones().get(2).tabla();
        assertThat(inscritos.filas()).extracting(f -> f.get(0)).containsExactly("EST-0002", "EST-0001");
        verify(inscripcionService, never()).listar(null, 7L, null, null, null, 2, 100, admin);
    }

    @Test
    void elConsolidadoPideConteosYCursosUnaSolaVezParaTodosLosClubes() {
        UsuarioPrincipal admin = usuario("ADMIN", null);
        when(clubService.listar(null, null, 2, null, 0, 100, admin)).thenReturn(pagina(List.of(
                club(7L, "Robótica básica", 8L, ELOY, 10, 9, 1, EstadoClub.ACTIVO),
                club(9L, "Programación creativa", 9L, ROLDOS, 20, 6, 14, EstadoClub.ACTIVO)), 0, 2));
        when(clubService.listar(null, null, 2, null, 1, 100, admin)).thenReturn(pagina(List.of(
                club(11L, "Robótica avanzada", 8L, ELOY, 10, 4, 6, EstadoClub.ACTIVO)), 1, 2));

        service.resumen(FormatoReporte.PDF, null, null, null, admin);

        verify(inscripcionService, times(1)).contarPorClubYEstado(List.of(7L, 9L, 11L), admin);
        verify(cursoService, times(1)).listarDeClubes(List.of(7L, 9L, 11L), admin);
        verify(inscripcionService, never()).listar(any(), any(), any(), any(), any(), anyInt(), anyInt(), any());
        verify(cursoService, never()).listar(any(), any(), any(), any(), any(), any(), anyInt(), anyInt(), any());
    }

    @Test
    void unClubSinInscripcionesTieneLosCuatroEstadosEnCeroYUnoSinCursosNoTieneFilasDeCursos() {
        UsuarioPrincipal admin = usuario("ADMIN", null);
        when(clubService.listar(null, null, 2, null, 0, 100, admin)).thenReturn(pagina(List.of(
                club(7L, "Robótica básica", 8L, ELOY, 10, 9, 1, EstadoClub.ACTIVO),
                club(9L, "Programación creativa", 9L, ROLDOS, 20, 0, 20, EstadoClub.ACTIVO)), 0, 1));
        cursos(admin, curso(40L, 9L, "Scratch", 10, 0, EstadoCurso.PLANIFICADO, LocalDate.of(2026, 9, 1)));
        conteo(7L, admin, EstadoInscripcion.RETIRADA, 2);
        PeriodoAcademico periodo = periodoRepository.findById(2).orElseThrow();

        List<ReporteMatriculaService.ClubMatricula> matricula = service.matricula(periodo, null, null, admin);

        assertThat(matricula).extracting(m -> m.club().id()).containsExactly(7L, 9L);
        assertThat(matricula.get(0).conteos()).isEqualTo(Map.of(EstadoInscripcion.ACTIVA, 0L,
                EstadoInscripcion.RETIRADA, 2L, EstadoInscripcion.TRASLADADA, 0L, EstadoInscripcion.FINALIZADA, 0L));
        assertThat(matricula.get(0).cursos()).isEmpty();
        assertThat(matricula.get(1).conteos()).containsOnlyKeys(EstadoInscripcion.values())
                .allSatisfy((estado, total) -> assertThat(total).isZero());
        assertThat(matricula.get(1).cursos()).extracting(CursoResponse::id).containsExactly(40L);
    }

    @Test
    void responsableConInstitucionAjenaRecibeProhibidoSinConsultarNiAuditar() {
        UsuarioPrincipal responsable = usuario("RESP_INSTITUCIONAL", 8L);

        assertThatThrownBy(() -> service.resumen(FormatoReporte.PDF, null, 2L, null, responsable))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        verifyNoInteractions(clubService, cursoService, inscripcionService, auditoria, generadorPdf, generadorXlsx);
    }

    @Test
    void responsableSinFiltroVeSuInstitucion() {
        UsuarioPrincipal responsable = usuario("RESP_INSTITUCIONAL", 8L);
        when(clubService.listar(null, null, 2, null, 0, 100, responsable)).thenReturn(pagina(List.of(
                club(7L, "Robótica básica", 8L, ELOY, 10, 2, 8, EstadoClub.ACTIVO)), 0, 1));

        ArchivoReporte archivo = service.resumen(FormatoReporte.XLSX, null, null, null, responsable);

        DocumentoReporte documento = documento(generadorXlsx);
        assertThat(documento.encabezado()).contains("Institución: " + ELOY);
        assertThat(archivo.nombre())
                .matches("matricula_2026-2027-sierra_unidad-educativa-fiscal-eloy-alfaro_\\d{8}-\\d{4}\\.xlsx");
        verify(auditoria).registrar(eq("REPORTE_EXPORTADO"), eq("REPORTE"), isNull(), contains("institucionId=8"));
    }

    @Test
    void consolidadoDelDocenteMuestraSusClubesSinSeccionPorInstitucion() {
        UsuarioPrincipal docente = usuario("DOCENTE", 8L);
        when(clubService.listar(null, null, 2, null, 0, 100, docente)).thenReturn(pagina(List.of(
                club(7L, "Robótica básica", 8L, ELOY, 10, 2, 8, EstadoClub.ACTIVO),
                club(9L, "Programación creativa", 9L, ROLDOS, 20, 6, 14, EstadoClub.ACTIVO)), 0, 1));

        ArchivoReporte archivo = service.resumen(FormatoReporte.PDF, null, null, null, docente);

        DocumentoReporte documento = documento(generadorPdf);
        assertThat(documento.encabezado()).contains("Institución: Clubes que coordina el docente");
        assertThat(documento.secciones()).extracting(SeccionReporte::titulo)
                .containsExactly("Totales", "Clubes", "Cursos");
        assertThat(archivo.nombre()).matches("matricula_2026-2027-sierra_mis-clubes_\\d{8}-\\d{4}\\.pdf");
        verify(auditoria).registrar(eq("REPORTE_EXPORTADO"), eq("REPORTE"), isNull(),
                contains("institucionId=clubes del docente"));
    }

    @Test
    void sinPeriodoActivoRespondeSolicitudIncorrecta() {
        UsuarioPrincipal admin = usuario("ADMIN", null);
        when(periodoRepository.findByActivoTrue()).thenReturn(Optional.empty());
        when(periodoRepository.findById(99)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.resumen(FormatoReporte.PDF, null, null, null, admin))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("No hay un período académico activo")
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThatThrownBy(() -> service.resumen(FormatoReporte.PDF, 99, null, null, admin))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(clubService, auditoria);
    }

    @Test
    void nominaCompletaTieneNombresYSobrecupoOrdenadaPorApellidos() {
        UsuarioPrincipal admin = usuario("ADMIN", null);
        when(clubService.obtener(7L, admin)).thenReturn(club(7L, "Robótica básica", 8L, ELOY, 10, 11, 0,
                EstadoClub.ACTIVO));
        when(cursoService.listar(null, null, 7L, null, null, null, 0, 100, admin)).thenReturn(pagina(List.of(
                curso(40L, 7L, "Arduino I", 10, 9, EstadoCurso.EN_CURSO, LocalDate.of(2026, 9, 1))), 0, 1));
        when(inscripcionService.listar(null, 7L, null, null, null, 0, 100, admin)).thenReturn(pagina(List.of(
                completa(1L, "EST-0001", "Luis", "Zambrano", false),
                completa(3L, "EST-0003", "Bruno", "Álvarez", true),
                completa(2L, "EST-0002", "Ana Lucía", "Mora Vera", false)), 0, 1));

        ArchivoReporte archivo = service.club(FormatoReporte.XLSX, 7L, null, admin);

        DocumentoReporte documento = documento(generadorXlsx);
        assertThat(documento.titulo()).isEqualTo("TIPI 3.0 · Nómina del club");
        assertThat(documento.encabezado()).containsSubsequence("Club: Robótica básica", "Institución: " + ELOY,
                "Docente: Pérez Ana", "Período: " + PERIODO, "Estado del club: Activo",
                "Filtro de estado: Todas las inscripciones");
        assertThat(documento.secciones()).extracting(SeccionReporte::titulo)
                .containsExactly("Cupos del club", "Cursos del club", "Inscritos");
        assertThat(documento.secciones().get(0).tabla().filas()).containsExactly(
                List.of("Cupo máximo", 10L), List.of("Integrantes activos", 11L), List.of("Cupos disponibles", 0L),
                List.of("% ocupación", new Porcentaje(110.0)));
        assertThat(documento.secciones().get(1).tabla().columnas()).extracting(ColumnaReporte::titulo)
                .containsExactly("Curso", "Nivel", "Modalidad", "Estado", "Fecha de inicio", "Fecha de fin",
                        "Cupo máximo", "Inscritos activos", "Cupos disponibles", "% ocupación");

        TablaReporte tabla = documento.secciones().get(2).tabla();
        assertThat(tabla.columnas()).extracting(ColumnaReporte::titulo).containsExactly("Código", "Apellidos",
                "Nombres", "Curso educativo", "Fecha de ingreso", "Fecha de retiro", "Estado", "Cursos",
                "Sobrecupo autorizado");
        assertThat(tabla.filas()).extracting(f -> f.get(1)).containsExactly("Álvarez", "Mora Vera", "Zambrano");
        assertThat(tabla.filas().get(0)).containsExactly("EST-0003", "Álvarez", "Bruno", "8.º EGB",
                LocalDate.of(2026, 9, 3), null, "Activa", "Arduino I (Activa); Scratch (Finalizada)", "Sí");
        assertThat(tabla.filas().get(1).get(8)).isEqualTo("No");

        assertThat(archivo.nombre()).matches("nomina-club_7_\\d{8}-\\d{4}\\.xlsx");
        verify(auditoria).registrar(eq("REPORTE_EXPORTADO"), eq("REPORTE"), eq(7L),
                startsWith("reporte=MATRICULA_CLUB, formato=XLSX, clubId=7, estado=todas, archivo=nomina-club_7_"));
    }

    @Test
    void nominaMinimaNoTieneNombresNiSobrecupoYSeOrdenaPorCodigo() {
        UsuarioPrincipal coordinador = usuario("COORDINADOR", null);
        when(clubService.obtener(7L, coordinador)).thenReturn(club(7L, "Robótica básica", 8L, ELOY, 10, 2, 8,
                EstadoClub.ACTIVO));
        when(inscripcionService.listar(null, 7L, null, null, EstadoInscripcion.RETIRADA, 0, 100, coordinador))
                .thenReturn(pagina(minimas(), 0, 1));

        ArchivoReporte archivo = service.club(FormatoReporte.PDF, 7L, EstadoInscripcion.RETIRADA, coordinador);

        DocumentoReporte documento = documento(generadorPdf);
        assertThat(documento.encabezado()).contains("Filtro de estado: Retirada");
        TablaReporte tabla = documento.secciones().get(2).tabla();
        assertThat(tabla.columnas()).extracting(ColumnaReporte::titulo).containsExactly("Código", "Curso educativo",
                "Fecha de ingreso", "Fecha de retiro", "Estado", "Cursos");
        assertThat(tabla.filas()).extracting(f -> f.get(0)).containsExactly("EST-0001", "EST-0002", "EST-0010");
        assertThat(celdas(documento)).noneMatch(c -> NOMBRES.stream().anyMatch(c::contains));
        assertThat(archivo.nombre()).matches("nomina-club_7_retirada_\\d{8}-\\d{4}\\.pdf");
        verify(auditoria).registrar(eq("REPORTE_EXPORTADO"), eq("REPORTE"), eq(7L), contains("estado=RETIRADA"));
    }

    @Test
    void sinPermisoSobreElClubNoSeGeneraNiSeAudita() {
        UsuarioPrincipal docente = usuario("DOCENTE", 8L);
        when(clubService.obtener(63L, docente))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "No tiene permisos sobre este club."));

        assertThatThrownBy(() -> service.club(FormatoReporte.PDF, 63L, null, docente))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        verifyNoInteractions(auditoria, generadorPdf, generadorXlsx, inscripcionService, cursoService);
    }

    @Test
    void laAuditoriaNoLlevaNombresNiCodigosDeEstudiantes() {
        UsuarioPrincipal admin = usuario("ADMIN", null);
        when(clubService.obtener(7L, admin)).thenReturn(club(7L, "Robótica básica", 8L, ELOY, 10, 2, 8,
                EstadoClub.ACTIVO));
        when(inscripcionService.listar(null, 7L, null, null, null, 0, 100, admin)).thenReturn(pagina(List.of(
                completa(1L, "EST-0001", "Luis", "Zambrano", false),
                completa(2L, "EST-0002", "Ana Lucía", "Mora Vera", true)), 0, 1));
        when(clubService.listar(null, null, 2, null, 0, 100, admin)).thenReturn(pagina(List.of(
                club(7L, "Robótica básica", 8L, ELOY, 10, 2, 8, EstadoClub.ACTIVO)), 0, 1));

        service.club(FormatoReporte.PDF, 7L, null, admin);
        service.resumen(FormatoReporte.XLSX, null, null, null, admin);

        ArgumentCaptor<String> detalle = ArgumentCaptor.forClass(String.class);
        verify(auditoria, times(2)).registrar(eq("REPORTE_EXPORTADO"), eq("REPORTE"), any(), detalle.capture());
        assertThat(detalle.getAllValues()).hasSize(2).allSatisfy(d -> {
            assertThat(d).doesNotContain("EST-");
            NOMBRES.forEach(n -> assertThat(d).doesNotContain(n));
        });
    }

    @Test
    void laNominaMinimaNoTieneNombresEnPdfNiEnXlsx() throws Exception {
        ReporteMatriculaService real = servicio(new GeneradorPdfReporte(), new GeneradorXlsxReporte());
        UsuarioPrincipal consulta = usuario("CONSULTA", null);
        when(clubService.obtener(7L, consulta)).thenReturn(club(7L, "Robótica básica", 8L, ELOY, 10, 2, 8,
                EstadoClub.ACTIVO));
        when(inscripcionService.listar(null, 7L, null, null, null, 0, 100, consulta))
                .thenReturn(pagina(minimas(), 0, 1));

        ArchivoReporte xlsx = real.club(FormatoReporte.XLSX, 7L, null, consulta);
        ArchivoReporte pdf = real.club(FormatoReporte.PDF, 7L, null, consulta);

        try (XSSFWorkbook libro = new XSSFWorkbook(new ByteArrayInputStream(xlsx.contenido()))) {
            Sheet hoja = libro.getSheet("Inscritos");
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
            assertThat(textos).doesNotContain("Nombres", "Apellidos", "Sobrecupo autorizado")
                    .contains("Código", "Cursos");
            assertThat(hoja.getRow(titulos.getRowNum() + 1).getCell(0).getStringCellValue()).isEqualTo("EST-0001");
        }
        try (PDDocument documento = Loader.loadPDF(pdf.contenido())) {
            String texto = new PDFTextStripper().getText(documento);
            assertThat(texto).contains("EST-0001", "Inscritos", "Nómina del club")
                    .doesNotContain("Nombres", "Apellidos", "Sobrecupo");
            NOMBRES.forEach(n -> assertThat(texto).doesNotContain(n));
        }
    }

    private ReporteMatriculaService servicio(GeneradorPdfReporte pdf, GeneradorXlsxReporte xlsx) {
        AlcanceInstitucional alcance = new AlcanceInstitucional();
        return new ReporteMatriculaService(clubService, cursoService, inscripcionService, periodoRepository, alcance,
                new ApoyoReportes(institucionRepository, alcance, pdf, xlsx), auditoria);
    }

    private void conteos(Long clubId, UsuarioPrincipal usuario, long activas, long retiradas, long trasladadas,
                         long finalizadas) {
        conteo(clubId, usuario, EstadoInscripcion.ACTIVA, activas);
        conteo(clubId, usuario, EstadoInscripcion.RETIRADA, retiradas);
        conteo(clubId, usuario, EstadoInscripcion.TRASLADADA, trasladadas);
        conteo(clubId, usuario, EstadoInscripcion.FINALIZADA, finalizadas);
    }

    private void conteo(Long clubId, UsuarioPrincipal usuario, EstadoInscripcion estado, long total) {
        conteosSimulados.computeIfAbsent(usuario, u -> new HashMap<>())
                .computeIfAbsent(clubId, id -> new EnumMap<>(EstadoInscripcion.class))
                .put(estado, total);
    }

    private void cursos(UsuarioPrincipal usuario, CursoResponse... cursos) {
        cursosSimulados.computeIfAbsent(usuario, u -> new ArrayList<>()).addAll(List.of(cursos));
    }

    private static <T> PaginaResponse<T> pagina(List<T> contenido, int pagina, int totalPaginas) {
        return new PaginaResponse<>(contenido, pagina, 100, (long) totalPaginas * contenido.size(), totalPaginas);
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

    private ClubResponse club(Long id, String nombre, Long institucionId, String institucion, int cupo,
                              long integrantes, long disponibles, EstadoClub estado) {
        return new ClubResponse(id, institucionId, institucion, 2, PERIODO, 5L, "Pérez Ana", nombre, null,
                LocalDate.of(2026, 8, 1), null, null, null, null, cupo, integrantes, disponibles, estado);
    }

    private CursoResponse curso(Long id, Long clubId, String nombre, int cupo, long inscritos, EstadoCurso estado,
                                LocalDate inicio) {
        return new CursoResponse(id, clubId, "Club " + clubId, 8L, ELOY, nombre, null, NivelCurso.PRINCIPIANTE,
                ModalidadCurso.HIBRIDO, null, null, false, inicio, LocalDate.of(2026, 12, 15), (short) 40, 2.0,
                cupo, inscritos, Math.max(cupo - inscritos, 0), estado, List.of());
    }

    private InscripcionVista completa(Long id, String codigo, String nombres, String apellidos, boolean sobrecupo) {
        return new InscripcionResponse(id, id, codigo, nombres, apellidos, CursoEducativo.EGB_8, "8.º EGB", 8L,
                ELOY, 7L, "Robótica básica", PERIODO, LocalDate.of(2026, 9, 3), null, EstadoInscripcion.ACTIVA,
                sobrecupo, List.of(
                        new InscripcionCursoResponse(1L, 40L, "Arduino I", NivelCurso.PRINCIPIANTE,
                                LocalDate.of(2026, 9, 3), null, EstadoInscripcionCurso.ACTIVA, null),
                        new InscripcionCursoResponse(2L, 39L, "Scratch", NivelCurso.PRINCIPIANTE,
                                LocalDate.of(2026, 5, 3), LocalDate.of(2026, 7, 3),
                                EstadoInscripcionCurso.FINALIZADA, null)));
    }

    private List<InscripcionVista> minimas() {
        return List.of(minima(10L, "EST-0010"), minima(1L, "EST-0001"), minima(2L, "EST-0002"));
    }

    private InscripcionVista minima(Long id, String codigo) {
        return new InscripcionResumenResponse(id, id, codigo, CursoEducativo.BGU_1, "1.º BGU", 8L, ELOY, 7L,
                "Robótica básica", PERIODO, LocalDate.of(2026, 9, 3), LocalDate.of(2026, 10, 1),
                EstadoInscripcion.RETIRADA, List.of());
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
