package ec.edu.ups.tipi.respaldos;

import java.nio.file.Path;

public record ResultadoRespaldo(Path archivo, long tamanoBytes, String sha256, ManifiestoRespaldo manifiesto) {
}
