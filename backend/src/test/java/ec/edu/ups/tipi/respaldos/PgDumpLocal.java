package ec.edu.ups.tipi.respaldos;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

final class PgDumpLocal {

    private PgDumpLocal() {
    }

    static String buscar() {
        String configurado = System.getenv("RESPALDO_PG_DUMP");
        if (configurado != null && !configurado.isBlank() && Files.isRegularFile(Path.of(configurado))) {
            return configurado;
        }
        String ruta = System.getenv("PATH");
        if (ruta != null) {
            for (String carpeta : ruta.split(File.pathSeparator)) {
                for (String nombre : List.of("pg_dump", "pg_dump.exe")) {
                    try {
                        Path candidato = Path.of(carpeta, nombre);
                        if (Files.isRegularFile(candidato)) {
                            return candidato.toString();
                        }
                    } catch (RuntimeException e) {
                        continue;
                    }
                }
            }
        }
        for (Path raiz : List.of(Path.of("C:/Program Files/PostgreSQL"), Path.of("/usr/lib/postgresql"))) {
            String encontrado = masReciente(raiz);
            if (encontrado != null) {
                return encontrado;
            }
        }
        return null;
    }

    private static String masReciente(Path raiz) {
        if (!Files.isDirectory(raiz)) {
            return null;
        }
        try (Stream<Path> versiones = Files.list(raiz)) {
            return versiones
                    .filter(version -> version.getFileName().toString().matches("\\d+"))
                    .sorted(Comparator.comparingInt((Path version) ->
                            Integer.parseInt(version.getFileName().toString())).reversed())
                    .flatMap(version -> Stream.of(version.resolve("bin/pg_dump.exe"), version.resolve("bin/pg_dump")))
                    .filter(Files::isRegularFile)
                    .map(Path::toString)
                    .findFirst()
                    .orElse(null);
        } catch (IOException e) {
            return null;
        }
    }
}
