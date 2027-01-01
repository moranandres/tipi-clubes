package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.certificados.CertificadoService;
import ec.edu.ups.tipi.certificados.EstadoCertificado;
import ec.edu.ups.tipi.certificados.TipoCertificado;
import ec.edu.ups.tipi.certificados.dto.CertificadoResponse;
import ec.edu.ups.tipi.certificados.dto.CertificadoResumenResponse;
import ec.edu.ups.tipi.certificados.dto.CertificadoVista;
import ec.edu.ups.tipi.clubes.ClubService;
import ec.edu.ups.tipi.clubes.EstadoClub;
import ec.edu.ups.tipi.clubes.dto.ClubResponse;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.common.PaginaResponse;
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
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.notNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReporteCertificadosServiceTest {

    private static final String ELOY = "Unidad Educativa Fiscal \"Eloy Alfaro\"";
    private static final String ROLDOS = "Unidad Educativa \"Jaime Roldós\"";
    private static final String PERIODO = "2026-2027 Sierra";
    private static final List<String> NOMBRES = List.of("Ana Lucía", "Mora Vera", "Luis", "Zambrano", "Bruno",
            "Álvarez", "Ruiz Carla", "Pérez Ana", "Error en el nombre del curso");
    private static final List<String> COLUMNAS_COMPLETAS = List.of("Apellidos", "Nombres", "Emitido por",
            "Anulado por", "Motivo de anulación");

    private CertificadoService certificadoService;
    private ClubService clubService;
    private PeriodoRepository periodoRepository;
    private InstitucionRepository institucionRepository;
    private GeneradorPdfReporte generadorPdf;
    private GeneradorXlsxReporte generadorXlsx;
    private AuditoriaService auditoria;
    private ReporteCertificadosService service;

    @BeforeEach
    void preparar() {
        certificadoService = mock(CertificadoService.class);
        clubService = mock(ClubService.class);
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
    }

    @Test
    void reporteGlobalTieneTodasLasSeccionesYLosConteosCuadranConLasFilas() {
        UsuarioPrincipal admin = usuario("ADMIN", null);
        clubesDelPeriodo(admin);
        when(certificadoService.listar(null, null, null, null, null, null, null, null, 0, 100, admin))
                .thenReturn(pagina(completos(), 0, 1));

        ArchivoReporte archivo = service.generar(FormatoReporte.PDF, null, null, null, null, null, null, null, admin);

        DocumentoReporte documento = documento(generadorPdf);
        assertThat(documento.titulo()).isEqualTo("TIPI 3.0 · Reporte de certificados");
        assertThat(documento.secciones()).extracting(SeccionReporte::titulo)
                .containsExactly("Totales", "Por institución", "Por club", "Certificados");
        assertThat(documento.encabezado()).containsSubsequence("Período: " + PERIODO,
                "Institución: Todas las instituciones", "Club: Todos los clubes", "Tipo: Todos los tipos",
                "Estado: Vigentes y anulados", "Rango de emisión: Todo el período");
        assertThat(documento.encabezado()).contains("Los certificados no se eliminan: un certificado anulado "
                + "conserva su código y deja de ser válido en la verificación pública.");
        assertThat(documento.encabezado()).anyMatch(l -> l.matches("Datos al \\d{2}/\\d{2}/\\d{4} \\d{2}:\\d{2}"));
        assertThat(documento.encabezado()).anyMatch(l -> l.matches(
                "Generado el \\d{2}/\\d{2}/\\d{4} \\d{2}:\\d{2} \\(America/Guayaquil\\) por admin"));

        TablaReporte totales = documento.secciones().get(0).tabla();
        assertThat(totales.columnas()).extracting(ColumnaReporte::titulo)
                .containsExactly("Tipo de certificado", "Vigentes", "Anulados", "Total");
        assertThat(totales.filas()).containsExactly(
                List.of("Participación en curso", 1L, 0L, 1L),
                List.of("Aprobación de curso", 0L, 1L, 1L),
                List.of("Participación en competencia", 1L, 0L, 1L),
                List.of("Reconocimiento en competencia", 0L, 0L, 0L),
                List.of("Total", 2L, 1L, 3L));

        TablaReporte porInstitucion = documento.secciones().get(1).tabla();
        assertThat(porInstitucion.columnas()).extracting(ColumnaReporte::titulo).containsExactly("Institución",
                "Participación en curso (vigentes)", "Aprobación de curso (vigentes)",
                "Participación en competencia (vigentes)", "Reconocimiento en competencia (vigentes)", "Anulados",
                "Total");
        assertThat(porInstitucion.filas()).containsExactly(
                List.of(ROLDOS, 0L, 0L, 1L, 0L, 0L, 1L),
                List.of(ELOY, 1L, 0L, 0L, 0L, 1L, 2L));

        TablaReporte porClub = documento.secciones().get(2).tabla();
        assertThat(porClub.columnas()).extracting(ColumnaReporte::titulo).startsWith("Institución", "Club");
        assertThat(porClub.filas()).containsExactly(
                List.of(ROLDOS, "Programación creativa", 0L, 0L, 1L, 0L, 0L, 1L),
                List.of(ELOY, "Robótica avanzada", 0L, 0L, 0L, 0L, 0L, 0L),
                List.of(ELOY, "Robótica básica", 1L, 0L, 0L, 0L, 1L, 2L));

        TablaReporte lista = documento.secciones().get(3).tabla();
        assertThat(lista.filas()).hasSize(3);
        long totalPorClub = porClub.filas().stream().mapToLong(f -> (Long) f.get(f.size() - 1)).sum();
        long totalPorInstitucion = porInstitucion.filas().stream().mapToLong(f -> (Long) f.get(f.size() - 1)).sum();
        assertThat(totalPorClub).isEqualTo(totalPorInstitucion).isEqualTo(lista.filas().size()).isEqualTo(3L);
        long anuladosEnLista = lista.filas().stream().filter(f -> "Anulado".equals(f.get(4))).count();
        assertThat(anuladosEnLista).isEqualTo((Long) totales.filas().get(4).get(2));
        long vigentesEnLista = lista.filas().stream().filter(f -> "Vigente".equals(f.get(4))).count();
        assertThat(vigentesEnLista).isEqualTo((Long) totales.filas().get(4).get(1));
        assertThat(lista.filas()).noneMatch(f -> "Emitido".equals(f.get(4)));

        assertThat(archivo.nombre()).matches("certificados_2026-2027-sierra_todas_\\d{8}-\\d{4}\\.pdf");
        ArgumentCaptor<String> detalle = ArgumentCaptor.forClass(String.class);
        verify(auditoria).registrar(eq("REPORTE_EXPORTADO"), eq("REPORTE"), isNull(), detalle.capture());
        assertThat(detalle.getValue()).startsWith("reporte=CERTIFICADOS, formato=PDF, periodoId=2, "
                + "institucionId=todas, clubId=todos, tipo=todos, estado=todos, desde=null, hasta=null, "
                + "archivo=certificados_2026-2027-sierra_todas_");
        verifyNoInteractions(generadorXlsx);
    }

    @Test
    void filtroDeCertificadosEmitidosSeRotulaComoVigente() {
        UsuarioPrincipal admin = usuario("ADMIN", null);
        clubesDelPeriodo(admin);
        List<CertificadoVista> vigentes = completos().stream()
                .filter(c -> ((CertificadoResponse) c).estado() == EstadoCertificado.EMITIDO).toList();
        when(certificadoService.listar(null, null, null, null, null, EstadoCertificado.EMITIDO, null, null, 0, 100,
                admin)).thenReturn(pagina(vigentes, 0, 1));

        service.generar(FormatoReporte.XLSX, null, null, null, null, EstadoCertificado.EMITIDO, null, null, admin);

        DocumentoReporte documento = documento(generadorXlsx);
        assertThat(documento.encabezado()).contains("Estado: Vigente").doesNotContain("Estado: Emitido");
        assertThat(documento.secciones().get(3).tabla().filas()).isNotEmpty()
                .allMatch(f -> "Vigente".equals(f.get(4)));
    }

    @Test
    void clubDelPeriodoSinCertificadosApareceConCeros() {
        UsuarioPrincipal admin = usuario("ADMIN", null);
        clubesDelPeriodo(admin);
        when(certificadoService.listar(null, null, null, null, TipoCertificado.PARTICIPACION_CURSO, null, null,
                null, 0, 100, admin)).thenReturn(pagina(List.of(completos().get(0)), 0, 1));

        service.generar(FormatoReporte.XLSX, null, null, null, TipoCertificado.PARTICIPACION_CURSO, null, null, null,
                admin);

        DocumentoReporte documento = documento(generadorXlsx);
        assertThat(documento.encabezado()).contains("Tipo: Participación en curso");
        TablaReporte porClub = documento.secciones().get(2).tabla();
        assertThat(porClub.columnas()).extracting(ColumnaReporte::titulo).containsExactly("Institución", "Club",
                "Participación en curso (vigentes)", "Anulados", "Total");
        assertThat(porClub.filas()).containsExactly(
                List.of(ROLDOS, "Programación creativa", 0L, 0L, 0L),
                List.of(ELOY, "Robótica avanzada", 0L, 0L, 0L),
                List.of(ELOY, "Robótica básica", 1L, 0L, 1L));
    }

    @Test
    void descartaCertificadosDeClubesQueNoSonDelPeriodo() {
        UsuarioPrincipal admin = usuario("ADMIN", null);
        clubesDelPeriodo(admin);
        List<CertificadoVista> conAjeno = new ArrayList<>(completos());
        conAjeno.add(completo(4L, "TIPI-AAAA-AAAA-0004", TipoCertificado.RECONOCIMIENTO_COMPETENCIA,
                EstadoCertificado.EMITIDO, "EST-0004", "Marta", "Ríos", 50L, "Club de otro período", ELOY,
                LocalDate.of(2026, 11, 25), null, null, null));
        when(certificadoService.listar(null, null, null, null, null, null, null, null, 0, 100, admin))
                .thenReturn(pagina(conAjeno, 0, 1));

        service.generar(FormatoReporte.PDF, null, null, null, null, null, null, null, admin);

        DocumentoReporte documento = documento(generadorPdf);
        assertThat(documento.secciones().get(3).tabla().filas()).extracting(f -> f.get(1))
                .containsExactly("TIPI-AAAA-AAAA-0003", "TIPI-AAAA-AAAA-0001", "TIPI-AAAA-AAAA-0002");
        assertThat(documento.secciones().get(0).tabla().filas().get(3))
                .isEqualTo(List.of("Reconocimiento en competencia", 0L, 0L, 0L));
        assertThat(celdas(documento)).noneMatch(c -> c.contains("Club de otro período") || c.contains("EST-0004"));
    }

    @Test
    void recorreVariasPaginasConUnaSolaBusquedaSinLlamadasPorClub() {
        UsuarioPrincipal admin = usuario("ADMIN", null);
        when(clubService.listar(null, 8L, 2, null, 0, 100, admin)).thenReturn(pagina(List.of(
                club(7L, "Robótica básica", 8L, ELOY, 2)), 0, 2));
        when(clubService.listar(null, 8L, 2, null, 1, 100, admin)).thenReturn(pagina(List.of(
                club(11L, "Robótica avanzada", 8L, ELOY, 2)), 1, 2));
        List<CertificadoVista> todos = completos();
        when(certificadoService.listar(null, 8L, null, null, null, null, null, null, 0, 100, admin))
                .thenReturn(pagina(List.of(todos.get(0)), 0, 2));
        when(certificadoService.listar(null, 8L, null, null, null, null, null, null, 1, 100, admin))
                .thenReturn(pagina(List.of(todos.get(2)), 1, 2));

        ArchivoReporte archivo = service.generar(FormatoReporte.XLSX, 2, 8L, null, null, null, null, null, admin);

        DocumentoReporte documento = documento(generadorXlsx);
        assertThat(documento.encabezado()).contains("Institución: " + ELOY);
        assertThat(documento.secciones()).extracting(SeccionReporte::titulo)
                .containsExactly("Totales", "Por club", "Certificados");
        assertThat(documento.secciones().get(2).tabla().filas()).hasSize(2);
        assertThat(archivo.nombre())
                .matches("certificados_2026-2027-sierra_unidad-educativa-fiscal-eloy-alfaro_\\d{8}-\\d{4}\\.xlsx");
        verify(certificadoService, times(2)).listar(any(), any(), any(), any(), any(), any(), any(), any(), anyInt(),
                anyInt(), any());
        verify(certificadoService, never()).listar(any(), any(), notNull(), any(), any(), any(), any(), any(),
                anyInt(), anyInt(), any());
        verify(certificadoService, never()).listar(null, 8L, null, null, null, null, null, null, 2, 100, admin);
        verify(clubService, never()).listar(null, 8L, 2, null, 2, 100, admin);
    }

    @Test
    void responsableConInstitucionAjenaRecibeProhibidoSinConsultarNiAuditar() {
        UsuarioPrincipal responsable = usuario("RESP_INSTITUCIONAL", 8L);

        assertThatThrownBy(() -> service.generar(FormatoReporte.PDF, null, 2L, null, null, null, null, null,
                responsable))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        verifyNoInteractions(certificadoService, clubService, auditoria, generadorPdf, generadorXlsx);
    }

    @Test
    void clubFueraDeAlcanceODeOtroPeriodoNoSeGeneraNiSeAudita() {
        UsuarioPrincipal docente = usuario("DOCENTE", 8L);
        when(clubService.obtener(63L, docente))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "No tiene permisos sobre este club."));

        assertThatThrownBy(() -> service.generar(FormatoReporte.PDF, null, null, 63L, null, null, null, null,
                docente))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);

        UsuarioPrincipal admin = usuario("ADMIN", null);
        when(clubService.obtener(7L, admin)).thenReturn(club(7L, "Robótica básica", 8L, ELOY, 2));

        assertThatThrownBy(() -> service.generar(FormatoReporte.PDF, 3, null, 7L, null, null, null, null, admin))
                .isInstanceOf(ApiException.class)
                .hasMessage("El club no pertenece al período indicado.")
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThatThrownBy(() -> service.generar(FormatoReporte.PDF, null, 9L, 7L, null, null, null, null, admin))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(certificadoService, auditoria, generadorPdf, generadorXlsx);
    }

    @Test
    void rangoInvertidoRespondeSolicitudIncorrectaSinConsultar() {
        UsuarioPrincipal admin = usuario("ADMIN", null);

        assertThatThrownBy(() -> service.generar(FormatoReporte.XLSX, null, null, null, null, null,
                LocalDate.of(2026, 10, 1), LocalDate.of(2026, 9, 1), admin))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("hasta")
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(certificadoService, clubService, auditoria, generadorPdf, generadorXlsx);
    }

    @Test
    void docenteVeSusClubesSinSeccionPorInstitucion() {
        UsuarioPrincipal docente = usuario("DOCENTE", 8L);
        when(clubService.listar(null, null, 2, null, 0, 100, docente)).thenReturn(pagina(List.of(
                club(7L, "Robótica básica", 8L, ELOY, 2),
                club(9L, "Programación creativa", 9L, ROLDOS, 2)), 0, 1));
        when(certificadoService.listar(null, null, null, null, null, null, null, null, 0, 100, docente))
                .thenReturn(pagina(completos(), 0, 1));

        ArchivoReporte archivo = service.generar(FormatoReporte.PDF, null, null, null, null, null, null, null,
                docente);

        DocumentoReporte documento = documento(generadorPdf);
        assertThat(documento.encabezado()).contains("Institución: Clubes que coordina el docente");
        assertThat(documento.secciones()).extracting(SeccionReporte::titulo)
                .containsExactly("Totales", "Por club", "Certificados");
        assertThat(archivo.nombre()).matches("certificados_2026-2027-sierra_mis-clubes_\\d{8}-\\d{4}\\.pdf");
        verify(auditoria).registrar(eq("REPORTE_EXPORTADO"), eq("REPORTE"), isNull(),
                contains("institucionId=clubes del docente"));

        when(clubService.obtener(7L, docente)).thenReturn(club(7L, "Robótica básica", 8L, ELOY, 2));
        when(certificadoService.listar(null, null, 7L, null, null, EstadoCertificado.ANULADO, null, null, 0, 100,
                docente)).thenReturn(pagina(List.of(completos().get(2)), 0, 1));

        ArchivoReporte delClub = service.generar(FormatoReporte.XLSX, 2, null, 7L, null, EstadoCertificado.ANULADO,
                null, null, docente);

        DocumentoReporte documentoClub = documento(generadorXlsx);
        assertThat(documentoClub.encabezado()).contains("Institución: Clubes que coordina el docente",
                "Club: Robótica básica", "Estado: Anulado");
        assertThat(documentoClub.secciones().get(1).tabla().filas()).containsExactly(
                List.of(ELOY, "Robótica básica", 0L, 0L, 0L, 0L, 1L, 1L));
        assertThat(delClub.nombre()).matches("certificados_2026-2027-sierra_mis-clubes_club-7_\\d{8}-\\d{4}\\.xlsx");
        verify(auditoria).registrar(eq("REPORTE_EXPORTADO"), eq("REPORTE"), eq(7L),
                contains("clubId=7, tipo=todos, estado=ANULADO"));
    }

    @Test
    void vistaCompletaIncluyeNombresEmisoresYMotivos() throws Exception {
        UsuarioPrincipal admin = usuario("ADMIN", null);
        clubesDelPeriodo(admin);
        when(certificadoService.listar(null, null, null, null, null, null, null, null, 0, 100, admin))
                .thenReturn(pagina(completos(), 0, 1));

        service.generar(FormatoReporte.PDF, null, null, null, null, null, null, null, admin);

        TablaReporte lista = documento(generadorPdf).secciones().get(3).tabla();
        assertThat(lista.columnas()).extracting(ColumnaReporte::titulo).containsExactly("Fecha de emisión",
                "Código de verificación", "Tipo", "Título", "Estado", "Código", "Apellidos", "Nombres",
                "Institución", "Club", "Emitido por", "Fecha de anulación", "Anulado por", "Motivo de anulación");
        assertThat(lista.filas().get(2)).containsExactly(LocalDate.of(2026, 10, 5), "TIPI-AAAA-AAAA-0002",
                "Aprobación de curso", "Aprobación de Arduino I", "Anulado", "EST-0002", "Mora Vera", "Ana Lucía",
                ELOY, "Robótica básica", "Pérez Ana", LocalDate.of(2026, 10, 10), "Ruiz Carla",
                "Error en el nombre del curso");

        ReporteCertificadosService real = servicio(new GeneradorPdfReporte(), new GeneradorXlsxReporte());
        ArchivoReporte xlsx = real.generar(FormatoReporte.XLSX, null, null, null, null, null, null, null, admin);
        ArchivoReporte pdf = real.generar(FormatoReporte.PDF, null, null, null, null, null, null, null, admin);
        assertThat(titulosDeCertificados(xlsx)).containsAll(COLUMNAS_COMPLETAS);
        assertThat(textoPdf(pdf)).contains("Mora Vera", "Ruiz Carla", "EST-0002", "TIPI-AAAA-AAAA-0002",
                "10/10/2026");
    }

    @Test
    void vistaMinimaNoTieneColumnasDeNombresEnElDocumentoNiEnLosArchivos() throws Exception {
        UsuarioPrincipal coordinador = usuario("COORDINADOR", null);
        clubesDelPeriodo(coordinador);
        when(certificadoService.listar(null, null, null, null, null, null, null, null, 0, 100, coordinador))
                .thenReturn(pagina(minimos(), 0, 1));

        service.generar(FormatoReporte.PDF, null, null, null, null, null, null, null, coordinador);

        DocumentoReporte documento = documento(generadorPdf);
        TablaReporte lista = documento.secciones().get(3).tabla();
        assertThat(lista.columnas()).extracting(ColumnaReporte::titulo).containsExactly("Fecha de emisión",
                "Código de verificación", "Tipo", "Título", "Estado", "Código", "Institución", "Club",
                "Fecha de anulación");
        assertThat(lista.filas()).extracting(f -> f.get(5)).containsExactly("EST-0003", "EST-0001", "EST-0002");

        ReporteCertificadosService real = servicio(new GeneradorPdfReporte(), new GeneradorXlsxReporte());
        ArchivoReporte xlsx = real.generar(FormatoReporte.XLSX, null, null, null, null, null, null, null,
                coordinador);
        ArchivoReporte pdf = real.generar(FormatoReporte.PDF, null, null, null, null, null, null, null, coordinador);

        List<String> titulos = titulosDeCertificados(xlsx);
        assertThat(titulos).contains("Código", "Fecha de anulación");
        COLUMNAS_COMPLETAS.forEach(c -> assertThat(titulos).doesNotContain(c));
        try (XSSFWorkbook libro = new XSSFWorkbook(new ByteArrayInputStream(xlsx.contenido()))) {
            for (Sheet hoja : libro) {
                for (Row fila : hoja) {
                    for (Cell celda : fila) {
                        if (celda.getCellType() == CellType.STRING) {
                            String valor = celda.getStringCellValue();
                            NOMBRES.forEach(n -> assertThat(valor).doesNotContain(n));
                        }
                    }
                }
            }
        }
        String texto = textoPdf(pdf);
        assertThat(texto).contains("EST-0001", "Reporte de certificados");
        COLUMNAS_COMPLETAS.forEach(c -> assertThat(texto).doesNotContain(c));
        NOMBRES.forEach(n -> assertThat(texto).doesNotContain(n));
    }

    @Test
    void laAuditoriaNoLlevaNombresNiCodigos() {
        UsuarioPrincipal admin = usuario("ADMIN", null);
        clubesDelPeriodo(admin);
        when(certificadoService.listar(null, null, null, null, null, null, null, null, 0, 100, admin))
                .thenReturn(pagina(completos(), 0, 1));
        when(clubService.obtener(7L, admin)).thenReturn(club(7L, "Robótica básica", 8L, ELOY, 2));
        when(certificadoService.listar(null, null, 7L, null, TipoCertificado.APROBACION_CURSO, null,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 31), 0, 100, admin))
                .thenReturn(pagina(List.of(completos().get(2)), 0, 1));

        service.generar(FormatoReporte.PDF, null, null, null, null, null, null, null, admin);
        service.generar(FormatoReporte.XLSX, null, null, 7L, TipoCertificado.APROBACION_CURSO, null,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 31), admin);

        ArgumentCaptor<String> detalle = ArgumentCaptor.forClass(String.class);
        verify(auditoria, times(2)).registrar(eq("REPORTE_EXPORTADO"), eq("REPORTE"), any(), detalle.capture());
        assertThat(detalle.getAllValues().get(1)).contains("clubId=7", "tipo=APROBACION_CURSO",
                "desde=2026-09-01", "hasta=2026-12-31", "_club-7_");
        assertThat(detalle.getAllValues()).hasSize(2).allSatisfy(d -> {
            assertThat(d).doesNotContain("EST-").doesNotContain("TIPI-");
            NOMBRES.forEach(n -> assertThat(d).doesNotContain(n));
        });
    }

    private ReporteCertificadosService servicio(GeneradorPdfReporte pdf, GeneradorXlsxReporte xlsx) {
        AlcanceInstitucional alcance = new AlcanceInstitucional();
        ApoyoReportes apoyo = new ApoyoReportes(institucionRepository, alcance, pdf, xlsx);
        return new ReporteCertificadosService(certificadoService,
                new AmbitoReportes(clubService, periodoRepository, alcance, apoyo), apoyo, auditoria);
    }

    private void clubesDelPeriodo(UsuarioPrincipal usuario) {
        when(clubService.listar(null, null, 2, null, 0, 100, usuario)).thenReturn(pagina(List.of(
                club(7L, "Robótica básica", 8L, ELOY, 2),
                club(11L, "Robótica avanzada", 8L, ELOY, 2),
                club(9L, "Programación creativa", 9L, ROLDOS, 2)), 0, 1));
    }

    private List<CertificadoVista> completos() {
        return List.of(
                completo(1L, "TIPI-AAAA-AAAA-0001", TipoCertificado.PARTICIPACION_CURSO, EstadoCertificado.EMITIDO,
                        "EST-0001", "Luis", "Zambrano", 7L, "Robótica básica", ELOY, LocalDate.of(2026, 10, 5),
                        null, null, null),
                completo(3L, "TIPI-AAAA-AAAA-0003", TipoCertificado.PARTICIPACION_COMPETENCIA,
                        EstadoCertificado.EMITIDO, "EST-0003", "Bruno", "Álvarez", 9L, "Programación creativa",
                        ROLDOS, LocalDate.of(2026, 11, 20), null, null, null),
                completo(2L, "TIPI-AAAA-AAAA-0002", TipoCertificado.APROBACION_CURSO, EstadoCertificado.ANULADO,
                        "EST-0002", "Ana Lucía", "Mora Vera", 7L, "Robótica básica", ELOY, LocalDate.of(2026, 10, 5),
                        "Ruiz Carla", Instant.parse("2026-10-10T15:00:00Z"), "Error en el nombre del curso"));
    }

    private List<CertificadoVista> minimos() {
        return List.of(
                minimo(2L, "TIPI-AAAA-AAAA-0002", TipoCertificado.APROBACION_CURSO, EstadoCertificado.ANULADO,
                        "EST-0002", 7L, "Robótica básica", ELOY, LocalDate.of(2026, 10, 5),
                        Instant.parse("2026-10-10T15:00:00Z")),
                minimo(1L, "TIPI-AAAA-AAAA-0001", TipoCertificado.PARTICIPACION_CURSO, EstadoCertificado.EMITIDO,
                        "EST-0001", 7L, "Robótica básica", ELOY, LocalDate.of(2026, 10, 5), null),
                minimo(3L, "TIPI-AAAA-AAAA-0003", TipoCertificado.PARTICIPACION_COMPETENCIA,
                        EstadoCertificado.EMITIDO, "EST-0003", 9L, "Programación creativa", ROLDOS,
                        LocalDate.of(2026, 11, 20), null));
    }

    private CertificadoVista completo(Long id, String codigo, TipoCertificado tipo, EstadoCertificado estado,
                                      String estudianteCodigo, String nombres, String apellidos, Long clubId,
                                      String clubNombre, String institucion, LocalDate emision, String anuladoPor,
                                      Instant anulacion, String motivo) {
        return new CertificadoResponse(id, codigo, tipo, titulo(tipo), estado, id, estudianteCodigo, nombres,
                apellidos, institucion.equals(ELOY) ? 8L : 9L, institucion, clubId, clubNombre, null, null, emision,
                3L, "Pérez Ana", anuladoPor == null ? null : 4L, anuladoPor, anulacion, motivo, "abc123", 1024L, null,
                "http://localhost:3000/verificar?codigo=" + codigo, Instant.parse("2026-10-05T12:00:00Z"));
    }

    private CertificadoVista minimo(Long id, String codigo, TipoCertificado tipo, EstadoCertificado estado,
                                    String estudianteCodigo, Long clubId, String clubNombre, String institucion,
                                    LocalDate emision, Instant anulacion) {
        return new CertificadoResumenResponse(id, codigo, tipo, titulo(tipo), estado, id, estudianteCodigo,
                institucion.equals(ELOY) ? 8L : 9L, institucion, clubId, clubNombre, emision, anulacion);
    }

    private static String titulo(TipoCertificado tipo) {
        return switch (tipo) {
            case PARTICIPACION_CURSO -> "Participación en Arduino I";
            case APROBACION_CURSO -> "Aprobación de Arduino I";
            case PARTICIPACION_COMPETENCIA -> "Participación en el Torneo Zonal";
            case RECONOCIMIENTO_COMPETENCIA -> "Primer lugar en el Torneo Zonal";
        };
    }

    private ClubResponse club(Long id, String nombre, Long institucionId, String institucion, Integer periodoId) {
        return new ClubResponse(id, institucionId, institucion, periodoId, PERIODO, 5L, "Pérez Ana", nombre, null,
                LocalDate.of(2026, 8, 1), null, null, null, null, 20, 10, 10, EstadoClub.ACTIVO);
    }

    private static <T> PaginaResponse<T> pagina(List<T> contenido, int pagina, int totalPaginas) {
        return new PaginaResponse<>(contenido, pagina, 100, (long) totalPaginas * contenido.size(), totalPaginas);
    }

    private List<String> titulosDeCertificados(ArchivoReporte xlsx) throws Exception {
        try (XSSFWorkbook libro = new XSSFWorkbook(new ByteArrayInputStream(xlsx.contenido()))) {
            Sheet hoja = libro.getSheet("Certificados");
            assertThat(hoja).isNotNull();
            for (Row fila : hoja) {
                Cell primera = fila.getCell(0);
                if (primera != null && primera.getCellType() == CellType.STRING
                        && "Fecha de emisión".equals(primera.getStringCellValue())) {
                    List<String> textos = new ArrayList<>();
                    fila.forEach(c -> textos.add(c.getStringCellValue()));
                    return textos;
                }
            }
        }
        throw new AssertionError("La hoja Certificados no tiene fila de títulos.");
    }

    private static String textoPdf(ArchivoReporte pdf) throws Exception {
        try (PDDocument documento = Loader.loadPDF(pdf.contenido())) {
            return new PDFTextStripper().getText(documento);
        }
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
