package ec.edu.ups.tipi.respaldos.restauracion;

import ec.edu.ups.tipi.respaldos.EjecutorPgDump;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class DestinoRestauracion {

    public static final String SUFIJO_TEMPORAL = ".restaurando";
    static final int LIMITE_LISTADO = 5;

    private DestinoRestauracion() {
    }

    public static Path normalizar(Path destino) {
        return destino.toAbsolutePath().normalize();
    }

    public static Path carpetaTemporal(Path destino) {
        Path carpeta = normalizar(destino);
        if (Files.isDirectory(carpeta, LinkOption.NOFOLLOW_LINKS)) {
            return carpeta.resolve(SUFIJO_TEMPORAL);
        }
        return carpeta.resolveSibling(carpeta.getFileName() + SUFIJO_TEMPORAL);
    }

    public static void comprobarCarpeta(Path destino) throws FalloRestauracion {
        Path carpeta = normalizar(destino);
        if (carpeta.getParent() == null) {
            throw rechazo("--archivos-destino no puede ser la raíz de un disco.");
        }
        Path temporal = carpetaTemporal(carpeta);
        if (Files.exists(temporal, LinkOption.NOFOLLOW_LINKS)) {
            throw rechazo("Existe " + temporal + ", resto de una restauración interrumpida que puede contener datos "
                    + "personales en claro. Revísela y bórrela antes de volver a restaurar.");
        }
        if (!Files.exists(carpeta, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (!Files.isDirectory(carpeta, LinkOption.NOFOLLOW_LINKS)) {
            throw rechazo(carpeta + " existe y no es una carpeta; la restauración nunca sobrescribe nada.");
        }
        try (Stream<Path> contenido = Files.list(carpeta)) {
            if (contenido.findAny().isPresent()) {
                throw rechazo("La carpeta " + carpeta + " no está vacía; la restauración nunca sobrescribe archivos. "
                        + "Indique en --archivos-destino una carpeta nueva o vacía.");
            }
        } catch (IOException e) {
            throw rechazo("No se pudo revisar la carpeta " + carpeta + ": " + e.getMessage());
        }
    }

    public static void comprobarBase(BaseDestino base, String nombre, String contrasena) throws FalloRestauracion {
        List<String> objetos;
        try {
            objetos = base.objetosDeUsuario(LIMITE_LISTADO + 1);
        } catch (SQLException e) {
            throw rechazo("No se pudo revisar la base destino «" + nombre + "»: "
                    + EjecutorPgDump.ocultarSecretos(e.getMessage(), contrasena));
        }
        if (!objetos.isEmpty()) {
            String lista = objetos.stream().limit(LIMITE_LISTADO).collect(Collectors.joining(", "));
            throw rechazo("La base destino «" + nombre + "» no está vacía (" + lista
                    + (objetos.size() > LIMITE_LISTADO ? ", …" : "") + "). La restauración solo se hace sobre una "
                    + "base nueva creada con createdb y sin el backend conectado; no se tocó nada.");
        }
    }

    private static FalloRestauracion rechazo(String mensaje) {
        return new FalloRestauracion(RestauradorRespaldo.DESTINO_RECHAZADO, mensaje);
    }
}
