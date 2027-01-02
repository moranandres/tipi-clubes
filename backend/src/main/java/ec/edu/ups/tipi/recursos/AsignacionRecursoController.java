package ec.edu.ups.tipi.recursos;

import ec.edu.ups.tipi.common.PaginaResponse;
import ec.edu.ups.tipi.common.Respuestas;
import ec.edu.ups.tipi.recursos.dto.AsignacionRecursoRequest;
import ec.edu.ups.tipi.recursos.dto.AsignacionRecursoResponse;
import ec.edu.ups.tipi.recursos.dto.DevolucionRecursoRequest;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Asignaciones de recursos",
        description = "Entrega de recursos tecnológicos a instituciones y clubes, y su devolución")
@RestController
@RequestMapping("/api/asignaciones-recursos")
@RequiredArgsConstructor
public class AsignacionRecursoController {

    private static final String LECTURA =
            "hasAnyRole('ADMIN','COORDINADOR','CONSULTA','RESP_INSTITUCIONAL','DOCENTE')";
    private static final String GESTION = "hasRole('ADMIN')";

    private final AsignacionRecursoService service;

    @Operation(summary = "Asignaciones de recursos del alcance del usuario, paginadas")
    @GetMapping
    @PreAuthorize(LECTURA)
    public ResponseEntity<PaginaResponse<AsignacionRecursoResponse>> listar(
            @RequestParam(required = false) Long recursoId,
            @RequestParam(required = false) Long institucionId,
            @RequestParam(required = false) Long clubId,
            @RequestParam(required = false) TipoRecurso tipo,
            @Parameter(description = "true: solo vigentes; false: solo devueltas; si se omite, todas")
            @RequestParam(required = false) Boolean vigentes,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "10") int tamano,
            @AuthenticationPrincipal UsuarioPrincipal usuario) {
        return ResponseEntity.ok(service.listar(recursoId, institucionId, clubId, tipo, vigentes, pagina, tamano,
                usuario));
    }

    @Operation(summary = "Asigna unidades de un recurso a una institución o a uno de sus clubes")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(GESTION)
    public ResponseEntity<AsignacionRecursoResponse> asignar(@Valid @RequestBody AsignacionRecursoRequest request,
                                                             @AuthenticationPrincipal UsuarioPrincipal usuario) {
        AsignacionRecursoResponse creada = service.asignar(request, usuario);
        return Respuestas.creado(creada.id(), creada);
    }

    @Operation(summary = "Registra la devolución de todas las unidades de una asignación")
    @PatchMapping("/{id}/devolucion")
    @PreAuthorize(GESTION)
    public ResponseEntity<AsignacionRecursoResponse> devolver(@PathVariable Long id,
                                                              @Valid @RequestBody DevolucionRecursoRequest request,
                                                              @AuthenticationPrincipal UsuarioPrincipal usuario) {
        return ResponseEntity.ok(service.devolver(id, request, usuario));
    }
}
