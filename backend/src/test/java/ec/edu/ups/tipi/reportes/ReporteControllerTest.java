package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.certificados.EstadoCertificado;
import ec.edu.ups.tipi.certificados.TipoCertificado;
import ec.edu.ups.tipi.clubes.EstadoClub;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.common.GlobalExceptionHandler;
import ec.edu.ups.tipi.inscripciones.EstadoInscripcion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReporteControllerTest {

    private ReporteSeguimientoService service;
    private ReporteAsistenciaService asistencia;
    private ReporteMatriculaService matricula;
    private ReporteCertificadosService certificados;
    private MockMvc mockMvc;

    @BeforeEach
    void preparar() {
        service = mock(ReporteSeguimientoService.class);
        asistencia = mock(ReporteAsistenciaService.class);
        matricula = mock(ReporteMatriculaService.class);
        certificados = mock(ReporteCertificadosService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new ReporteController(service, asistencia, matricula,
                        certificados))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
    }

    @Test
    void resumenEnPdfDevuelveElArchivoComoAdjunto() throws Exception {
        byte[] contenido = "%PDF-1.7".getBytes();
        when(service.resumen(eq(FormatoReporte.PDF), eq(3), isNull(), eq(LocalDate.of(2026, 9, 1)),
                eq(LocalDate.of(2026, 9, 30)), any()))
                .thenReturn(new ArchivoReporte("seguimiento_2026-2027_todas_20261202-1130.pdf",
                        FormatoReporte.PDF, contenido));

        mockMvc.perform(get("/api/reportes/seguimiento")
                        .param("formato", "PDF")
                        .param("periodoId", "3")
                        .param("desde", "2026-09-01")
                        .param("hasta", "2026-09-30"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition",
                        containsString("attachment; filename=\"seguimiento_2026-2027_todas_20261202-1130.pdf\"")))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(contenido));
    }

    @Test
    void detalleDeClubEnXlsxUsaElTipoDeHojaDeCalculo() throws Exception {
        byte[] contenido = new byte[]{80, 75, 3, 4};
        when(service.club(eq(FormatoReporte.XLSX), eq(7L), isNull(), isNull(), any()))
                .thenReturn(new ArchivoReporte("seguimiento-club_7_20261202-1130.xlsx", FormatoReporte.XLSX,
                        contenido));

        mockMvc.perform(get("/api/reportes/seguimiento/clubes/7").param("formato", "XLSX"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(FormatoReporte.TIPO_XLSX))
                .andExpect(header().string("Content-Disposition",
                        containsString("attachment; filename=\"seguimiento-club_7_20261202-1130.xlsx\"")))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().bytes(contenido));
    }

    @Test
    void formatoInvalidoRespondeSolicitudIncorrecta() throws Exception {
        mockMvc.perform(get("/api/reportes/seguimiento").param("formato", "DOCX"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(containsString("formato")));
        verifyNoInteractions(service);
    }

    @Test
    void formatoAusenteRespondeSolicitudIncorrecta() throws Exception {
        mockMvc.perform(get("/api/reportes/seguimiento/clubes/7"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(containsString("formato")));
        verifyNoInteractions(service);
    }

    @Test
    void faltaDePermisosDelServicioRespondeProhibido() throws Exception {
        when(service.club(eq(FormatoReporte.PDF), eq(9L), any(), any(), any()))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN,
                        "Solo puede consultar el seguimiento de los clubes que coordina."));

        mockMvc.perform(get("/api/reportes/seguimiento/clubes/9").param("formato", "PDF"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("Solo puede consultar el seguimiento de los clubes que coordina."));
    }

    @Test
    void consolidadoDeAsistenciaEnPdfDevuelveElArchivoComoAdjunto() throws Exception {
        byte[] contenido = "%PDF-1.7".getBytes();
        when(asistencia.resumen(eq(FormatoReporte.PDF), eq(3), eq(8L), isNull(), isNull(), any()))
                .thenReturn(new ArchivoReporte("asistencia_2026-2027_eloy-alfaro_20261202-1130.pdf",
                        FormatoReporte.PDF, contenido));

        mockMvc.perform(get("/api/reportes/asistencia")
                        .param("formato", "PDF")
                        .param("periodoId", "3")
                        .param("institucionId", "8"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition",
                        containsString("attachment; filename=\"asistencia_2026-2027_eloy-alfaro_20261202-1130.pdf\"")))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(contenido));
    }

    @Test
    void consolidadoDeAsistenciaEnXlsxUsaElTipoDeHojaDeCalculo() throws Exception {
        byte[] contenido = new byte[]{80, 75, 3, 4};
        when(asistencia.resumen(eq(FormatoReporte.XLSX), isNull(), isNull(), eq(LocalDate.of(2026, 9, 1)),
                eq(LocalDate.of(2026, 9, 30)), any()))
                .thenReturn(new ArchivoReporte("asistencia_2026-2027_todas_20261202-1130.xlsx", FormatoReporte.XLSX,
                        contenido));

        mockMvc.perform(get("/api/reportes/asistencia")
                        .param("formato", "XLSX")
                        .param("desde", "2026-09-01")
                        .param("hasta", "2026-09-30"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(FormatoReporte.TIPO_XLSX))
                .andExpect(header().string("Content-Disposition",
                        containsString("attachment; filename=\"asistencia_2026-2027_todas_20261202-1130.xlsx\"")))
                .andExpect(content().bytes(contenido));
    }

    @Test
    void asistenciaDelClubEnPdfYXlsxPasaElCurso() throws Exception {
        byte[] pdf = "%PDF-1.7".getBytes();
        byte[] xlsx = new byte[]{80, 75, 3, 4};
        when(asistencia.club(eq(FormatoReporte.PDF), eq(7L), eq(4L), isNull(), isNull(), any()))
                .thenReturn(new ArchivoReporte("asistencia-club_7_curso-4_20261202-1130.pdf", FormatoReporte.PDF,
                        pdf));
        when(asistencia.club(eq(FormatoReporte.XLSX), eq(7L), isNull(), isNull(), isNull(), any()))
                .thenReturn(new ArchivoReporte("asistencia-club_7_20261202-1130.xlsx", FormatoReporte.XLSX, xlsx));

        mockMvc.perform(get("/api/reportes/asistencia/clubes/7").param("formato", "PDF").param("cursoId", "4"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition",
                        containsString("attachment; filename=\"asistencia-club_7_curso-4_20261202-1130.pdf\"")))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().bytes(pdf));

        mockMvc.perform(get("/api/reportes/asistencia/clubes/7").param("formato", "XLSX"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(FormatoReporte.TIPO_XLSX))
                .andExpect(header().string("Content-Disposition",
                        containsString("attachment; filename=\"asistencia-club_7_20261202-1130.xlsx\"")))
                .andExpect(content().bytes(xlsx));
    }

    @Test
    void asistenciaConFormatoInvalidoOAusenteRespondeSolicitudIncorrecta() throws Exception {
        mockMvc.perform(get("/api/reportes/asistencia").param("formato", "DOCX"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(containsString("formato")));
        mockMvc.perform(get("/api/reportes/asistencia"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("formato")));
        mockMvc.perform(get("/api/reportes/asistencia/clubes/7").param("formato", "DOCX"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(containsString("formato")));
        mockMvc.perform(get("/api/reportes/asistencia/clubes/7"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("formato")));
        verifyNoInteractions(asistencia);
    }

    @Test
    void asistenciaFueraDeAlcanceRespondeProhibido() throws Exception {
        when(asistencia.resumen(eq(FormatoReporte.XLSX), any(), eq(2L), any(), any(), any()))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "No tiene permisos sobre esta institución."));
        when(asistencia.club(eq(FormatoReporte.PDF), eq(63L), any(), any(), any(), any()))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN,
                        "Solo puede consultar el resumen de asistencia de los clubes que coordina."));

        mockMvc.perform(get("/api/reportes/asistencia").param("formato", "XLSX").param("institucionId", "2"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("No tiene permisos sobre esta institución."));
        mockMvc.perform(get("/api/reportes/asistencia/clubes/63").param("formato", "PDF"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail")
                        .value("Solo puede consultar el resumen de asistencia de los clubes que coordina."));
    }

    @Test
    void consolidadoDeMatriculaEnPdfYXlsxDevuelveElArchivoComoAdjunto() throws Exception {
        byte[] pdf = "%PDF-1.7".getBytes();
        byte[] xlsx = new byte[]{80, 75, 3, 4};
        when(matricula.resumen(eq(FormatoReporte.PDF), eq(3), eq(8L), isNull(), any()))
                .thenReturn(new ArchivoReporte("matricula_2026-2027_eloy-alfaro_20261202-1130.pdf",
                        FormatoReporte.PDF, pdf));
        when(matricula.resumen(eq(FormatoReporte.XLSX), isNull(), isNull(), eq(EstadoClub.ACTIVO), any()))
                .thenReturn(new ArchivoReporte("matricula_2026-2027_todas_20261202-1130.xlsx", FormatoReporte.XLSX,
                        xlsx));

        mockMvc.perform(get("/api/reportes/matricula")
                        .param("formato", "PDF")
                        .param("periodoId", "3")
                        .param("institucionId", "8"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition",
                        containsString("attachment; filename=\"matricula_2026-2027_eloy-alfaro_20261202-1130.pdf\"")))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(pdf));

        mockMvc.perform(get("/api/reportes/matricula").param("formato", "XLSX").param("estadoClub", "ACTIVO"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(FormatoReporte.TIPO_XLSX))
                .andExpect(header().string("Content-Disposition",
                        containsString("attachment; filename=\"matricula_2026-2027_todas_20261202-1130.xlsx\"")))
                .andExpect(content().bytes(xlsx));
    }

    @Test
    void nominaDelClubEnPdfYXlsxPasaElEstado() throws Exception {
        byte[] pdf = "%PDF-1.7".getBytes();
        byte[] xlsx = new byte[]{80, 75, 3, 4};
        when(matricula.club(eq(FormatoReporte.PDF), eq(66L), eq(EstadoInscripcion.RETIRADA), any()))
                .thenReturn(new ArchivoReporte("nomina-club_66_retirada_20261202-1130.pdf", FormatoReporte.PDF, pdf));
        when(matricula.club(eq(FormatoReporte.XLSX), eq(66L), isNull(), any()))
                .thenReturn(new ArchivoReporte("nomina-club_66_20261202-1130.xlsx", FormatoReporte.XLSX, xlsx));

        mockMvc.perform(get("/api/reportes/matricula/clubes/66").param("formato", "PDF")
                        .param("estado", "RETIRADA"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition",
                        containsString("attachment; filename=\"nomina-club_66_retirada_20261202-1130.pdf\"")))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().bytes(pdf));

        mockMvc.perform(get("/api/reportes/matricula/clubes/66").param("formato", "XLSX"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(FormatoReporte.TIPO_XLSX))
                .andExpect(header().string("Content-Disposition",
                        containsString("attachment; filename=\"nomina-club_66_20261202-1130.xlsx\"")))
                .andExpect(content().bytes(xlsx));
    }

    @Test
    void matriculaConFormatoInvalidoOAusenteRespondeSolicitudIncorrecta() throws Exception {
        mockMvc.perform(get("/api/reportes/matricula").param("formato", "DOCX"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(containsString("formato")));
        mockMvc.perform(get("/api/reportes/matricula"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("formato")));
        mockMvc.perform(get("/api/reportes/matricula/clubes/66").param("formato", "DOCX"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(containsString("formato")));
        mockMvc.perform(get("/api/reportes/matricula/clubes/66"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("formato")));
        mockMvc.perform(get("/api/reportes/matricula/clubes/66").param("formato", "PDF").param("estado", "BORRADA"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(containsString("estado")));
        verifyNoInteractions(matricula);
    }

    @Test
    void matriculaFueraDeAlcanceRespondeProhibido() throws Exception {
        when(matricula.resumen(eq(FormatoReporte.PDF), any(), eq(2L), any(), any()))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "No tiene permisos sobre esta institución."));
        when(matricula.club(eq(FormatoReporte.XLSX), eq(65L), any(), any()))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "No tiene permisos sobre este club."));

        mockMvc.perform(get("/api/reportes/matricula").param("formato", "PDF").param("institucionId", "2"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("No tiene permisos sobre esta institución."));
        mockMvc.perform(get("/api/reportes/matricula/clubes/65").param("formato", "XLSX"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("No tiene permisos sobre este club."));
    }

    @Test
    void certificadosEnPdfYXlsxDevuelvenElArchivoComoAdjunto() throws Exception {
        byte[] pdf = "%PDF-1.7".getBytes();
        byte[] xlsx = new byte[]{80, 75, 3, 4};
        when(certificados.generar(eq(FormatoReporte.PDF), eq(3), eq(8L), eq(66L),
                eq(TipoCertificado.APROBACION_CURSO), eq(EstadoCertificado.ANULADO), eq(LocalDate.of(2026, 9, 1)),
                eq(LocalDate.of(2026, 12, 31)), any()))
                .thenReturn(new ArchivoReporte("certificados_2026-2027_eloy-alfaro_club-66_20261202-1130.pdf",
                        FormatoReporte.PDF, pdf));
        when(certificados.generar(eq(FormatoReporte.XLSX), isNull(), isNull(), isNull(), isNull(), isNull(),
                isNull(), isNull(), any()))
                .thenReturn(new ArchivoReporte("certificados_2026-2027_todas_20261202-1130.xlsx", FormatoReporte.XLSX,
                        xlsx));

        mockMvc.perform(get("/api/reportes/certificados")
                        .param("formato", "PDF")
                        .param("periodoId", "3")
                        .param("institucionId", "8")
                        .param("clubId", "66")
                        .param("tipo", "APROBACION_CURSO")
                        .param("estado", "ANULADO")
                        .param("desde", "2026-09-01")
                        .param("hasta", "2026-12-31"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition", containsString(
                        "attachment; filename=\"certificados_2026-2027_eloy-alfaro_club-66_20261202-1130.pdf\"")))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(pdf));

        mockMvc.perform(get("/api/reportes/certificados").param("formato", "XLSX"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(FormatoReporte.TIPO_XLSX))
                .andExpect(header().string("Content-Disposition",
                        containsString("attachment; filename=\"certificados_2026-2027_todas_20261202-1130.xlsx\"")))
                .andExpect(content().bytes(xlsx));
    }

    @Test
    void certificadosConFormatoTipoOEstadoInvalidoRespondeSolicitudIncorrecta() throws Exception {
        mockMvc.perform(get("/api/reportes/certificados").param("formato", "DOCX"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(containsString("formato")));
        mockMvc.perform(get("/api/reportes/certificados"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("formato")));
        mockMvc.perform(get("/api/reportes/certificados").param("formato", "PDF").param("tipo", "OTRO"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(containsString("tipo")));
        mockMvc.perform(get("/api/reportes/certificados").param("formato", "XLSX").param("estado", "BORRADO"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(containsString("estado")));
        verifyNoInteractions(certificados);
    }

    @Test
    void certificadosFueraDeAlcanceRespondeProhibido() throws Exception {
        when(certificados.generar(eq(FormatoReporte.PDF), any(), eq(2L), any(), any(), any(), any(), any(), any()))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "No tiene permisos sobre esta institución."));

        mockMvc.perform(get("/api/reportes/certificados").param("formato", "PDF").param("institucionId", "2"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("No tiene permisos sobre esta institución."));
    }
}
