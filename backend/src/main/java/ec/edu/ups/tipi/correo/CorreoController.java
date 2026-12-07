package ec.edu.ups.tipi.correo;

import ec.edu.ups.tipi.common.PaginaResponse;
import ec.edu.ups.tipi.common.ProblemaResponse;
import ec.edu.ups.tipi.correo.dto.AvisoCorreoResponse;
import ec.edu.ups.tipi.correo.dto.EstadoCorreoResponse;
import ec.edu.ups.tipi.correo.dto.PruebaCorreoResponse;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Correo", description = "Configuración SMTP, correo de prueba e historial de avisos por correo de los "
        + "respaldos")
@RestController
@RequestMapping("/api/correo")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class CorreoController {

    private final CorreoService service;

    @Operation(summary = "Configuración SMTP sin credenciales, cantidad de destinatarios de los avisos y últimos "
            + "resultados de avisos y pruebas")
    @GetMapping("/estado")
    public ResponseEntity<EstadoCorreoResponse> estado(@AuthenticationPrincipal UsuarioPrincipal usuario) {
        return ResponseEntity.ok(service.estado(usuario));
    }

    @Operation(summary = "Envía al momento un correo de prueba a la dirección del administrador que lo pide; "
            + "máximo 3 cada 10 minutos")
    @ApiResponse(responseCode = "200", description = "El servidor SMTP aceptó el correo de prueba",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = PruebaCorreoResponse.class)))
    @ApiResponse(responseCode = "429", description = "Se alcanzó el límite de pruebas para este administrador",
            content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(implementation = ProblemaResponse.class)))
    @ApiResponse(responseCode = "502", description = "El servidor SMTP rechazó el correo o no respondió",
            content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(implementation = ProblemaResponse.class)))
    @PostMapping("/prueba")
    public ResponseEntity<PruebaCorreoResponse> probar(@AuthenticationPrincipal UsuarioPrincipal usuario) {
        return ResponseEntity.ok(service.enviarPrueba(usuario));
    }

    @Operation(summary = "Historial paginado de avisos y pruebas de correo, del más reciente al más antiguo")
    @GetMapping("/avisos")
    public ResponseEntity<PaginaResponse<AvisoCorreoResponse>> avisos(
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "10") int tamano) {
        return ResponseEntity.ok(service.listar(pagina, tamano));
    }
}
