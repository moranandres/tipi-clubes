package ec.edu.ups.tipi.instituciones;

import ec.edu.ups.tipi.almacenamiento.DocumentoDescarga;
import ec.edu.ups.tipi.common.Respuestas;
import ec.edu.ups.tipi.instituciones.dto.DocumentoAdhesionRequest;
import ec.edu.ups.tipi.instituciones.dto.DocumentoAdhesionResponse;
import ec.edu.ups.tipi.instituciones.dto.RetiroDocumentoAdhesionRequest;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

@Tag(name = "Instituciones", description = "Instituciones educativas adheridas, contacto y responsable institucional")
@RestController
@RequestMapping("/api/instituciones/{id}/documentos-adhesion")
@RequiredArgsConstructor
public class DocumentoAdhesionController {

    private final DocumentoAdhesionService service;

    @Operation(summary = "Documentos que respaldan la adhesión de una institución")
    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','COORDINADOR','CONSULTA','RESP_INSTITUCIONAL')")
    public ResponseEntity<List<DocumentoAdhesionResponse>> listar(@PathVariable Long id,
                                                                  @AuthenticationPrincipal UsuarioPrincipal usuario) {
        return ResponseEntity.ok(service.listar(id, usuario));
    }

    @Operation(summary = "Adjunta un documento que respalda la adhesión de una institución")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<DocumentoAdhesionResponse> registrar(
            @PathVariable Long id,
            @Valid @ModelAttribute DocumentoAdhesionRequest request,
            @RequestParam(value = "archivo", required = false) MultipartFile archivo,
            @AuthenticationPrincipal UsuarioPrincipal usuario) {
        DocumentoAdhesionResponse creado = service.registrar(id, request, archivo, usuario);
        return Respuestas.creado(creado.id(), creado);
    }

    @Operation(summary = "Descarga el archivo de un documento de respaldo de la adhesión")
    @ApiResponse(responseCode = "200", description = "Archivo del documento",
            content = @Content(mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
                    schema = @Schema(type = "string", format = "binary")))
    @GetMapping("/{documentoId}/archivo")
    @PreAuthorize("hasAnyRole('ADMIN','RESP_INSTITUCIONAL')")
    public ResponseEntity<Resource> descargar(@PathVariable Long id, @PathVariable Long documentoId,
                                              @AuthenticationPrincipal UsuarioPrincipal usuario) {
        DocumentoDescarga archivo = service.descargar(id, documentoId, usuario);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(archivo.tipoMime()))
                .contentLength(archivo.tamano())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(archivo.nombre(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .cacheControl(CacheControl.noStore())
                .body(archivo.recurso());
    }

    @Operation(summary = "Retira un documento de respaldo de la adhesión indicando el motivo")
    @PostMapping("/{documentoId}/retiro")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<DocumentoAdhesionResponse> retirar(@PathVariable Long id, @PathVariable Long documentoId,
                                                             @Valid @RequestBody RetiroDocumentoAdhesionRequest request,
                                                             @AuthenticationPrincipal UsuarioPrincipal usuario) {
        return ResponseEntity.ok(service.retirar(id, documentoId, request, usuario));
    }
}
