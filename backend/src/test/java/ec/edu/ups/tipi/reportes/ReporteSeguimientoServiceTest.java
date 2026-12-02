package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.actividades.EstadoActividad;
import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.clubes.EstadoClub;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.instituciones.InstitucionRepository;
import ec.edu.ups.tipi.security.AlcanceInstitucional;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.seguimiento.EstadoSeguimiento;
import ec.edu.ups.tipi.seguimiento.SeguimientoService;
import ec.edu.ups.tipi.seguimiento.SituacionActividad;
import ec.edu.ups.tipi.seguimiento.dto.ActividadSeguimientoResponse;
import ec.edu.ups.tipi.seguimiento.dto.ClubSeguimientoResponse;
import ec.edu.ups.tipi.seguimiento.dto.IndicadoresSeguimiento;
import ec.edu.ups.tipi.seguimiento.dto.InstitucionSeguimientoResponse;
import ec.edu.ups.tipi.seguimiento.dto.MesSeguimientoResponse;
import ec.edu.ups.tipi.seguimiento.dto.ParametrosSeguimientoResponse;
import ec.edu.ups.tipi.seguimiento.dto.ResumenSeguimientoResponse;
import ec.edu.ups.tipi.seguimiento.dto.SeguimientoClubResponse;
import ec.edu.ups.tipi.usuarios.Rol;
import ec.edu.ups.tipi.usuarios.Usuario;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReporteSeguimientoServiceTest {

    private static final String ELOY = "Unidad Educativa Fiscal \"Eloy Alfaro\"";

    private SeguimientoService seguimiento;
    private InstitucionRepository institucionRepository;
    private GeneradorPdfReporte generadorPdf;
    private GeneradorXlsxReporte generadorXlsx;
    private AuditoriaService auditoria;
    private ReporteSeguimientoService service;

    @BeforeEach
    void preparar() {
        seguimiento = mock(SeguimientoService.class);
        institucionRepository = mock(InstitucionRepository.class);
        generadorPdf = mock(GeneradorPdfReporte.class);
        generadorXlsx = mock(GeneradorXlsxReporte.class);
        auditoria = mock(AuditoriaService.class);
        service = new ReporteSeguimientoService(seguimiento, institucionRepository, new AlcanceInstitucional(),
                generadorPdf, generadorXlsx, auditoria);
        when(generadorPdf.generar(any())).thenReturn(new byte[]{1});
        when(generadorXlsx.generar(any())).thenReturn(new byte[]{2});
    }

    @Test
    void resumenGlobalArmaLasSeccionesYRegistraLaAuditoria() {
        UsuarioPrincipal admin = usuario("ADMIN", null);
        when(seguimiento.resumen(null, null, null, null, admin)).thenReturn(resumen(null));

        ArchivoReporte archivo = service.resumen(FormatoReporte.PDF, null, null, null, null, admin);

        DocumentoReporte documento = documentoPdf();
        assertThat(documento.titulo()).isEqualTo("TIPI 3.0 · Reporte de seguimiento de actividades");
        assertThat(documento.secciones()).extracting(SeccionReporte::titulo)
                .containsExactly("Totales", "Por institución", "Por club", "Por mes");
        assertThat(documento.encabezado()).contains(
                "Período: 2026-2027 Sierra",
                "Institución: Todas las instituciones",
                "Rango: 01/09/2026 – 31/10/2026",
                "Fecha de corte: 15/10/2026",
                "Umbrales vigentes: adecuado desde 80,0 %; mínimo 60,0 %; días de gracia para registrar: 3");
        assertThat(documento.encabezado()).anyMatch(l -> l.matches(
                "Generado el \\d{2}/\\d{2}/\\d{4} \\d{2}:\\d{2} \\(America/Guayaquil\\) por admin"));

        List<List<Object>> totales = documento.secciones().get(0).tabla().filas();
        assertThat(totales.get(0)).containsExactly("Total de clubes", 1L);
        assertThat(totales.get(2)).containsExactly("Clubes en riesgo", 1L);
        assertThat(totales).contains(List.of("% de cumplimiento", new Porcentaje(75.0)));
        assertThat(totales).contains(List.of("Estado del semáforo", "En riesgo"));

        List<Object> club = documento.secciones().get(2).tabla().filas().get(0);
        assertThat(club).containsExactly(ELOY, "Robótica básica", "Pérez Ana", "Activo",
                LocalDate.of(2026, 10, 10), LocalDate.of(2026, 10, 20), 10L, 6L, 1L, new Porcentaje(75.0), null,
                "En riesgo");

        List<Object> mes = documento.secciones().get(3).tabla().filas().get(0);
        assertThat(mes.get(0)).isEqualTo("Septiembre 2026");
        assertThat(mes.get(9)).isEqualTo("En riesgo");

        assertThat(archivo.formato()).isEqualTo(FormatoReporte.PDF);
        assertThat(archivo.nombre()).matches("seguimiento_2026-2027-sierra_todas_\\d{8}-\\d{4}\\.pdf");
        verify(auditoria).registrar(eq("REPORTE_EXPORTADO"), eq("REPORTE"), isNull(),
                contains("reporte=SEGUIMIENTO_RESUMEN, formato=PDF, periodoId=2, institucionId=todas"));
        verifyNoInteractions(generadorXlsx);
    }

    @Test
    void resumenDelResponsableMuestraSuInstitucionEnElEncabezadoYElArchivo() {
        UsuarioPrincipal responsable = usuario("RESP_INSTITUCIONAL", 8L);
        when(seguimiento.resumen(null, null, null, null, responsable)).thenReturn(resumen(8L));

        ArchivoReporte archivo = service.resumen(FormatoReporte.XLSX, null, null, null, null, responsable);

        ArgumentCaptor<DocumentoReporte> captor = ArgumentCaptor.forClass(DocumentoReporte.class);
        verify(generadorXlsx).generar(captor.capture());
        assertThat(captor.getValue().encabezado()).contains("Institución: " + ELOY);
        assertThat(archivo.nombre())
                .matches("seguimiento_2026-2027-sierra_unidad-educativa-fiscal-eloy-alfaro_\\d{8}-\\d{4}\\.xlsx");
        verify(auditoria).registrar(eq("REPORTE_EXPORTADO"), eq("REPORTE"), isNull(), contains("institucionId=8"));
    }

    @Test
    void resumenDelDocenteIndicaQueSonSusClubes() {
        UsuarioPrincipal docente = usuario("DOCENTE", 8L);
        when(seguimiento.resumen(null, null, null, null, docente)).thenReturn(resumen(null));

        ArchivoReporte archivo = service.resumen(FormatoReporte.PDF, null, null, null, null, docente);

        assertThat(documentoPdf().encabezado()).contains("Institución: Clubes que coordina el docente");
        assertThat(archivo.nombre()).matches("seguimiento_2026-2027-sierra_mis-clubes_\\d{8}-\\d{4}\\.pdf");
    }

    @Test
    void detalleDelClubArmaActividadesConEtiquetasYFormatos() {
        UsuarioPrincipal docente = usuario("DOCENTE", 8L);
        when(seguimiento.club(7L, null, null, docente)).thenReturn(club());

        ArchivoReporte archivo = service.club(FormatoReporte.XLSX, 7L, null, null, docente);

        ArgumentCaptor<DocumentoReporte> captor = ArgumentCaptor.forClass(DocumentoReporte.class);
        verify(generadorXlsx).generar(captor.capture());
        DocumentoReporte documento = captor.getValue();
        assertThat(documento.secciones()).extracting(SeccionReporte::titulo)
                .containsExactly("Indicadores del club", "Por mes", "Actividades");
        assertThat(documento.encabezado()).contains("Club: Robótica básica", "Institución: " + ELOY,
                "Docente: Pérez Ana", "Período: 2026-2027 Sierra");
        assertThat(documento.secciones().get(0).tabla().filas().get(0)).containsExactly("Estado del club", "Activo");

        List<List<Object>> actividades = documento.secciones().get(2).tabla().filas();
        assertThat(actividades.get(0)).containsExactly(LocalDate.of(2026, 10, 1), "08:00–10:00", "Sensores",
                "Programación I", "Pérez Ana", "Ejecutada", "Ejecutada", 0L, null, LocalDate.of(2026, 10, 2), "Sí");
        assertThat(actividades.get(1)).containsExactly(LocalDate.of(2026, 10, 12), "14:00–15:30", "Motores", null,
                "Pérez Ana", "Planificada", "Por registrar", 1L, 3L, null, null);

        assertThat(archivo.nombre()).matches("seguimiento-club_7_\\d{8}-\\d{4}\\.xlsx");
        verify(auditoria).registrar(eq("REPORTE_EXPORTADO"), eq("REPORTE"), eq(7L),
                contains("reporte=SEGUIMIENTO_CLUB, formato=XLSX, clubId=7"));
    }

    @Test
    void noRegistraAuditoriaSiElResumenEstaFueraDeAlcance() {
        UsuarioPrincipal responsable = usuario("RESP_INSTITUCIONAL", 8L);
        when(seguimiento.resumen(null, 9L, null, null, responsable))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "No tiene permisos sobre esta institución."));

        assertThatThrownBy(() -> service.resumen(FormatoReporte.PDF, null, 9L, null, null, responsable))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        verifyNoInteractions(auditoria, generadorPdf, generadorXlsx);
    }

    @Test
    void noRegistraAuditoriaSiElDocentePideUnClubAjeno() {
        UsuarioPrincipal docente = usuario("DOCENTE", 8L);
        when(seguimiento.club(9L, null, null, docente)).thenThrow(new ApiException(HttpStatus.FORBIDDEN,
                "Solo puede consultar el seguimiento de los clubes que coordina."));

        assertThatThrownBy(() -> service.club(FormatoReporte.XLSX, 9L, null, null, docente))
                .isInstanceOf(ApiException.class);
        verifyNoInteractions(auditoria, generadorPdf, generadorXlsx);
    }

    @Test
    void etiquetasYFormatosSonLegibles() {
        assertThat(ReporteSeguimientoService.etiqueta(EstadoSeguimiento.EN_RIESGO)).isEqualTo("En riesgo");
        assertThat(ReporteSeguimientoService.etiqueta(EstadoSeguimiento.CRITICO)).isEqualTo("Crítico");
        assertThat(ReporteSeguimientoService.etiqueta(EstadoSeguimiento.SIN_DATOS)).isEqualTo("Sin datos");
        assertThat(ReporteSeguimientoService.etiqueta(SituacionActividad.POR_EJECUTAR)).isEqualTo("Por ejecutar");
        assertThat(ReporteSeguimientoService.etiqueta(EstadoClub.SUSPENDIDO)).isEqualTo("Suspendido");
        assertThat(ReporteSeguimientoService.slug("2026–2027 Sierra/Costa ñandú")).isEqualTo("2026-2027-sierra-costa-nandu");
        assertThat(ReporteSeguimientoService.slug("Unidad Educativa Fiscal \"José Vicente Trujillo\" de la Zona 8 Cangrejos"))
                .isEqualTo("unidad-educativa-fiscal-jose-vicente-trujillo-de-la-zona-8");
        assertThat(FormatoValores.texto(new Porcentaje(75.0))).isEqualTo("75,0 %");
        assertThat(FormatoValores.texto(new Porcentaje(66.666))).isEqualTo("66,7 %");
        assertThat(FormatoValores.texto(LocalDate.of(2026, 9, 5))).isEqualTo("05/09/2026");
        assertThat(FormatoValores.texto(null)).isEqualTo("—");
        assertThat(FormatoValores.texto(12.5)).isEqualTo("12,5");
        assertThat(FormatoValores.texto(4L)).isEqualTo("4");
    }

    private DocumentoReporte documentoPdf() {
        ArgumentCaptor<DocumentoReporte> captor = ArgumentCaptor.forClass(DocumentoReporte.class);
        verify(generadorPdf).generar(captor.capture());
        return captor.getValue();
    }

    private ResumenSeguimientoResponse resumen(Long institucionId) {
        IndicadoresSeguimiento ind = indicadores();
        return new ResumenSeguimientoResponse(2, "2026-2027 Sierra", institucionId, LocalDate.of(2026, 9, 1),
                LocalDate.of(2026, 10, 31), LocalDate.of(2026, 10, 15), LocalDate.of(2026, 10, 11), parametros(),
                1, 0, 1, 0, 0, ind,
                List.of(new InstitucionSeguimientoResponse(8L, ELOY, 1, ind)),
                List.of(new ClubSeguimientoResponse(7L, "Robótica básica", EstadoClub.ACTIVO, 8L, ELOY, "Pérez Ana",
                        LocalDate.of(2026, 10, 10), LocalDate.of(2026, 10, 20), ind)),
                List.of(new MesSeguimientoResponse("2026-09", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30), ind),
                        new MesSeguimientoResponse("2026-10", LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31),
                                ind)));
    }

    private SeguimientoClubResponse club() {
        IndicadoresSeguimiento ind = indicadores();
        return new SeguimientoClubResponse(7L, "Robótica básica", EstadoClub.ACTIVO, 8L, ELOY, "Pérez Ana", 2,
                "2026-2027 Sierra", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 10, 31), LocalDate.of(2026, 10, 15),
                LocalDate.of(2026, 10, 11), parametros(), ind,
                List.of(new MesSeguimientoResponse("2026-10", LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31),
                        ind)),
                List.of(new ActividadSeguimientoResponse(1L, LocalDate.of(2026, 10, 1), LocalTime.of(8, 0),
                                LocalTime.of(10, 0), 120, "Sensores", 3L, "Programación I", "Pérez Ana",
                                EstadoActividad.EJECUTADA, SituacionActividad.EJECUTADA, null, null, null, 0, null,
                                LocalDate.of(2026, 10, 2), 1L, true, null),
                        new ActividadSeguimientoResponse(2L, LocalDate.of(2026, 10, 12), LocalTime.of(14, 0),
                                LocalTime.of(15, 30), 90, "Motores", null, null, "Pérez Ana",
                                EstadoActividad.PLANIFICADA, SituacionActividad.POR_REGISTRAR,
                                LocalDate.of(2026, 10, 5), LocalTime.of(14, 0), LocalTime.of(15, 30), 1, 3L, null,
                                null, null, null)));
    }

    private IndicadoresSeguimiento indicadores() {
        return new IndicadoresSeguimiento(10, 1, 9, 6, 3, 1, 1, 1, 8, 2, 5, 5, 20.0, 12.5, 66.7, 75.0, 62.5, 22.2,
                83.3, null, EstadoSeguimiento.EN_RIESGO);
    }

    private ParametrosSeguimientoResponse parametros() {
        return new ParametrosSeguimientoResponse(3, 80.0, 60.0, "Administrador", null);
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
