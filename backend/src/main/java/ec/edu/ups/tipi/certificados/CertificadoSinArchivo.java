package ec.edu.ups.tipi.certificados;

import java.time.Instant;

public record CertificadoSinArchivo(Long certificadoId, String identificadorUsuario, Instant momento) {
}
