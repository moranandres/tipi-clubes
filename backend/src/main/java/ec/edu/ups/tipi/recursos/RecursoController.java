package ec.edu.ups.tipi.recursos;

import ec.edu.ups.tipi.common.PaginaResponse;
import ec.edu.ups.tipi.common.Respuestas;
import ec.edu.ups.tipi.recursos.dto.RecursoEstadoRequest;
import ec.edu.ups.tipi.recursos.dto.RecursoRequest;
import ec.edu.ups.tipi.recursos.dto.RecursoResponse;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Recursos tecnológicos", description = "Inventario de los recursos tecnológicos del proyecto")
@RestController
@RequestMapping("/api/recursos")
@RequiredArgsConstructor
public class RecursoController {

    private static final String LECTURA = "hasAnyRole('ADMIN','COORDINADOR','CONSULTA')";
    private static final String GESTION = "hasRole('ADMIN')";

    private final RecursoService service;

    @Operation(summary = "Inventario paginado de recursos con sus unidades asignadas, disponibles y no disponibles")
    @GetMapping
    @PreAuthorize(LECTURA)
    public ResponseEntity<PaginaResponse<RecursoResponse>> listar(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) TipoRecurso tipo,
            @RequestParam(required = false) EstadoRecurso estado,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "10") int tamano) {
        return ResponseEntity.ok(service.listar(q, tipo, estado, pagina, tamano));
    }

    @Operation(summary = "Detalle de un recurso")
    @GetMapping("/{id}")
    @PreAuthorize(LECTURA)
    public ResponseEntity<RecursoResponse> obtener(@PathVariable Long id) {
        return ResponseEntity.ok(service.obtener(id));
    }

    @Operation(summary = "Registra un recurso en estado operativo")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(GESTION)
    public ResponseEntity<RecursoResponse> crear(@Valid @RequestBody RecursoRequest request,
                                                 @AuthenticationPrincipal UsuarioPrincipal usuario) {
        RecursoResponse creado = service.crear(request, usuario);
        return Respuestas.creado(creado.id(), creado);
    }

    @Operation(summary = "Actualiza los datos de un recurso")
    @PutMapping("/{id}")
    @PreAuthorize(GESTION)
    public ResponseEntity<RecursoResponse> actualizar(@PathVariable Long id,
                                                      @Valid @RequestBody RecursoRequest request) {
        return ResponseEntity.ok(service.actualizar(id, request));
    }

    @Operation(summary = "Cambia el estado de un recurso; exige la novedad al pasar a mantenimiento o dar de baja")
    @PatchMapping("/{id}/estado")
    @PreAuthorize(GESTION)
    public ResponseEntity<RecursoResponse> cambiarEstado(@PathVariable Long id,
                                                         @Valid @RequestBody RecursoEstadoRequest request) {
        return ResponseEntity.ok(service.cambiarEstado(id, request));
    }
}
