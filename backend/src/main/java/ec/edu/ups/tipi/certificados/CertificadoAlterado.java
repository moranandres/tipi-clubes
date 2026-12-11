package ec.edu.ups.tipi.certificados;

import java.time.Instant;

public record CertificadoAlterado(Long certificadoId, String identificadorUsuario, long tamanoRegistrado,
                                  long tamanoLeido, Instant momento) {
}
