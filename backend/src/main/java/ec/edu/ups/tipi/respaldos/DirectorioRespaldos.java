package ec.edu.ups.tipi.respaldos;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;

@Slf4j
@Component
public class DirectorioRespaldos {

    private final Path respaldos;
    private final Path archivos;

    public DirectorioRespaldos(RespaldoPropiedades propiedades,
                               @Value("${tipi.storage.directorio}") String directorioArchivos) throws IOException {
        this.respaldos = normalizar(propiedades.directorio());
        this.archivos = normalizar(directorioArchivos);
        String conflicto = conflicto(respaldos, archivos);
        if (conflicto != null) {
            throw new IllegalStateException(conflicto);
        }
        Files.createDirectories(respaldos);
        log.info("Directorio de respaldos en {}", respaldos);
    }

    public Path respaldos() {
        return respaldos;
    }

    public Path archivos() {
        return archivos;
    }

    public static String conflicto(String directorioRespaldos, String directorioArchivos) {
        if (directorioRespaldos == null || directorioRespaldos.isBlank()) {
            return "RESPALDO_DIR no puede estar vacío.";
        }
        if (directorioArchivos == null || directorioArchivos.isBlank()) {
            return "APP_STORAGE_DIR no puede estar vacío.";
        }
        try {
            return conflicto(normalizar(directorioRespaldos), normalizar(directorioArchivos));
        } catch (InvalidPathException e) {
            return "RESPALDO_DIR o APP_STORAGE_DIR no es una ruta válida.";
        }
    }

    static String conflicto(Path respaldos, Path archivos) {
        if (respaldos.startsWith(archivos) || archivos.startsWith(respaldos)) {
            return "RESPALDO_DIR y APP_STORAGE_DIR no pueden ser la misma carpeta ni estar una dentro de la otra: "
                    + "el respaldo se copiaría a sí mismo.";
        }
        return null;
    }

    private static Path normalizar(String ruta) {
        return Paths.get(ruta.trim()).toAbsolutePath().normalize();
    }
}
