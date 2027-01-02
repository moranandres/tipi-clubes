package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.common.GlobalExceptionHandler;
import ec.edu.ups.tipi.evidencias.EstadoEvidencia;
import ec.edu.ups.tipi.evidencias.TipoEvidencia;
import ec.edu.ups.tipi.inscripciones.EstadoInscripcion;
import ec.edu.ups.tipi.instituciones.EstadoAdhesion;
import ec.edu.ups.tipi.recursos.EstadoRecurso;
import ec.edu.ups.tipi.recursos.TipoRecurso;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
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

class ReporteConsolidadoControllerTest {

    private static final byte[] PDF = "%PDF-1.7".getBytes();
    private static final byte[] XLSX = {80, 75, 3, 4};

    private ReporteInstitucionesService instituciones;
    private ReporteParticipantesService participantes;
    private ReporteEvidenciasService evidencias;
    private ReporteResultadosService resultados;
    private ReporteConsolidadoService consolidado;
    private ReporteRecursosService recursos;
    private MockMvc mockMvc;

    @BeforeEach
    void preparar() {
        instituciones = mock(ReporteInstitucionesService.class);
        participantes = mock(ReporteParticipantesService.class);
        evidencias = mock(ReporteEvidenciasService.class);
        resultados = mock(ReporteResultadosService.class);
        consolidado = mock(ReporteConsolidadoService.class);
        recursos = mock(ReporteRecursosService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new ReporteConsolidadoController(instituciones, participantes,
                        evidencias, resultados, consolidado, recursos))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
    }

    @Test
    void cadaReporteRecibeSusFiltrosYSeDescargaComoAdjunto() throws Exception {
        when(instituciones.generar(eq(FormatoReporte.PDF), eq(8L), eq(EstadoAdhesion.ADHERIDA), any()))
                .thenReturn(pdf("instituciones"));
        when(participantes.generar(eq(FormatoReporte.PDF), eq(3), eq(8L), eq(66L), eq(EstadoInscripcion.ACTIVA),
                any())).thenReturn(pdf("participantes"));
        when(evidencias.generar(eq(FormatoReporte.PDF), eq(3), eq(8L), eq(66L), eq(TipoEvidencia.ENLACE),
                eq(EstadoEvidencia.RETIRADA), eq(LocalDate.of(2026, 10, 1)), eq(LocalDate.of(2026, 10, 31)), any()))
                .thenReturn(pdf("evidencias"));
        when(resultados.generar(eq(FormatoReporte.PDF), eq(3), eq(8L), eq(66L), any()))
                .thenReturn(pdf("resultados"));
        when(consolidado.generar(eq(FormatoReporte.PDF), eq(3), eq(8L), any())).thenReturn(pdf("consolidado"));
        when(recursos.generar(eq(FormatoReporte.PDF), eq(8L), eq(66L), eq(TipoRecurso.KIT_ROBOTICA),
                eq(EstadoRecurso.EN_MANTENIMIENTO), any())).thenReturn(pdf("recursos"));

        descargado("instituciones", "&institucionId=8&estado=ADHERIDA");
        descargado("participantes", "&periodoId=3&institucionId=8&clubId=66&estado=ACTIVA");
        descargado("evidencias", "&periodoId=3&institucionId=8&clubId=66&tipo=ENLACE&estado=RETIRADA"
                + "&desde=2026-10-01&hasta=2026-10-31");
        descargado("resultados", "&periodoId=3&institucionId=8&clubId=66");
        descargado("consolidado", "&periodoId=3&institucionId=8");
        descargado("recursos", "&institucionId=8&clubId=66&tipo=KIT_ROBOTICA&estado=EN_MANTENIMIENTO");
    }

    @Test
    void sinFiltrosLlegaTodoVacioYElXlsxTieneSuTipo() throws Exception {
        when(evidencias.generar(eq(FormatoReporte.XLSX), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(),
                isNull(), any())).thenReturn(new ArchivoReporte("evidencias.xlsx", FormatoReporte.XLSX, XLSX));

        mockMvc.perform(get("/api/reportes/evidencias").param("formato", "XLSX"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(FormatoReporte.TIPO_XLSX))
                .andExpect(content().bytes(XLSX));
    }

    @ParameterizedTest
    @ValueSource(strings = {"instituciones", "participantes", "evidencias", "resultados", "consolidado", "recursos"})
    void sinFormatoOConUnFormatoDesconocidoNoGeneraNada(String reporte) throws Exception {
        mockMvc.perform(get("/api/reportes/" + reporte)).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/reportes/" + reporte).param("formato", "DOCX")).andExpect(status().isBadRequest());
        verifyNoInteractions(instituciones, participantes, evidencias, resultados, consolidado, recursos);
    }

    @Test
    void unEstadoDesconocidoSeRechazaYElAlcanceRespondeProhibido() throws Exception {
        when(consolidado.generar(any(), any(), eq(2L), any()))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "No tiene permisos sobre esta institución."));

        mockMvc.perform(get("/api/reportes/participantes?formato=PDF&estado=BORRADA"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/reportes/consolidado?formato=PDF&institucionId=2"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("No tiene permisos sobre esta institución."));
    }

    private void descargado(String reporte, String filtros) throws Exception {
        ResultActions respuesta = mockMvc.perform(get("/api/reportes/" + reporte + "?formato=PDF" + filtros));
        respuesta.andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition",
                        containsString("attachment; filename=\"" + reporte + ".pdf\"")))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(PDF));
    }

    private static ArchivoReporte pdf(String nombre) {
        return new ArchivoReporte(nombre + ".pdf", FormatoReporte.PDF, PDF);
    }
}
