package ec.edu.ups.tipi.respaldos;

import ec.edu.ups.tipi.common.PaginaResponse;
import ec.edu.ups.tipi.common.Respuestas;
import ec.edu.ups.tipi.respaldos.dto.EstadoRespaldosResponse;
import ec.edu.ups.tipi.respaldos.dto.RespaldoResponse;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

@Tag(name = "Respaldos", description = "Respaldos diarios cifrados de la base de datos y de los archivos del sistema")
@RestController
@RequestMapping("/api/respaldos")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class RespaldoController {

    private final RespaldoService service;

    @Operation(summary = "Estado de los respaldos: programación, próxima ejecución, retención, último completado, "
            + "último fallido y respaldo en curso")
    @GetMapping("/estado")
    public ResponseEntity<EstadoRespaldosResponse> estado() {
        return ResponseEntity.ok(service.estado());
    }

    @Operation(summary = "Lista paginada de respaldos, del más reciente al más antiguo")
    @GetMapping
    public ResponseEntity<PaginaResponse<RespaldoResponse>> listar(
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "20") int tamano) {
        return ResponseEntity.ok(service.listar(pagina, tamano));
    }

    @Operation(summary = "Detalle de un respaldo")
    @GetMapping("/{id}")
    public ResponseEntity<RespaldoResponse> obtener(@PathVariable Long id) {
        return ResponseEntity.ok(service.obtener(id));
    }

    @Operation(summary = "Lanza un respaldo manual en segundo plano; el archivo cifrado nunca se entrega por la API")
    @ApiResponse(responseCode = "202", description = "Respaldo iniciado; consulte su avance en la URL de Location",
            headers = @Header(name = "Location", description = "URL del respaldo iniciado",
                    schema = @Schema(type = "string", format = "uri")),
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = RespaldoResponse.class)))
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PostMapping
    public ResponseEntity<RespaldoResponse> solicitar(@AuthenticationPrincipal UsuarioPrincipal usuario) {
        RespaldoResponse respaldo = service.solicitar(usuario);
        return Respuestas.aceptado(respaldo.id(), respaldo);
    }

    @Operation(summary = "Verifica en segundo plano la integridad de un respaldo COMPLETADO: lo descifra completo, "
            + "lo compara con su manifiesto y con el SHA-256 registrado, sin escribir nada en el disco")
    @ApiResponse(responseCode = "202", description = "Verificación iniciada; consulte el resultado en la URL de Location",
            headers = @Header(name = "Location", description = "URL del respaldo que se verifica",
                    schema = @Schema(type = "string", format = "uri")),
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = RespaldoResponse.class)))
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PostMapping("/{id}/verificacion")
    public ResponseEntity<RespaldoResponse> verificar(@PathVariable Long id,
                                                      @AuthenticationPrincipal UsuarioPrincipal usuario) {
        RespaldoResponse respaldo = service.solicitarVerificacion(id, usuario);
        URI ubicacion = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/respaldos/{id}")
                .buildAndExpand(respaldo.id())
                .toUri();
        return ResponseEntity.accepted().location(ubicacion).body(respaldo);
    }
}
