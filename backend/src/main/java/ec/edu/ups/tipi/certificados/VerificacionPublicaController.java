package ec.edu.ups.tipi.certificados;

import ec.edu.ups.tipi.certificados.dto.VerificacionPublicaResponse;
import ec.edu.ups.tipi.common.ProblemaResponse;
import ec.edu.ups.tipi.security.LimitePorIp;
import ec.edu.ups.tipi.security.LimitesPorIpConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Verificación pública de certificados", description = "Consulta de la validez de un certificado sin iniciar sesión")
@RestController
@RequestMapping("/api/publico/certificados")
public class VerificacionPublicaController {

    private final CertificadoService service;
    private final LimitePorIp limiteDeConsultasPorIp;

    public VerificacionPublicaController(CertificadoService service,
                                         @Qualifier(LimitesPorIpConfig.VERIFICACION_PUBLICA)
                                         LimitePorIp limiteDeConsultasPorIp) {
        this.service = service;
        this.limiteDeConsultasPorIp = limiteDeConsultasPorIp;
    }

    @Operation(summary = "Verifica la validez de un certificado por su código, sin iniciar sesión")
    @ApiResponse(responseCode = "200", description = "Estado del certificado",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = VerificacionPublicaResponse.class)))
    @ApiResponse(responseCode = "429", description = "Demasiadas consultas desde la misma IP; la cabecera Retry-After indica los segundos de espera",
            content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(implementation = ProblemaResponse.class)))
    @SecurityRequirements
    @GetMapping("/{codigo}")
    public ResponseEntity<VerificacionPublicaResponse> verificar(@PathVariable String codigo,
                                                                 HttpServletRequest peticion) {
        limiteDeConsultasPorIp.consumir(peticion.getRemoteAddr());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.verificarPublico(codigo));
    }
}
