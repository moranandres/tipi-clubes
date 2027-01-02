package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.evidencias.EstadoEvidencia;
import ec.edu.ups.tipi.evidencias.TipoEvidencia;
import ec.edu.ups.tipi.inscripciones.EstadoInscripcion;
import ec.edu.ups.tipi.instituciones.EstadoAdhesion;
import ec.edu.ups.tipi.recursos.EstadoRecurso;
import ec.edu.ups.tipi.recursos.TipoRecurso;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

import static ec.edu.ups.tipi.reportes.DescargaReporte.LECTURA;

@Tag(name = "Reportes", description = "Exportación de reportes a PDF y hoja de cálculo")
@RestController
@RequestMapping("/api/reportes")
@RequiredArgsConstructor
public class ReporteConsolidadoController {

    private final ReporteInstitucionesService instituciones;
    private final ReporteParticipantesService participantes;
    private final ReporteEvidenciasService evidencias;
    private final ReporteResultadosService resultados;
    private final ReporteConsolidadoService consolidado;
    private final ReporteRecursosService recursos;

    @Operation(summary = "Exporta las instituciones del alcance del usuario con su estado de adhesión actual")
    @RespuestaArchivo("Reporte de instituciones adheridas en PDF u hoja de cálculo")
    @GetMapping("/instituciones")
    @PreAuthorize(LECTURA)
    public ResponseEntity<Resource> instituciones(
            @Parameter(description = "Formato del archivo") @RequestParam FormatoReporte formato,
            @RequestParam(required = false) Long institucionId,
            @Parameter(description = "Estado de adhesión; si se omite, todos")
            @RequestParam(required = false) EstadoAdhesion estado,
            @AuthenticationPrincipal UsuarioPrincipal usuario) {
        return DescargaReporte.de(instituciones.generar(formato, institucionId, estado, usuario));
    }

    @Operation(summary = "Exporta las cantidades de participantes por nivel educativo, institución y club, sin datos de estudiantes")
    @RespuestaArchivo("Reporte de participantes en PDF u hoja de cálculo")
    @GetMapping("/participantes")
    @PreAuthorize(LECTURA)
    public ResponseEntity<Resource> participantes(
            @Parameter(description = "Formato del archivo") @RequestParam FormatoReporte formato,
            @Parameter(description = "Período; si se omite, el activo o el del club indicado")
            @RequestParam(required = false) Integer periodoId,
            @RequestParam(required = false) Long institucionId,
            @RequestParam(required = false) Long clubId,
            @Parameter(description = "Estado de las inscripciones a contar; si se omite, todos")
            @RequestParam(required = false) EstadoInscripcion estado,
            @AuthenticationPrincipal UsuarioPrincipal usuario) {
        return DescargaReporte.de(participantes.generar(formato, periodoId, institucionId, clubId, estado, usuario));
    }

    @Operation(summary = "Exporta las evidencias del período con totales por tipo, institución y club, con los datos que el rol puede ver")
    @RespuestaArchivo("Reporte de evidencias en PDF u hoja de cálculo")
    @GetMapping("/evidencias")
    @PreAuthorize(LECTURA)
    public ResponseEntity<Resource> evidencias(
            @Parameter(description = "Formato del archivo") @RequestParam FormatoReporte formato,
            @Parameter(description = "Período; si se omite, el activo o el del club indicado")
            @RequestParam(required = false) Integer periodoId,
            @RequestParam(required = false) Long institucionId,
            @RequestParam(required = false) Long clubId,
            @RequestParam(required = false) TipoEvidencia tipo,
            @Parameter(description = "Estado de las evidencias; si se omite, solo las activas")
            @RequestParam(required = false) EstadoEvidencia estado,
            @Parameter(description = "Fecha inicial de la evidencia")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @Parameter(description = "Fecha final de la evidencia")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @AuthenticationPrincipal UsuarioPrincipal usuario) {
        return DescargaReporte.de(evidencias.generar(formato, periodoId, institucionId, clubId, tipo, estado, desde,
                hasta, usuario));
    }

    @Operation(summary = "Exporta los resultados educativos del período: competencias, proyectos y avances, sin datos de estudiantes")
    @RespuestaArchivo("Reporte de resultados educativos en PDF u hoja de cálculo")
    @GetMapping("/resultados")
    @PreAuthorize(LECTURA)
    public ResponseEntity<Resource> resultados(
            @Parameter(description = "Formato del archivo") @RequestParam FormatoReporte formato,
            @Parameter(description = "Período; si se omite, el activo o el del club indicado")
            @RequestParam(required = false) Integer periodoId,
            @RequestParam(required = false) Long institucionId,
            @RequestParam(required = false) Long clubId,
            @AuthenticationPrincipal UsuarioPrincipal usuario) {
        return DescargaReporte.de(resultados.generar(formato, periodoId, institucionId, clubId, usuario));
    }

    @Operation(summary = "Exporta el informe consolidado TIPI 3.0 del período con los indicadores generales y su forma de cálculo")
    @RespuestaArchivo("Informe consolidado en PDF u hoja de cálculo")
    @GetMapping("/consolidado")
    @PreAuthorize(LECTURA)
    public ResponseEntity<Resource> consolidado(
            @Parameter(description = "Formato del archivo") @RequestParam FormatoReporte formato,
            @Parameter(description = "Período; si se omite, el activo")
            @RequestParam(required = false) Integer periodoId,
            @RequestParam(required = false) Long institucionId,
            @AuthenticationPrincipal UsuarioPrincipal usuario) {
        return DescargaReporte.de(consolidado.generar(formato, periodoId, institucionId, usuario));
    }

    @Operation(summary = "Exporta la situación actual de los recursos tecnológicos: inventario, asignaciones y devoluciones, con los datos que el rol puede ver")
    @RespuestaArchivo("Reporte de recursos tecnológicos en PDF u hoja de cálculo")
    @GetMapping("/recursos")
    @PreAuthorize(LECTURA)
    public ResponseEntity<Resource> recursos(
            @Parameter(description = "Formato del archivo") @RequestParam FormatoReporte formato,
            @RequestParam(required = false) Long institucionId,
            @RequestParam(required = false) Long clubId,
            @Parameter(description = "Tipo de recurso; si se omite, todos")
            @RequestParam(required = false) TipoRecurso tipo,
            @Parameter(description = "Estado del recurso; si se omite, todos")
            @RequestParam(required = false) EstadoRecurso estado,
            @AuthenticationPrincipal UsuarioPrincipal usuario) {
        return DescargaReporte.de(recursos.generar(formato, institucionId, clubId, tipo, estado, usuario));
    }
}
