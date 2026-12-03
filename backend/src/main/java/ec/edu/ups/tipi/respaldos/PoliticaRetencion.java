package ec.edu.ups.tipi.respaldos;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Slf4j
public final class PoliticaRetencion {

    public static final int COMPLETADOS_PROTEGIDOS = 3;

    private PoliticaRetencion() {
    }

    public record Candidato(Long id, String nombreArchivo, Instant inicio) {
    }

    public static List<Candidato> vencidos(List<Candidato> completados, Instant ahora, int retencionDias) {
        if (retencionDias < 1) {
            throw new IllegalArgumentException("La retención debe ser de al menos un día.");
        }
        Instant limite = ahora.minus(Duration.ofDays(retencionDias));
        return completados.stream()
                .sorted(Comparator.comparing(Candidato::inicio).thenComparing(Candidato::id).reversed())
                .skip(COMPLETADOS_PROTEGIDOS)
                .filter(candidato -> candidato.inicio().isBefore(limite))
                .toList();
    }

    public static List<Candidato> aplicar(Path directorio, List<Candidato> vencidos) {
        Path base = directorio.toAbsolutePath().normalize();
        List<Candidato> eliminados = new ArrayList<>();
        for (Candidato candidato : vencidos) {
            Path archivo = archivoDentro(base, candidato.nombreArchivo());
            if (archivo == null) {
                log.warn("La retención omitió el respaldo {} porque su nombre no es válido.", candidato.id());
                continue;
            }
            try {
                if (Files.isDirectory(archivo, LinkOption.NOFOLLOW_LINKS)) {
                    log.warn("La retención omitió {} porque no es un archivo.", candidato.nombreArchivo());
                    continue;
                }
                Files.deleteIfExists(archivo);
                eliminados.add(candidato);
            } catch (IOException e) {
                log.error("La retención no pudo borrar {}: {}", candidato.nombreArchivo(), e.getMessage());
            }
        }
        return eliminados;
    }

    static Path archivoDentro(Path directorio, String nombre) {
        if (nombre == null || !GeneradorRespaldo.PATRON_NOMBRE.matcher(nombre).matches()) {
            return null;
        }
        Path archivo = directorio.resolve(nombre).normalize();
        return directorio.equals(archivo.getParent()) ? archivo : null;
    }
}
