package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.certificados.EstadoCertificado;
import ec.edu.ups.tipi.certificados.TipoCertificado;
import ec.edu.ups.tipi.inscripciones.EstadoInscripcion;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.AliasFor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

@Tag(name = "Reportes", description = "Exportación de reportes a PDF y hoja de cálculo")
@RestController
@RequestMapping("/api/reportes")
@RequiredArgsConstructor
public class ReporteController {

    private static final String LECTURA =
            "hasAnyRole('ADMIN','COORDINADOR','CONSULTA','RESP_INSTITUCIONAL','DOCENTE')";

    private final ReporteSeguimientoService seguimiento;
    private final ReporteAsistenciaService asistencia;
    private final ReporteMatriculaService matricula;
    private final ReporteCertificadosService certificados;

    @Target(ElementType.METHOD)
    @Retention(RetentionPolicy.RUNTIME)
    @Documented
    @ApiResponse(responseCode = "200",
            content = {
                    @Content(mediaType = MediaType.APPLICATION_PDF_VALUE,
                            schema = @Schema(type = "string", format = "binary")),
                    @Content(mediaType = FormatoReporte.TIPO_XLSX,
                            schema = @Schema(type = "string", format = "binary"))})
    @interface RespuestaArchivo {

        @AliasFor(annotation = ApiResponse.class, attribute = "description")
        String value();
    }

    @Operation(summary = "Exporta el seguimiento de actividades del período dentro del alcance del usuario")
    @RespuestaArchivo("Reporte de seguimiento en PDF u hoja de cálculo")
    @GetMapping("/seguimiento")
    @PreAuthorize(LECTURA)
    public ResponseEntity<Resource> seguimiento(
            @Parameter(description = "Formato del archivo") @RequestParam FormatoReporte formato,
            @RequestParam(required = false) Integer periodoId,
            @RequestParam(required = false) Long institucionId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @AuthenticationPrincipal UsuarioPrincipal usuario) {
        return descarga(seguimiento.resumen(formato, periodoId, institucionId, desde, hasta, usuario));
    }

    @Operation(summary = "Exporta el seguimiento detallado de un club con sus actividades")
    @RespuestaArchivo("Reporte de seguimiento del club en PDF u hoja de cálculo")
    @GetMapping("/seguimiento/clubes/{clubId}")
    @PreAuthorize(LECTURA)
    public ResponseEntity<Resource> seguimientoClub(
            @PathVariable Long clubId,
            @Parameter(description = "Formato del archivo") @RequestParam FormatoReporte formato,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @AuthenticationPrincipal UsuarioPrincipal usuario) {
        return descarga(seguimiento.club(formato, clubId, desde, hasta, usuario));
    }

    @Operation(summary = "Exporta el consolidado de asistencia por club del período dentro del alcance del usuario")
    @RespuestaArchivo("Reporte consolidado de asistencia en PDF u hoja de cálculo")
    @GetMapping("/asistencia")
    @PreAuthorize(LECTURA)
    public ResponseEntity<Resource> asistencia(
            @Parameter(description = "Formato del archivo") @RequestParam FormatoReporte formato,
            @RequestParam(required = false) Integer periodoId,
            @RequestParam(required = false) Long institucionId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @AuthenticationPrincipal UsuarioPrincipal usuario) {
        return descarga(asistencia.resumen(formato, periodoId, institucionId, desde, hasta, usuario));
    }

    @Operation(summary = "Exporta la asistencia de un club por estudiante, con los datos que el rol puede ver")
    @RespuestaArchivo("Reporte de asistencia del club en PDF u hoja de cálculo")
    @GetMapping("/asistencia/clubes/{clubId}")
    @PreAuthorize(LECTURA)
    public ResponseEntity<Resource> asistenciaClub(
            @PathVariable Long clubId,
            @Parameter(description = "Formato del archivo") @RequestParam FormatoReporte formato,
            @RequestParam(required = false) Long cursoId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @AuthenticationPrincipal UsuarioPrincipal usuario) {
        return descarga(asistencia.club(formato, clubId, cursoId, desde, hasta, usuario));
    }

    @Operation(summary = "Exporta el consolidado de matrícula y cupos de clubes y cursos del período, sin datos de estudiantes")
    @RespuestaArchivo("Reporte consolidado de matrícula y cupos en PDF u hoja de cálculo")
    @GetMapping("/matricula")
    @PreAuthorize(LECTURA)
    public ResponseEntity<Resource> matricula(
            @Parameter(description = "Formato del archivo") @RequestParam FormatoReporte formato,
            @RequestParam(required = false) Integer periodoId,
            @RequestParam(required = false) Long institucionId,
            @AuthenticationPrincipal UsuarioPrincipal usuario) {
        return descarga(matricula.resumen(formato, periodoId, institucionId, usuario));
    }

    @Operation(summary = "Exporta la nómina de un club con sus cupos, cursos e inscritos, con los datos que el rol puede ver")
    @RespuestaArchivo("Nómina del club en PDF u hoja de cálculo")
    @GetMapping("/matricula/clubes/{clubId}")
    @PreAuthorize(LECTURA)
    public ResponseEntity<Resource> nominaClub(
            @PathVariable Long clubId,
            @Parameter(description = "Formato del archivo") @RequestParam FormatoReporte formato,
            @Parameter(description = "Estado de las inscripciones a incluir; si se omite, todas")
            @RequestParam(required = false) EstadoInscripcion estado,
            @AuthenticationPrincipal UsuarioPrincipal usuario) {
        return descarga(matricula.club(formato, clubId, estado, usuario));
    }

    @Operation(summary = "Exporta los certificados emitidos y anulados del período con totales por tipo y estado, con los datos que el rol puede ver")
    @RespuestaArchivo("Reporte de certificados en PDF u hoja de cálculo")
    @GetMapping("/certificados")
    @PreAuthorize(LECTURA)
    public ResponseEntity<Resource> certificados(
            @Parameter(description = "Formato del archivo") @RequestParam FormatoReporte formato,
            @Parameter(description = "Período; si se omite, el activo o el del club indicado")
            @RequestParam(required = false) Integer periodoId,
            @RequestParam(required = false) Long institucionId,
            @RequestParam(required = false) Long clubId,
            @RequestParam(required = false) TipoCertificado tipo,
            @RequestParam(required = false) EstadoCertificado estado,
            @Parameter(description = "Fecha de emisión inicial")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @Parameter(description = "Fecha de emisión final")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @AuthenticationPrincipal UsuarioPrincipal usuario) {
        return descarga(certificados.generar(formato, periodoId, institucionId, clubId, tipo, estado, desde, hasta,
                usuario));
    }

    private ResponseEntity<Resource> descarga(ArchivoReporte archivo) {
        return ResponseEntity.ok()
                .contentType(archivo.formato().tipo())
                .contentLength(archivo.contenido().length)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(archivo.nombre(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.noStore())
                .body(new ByteArrayResource(archivo.contenido()));
    }
}
