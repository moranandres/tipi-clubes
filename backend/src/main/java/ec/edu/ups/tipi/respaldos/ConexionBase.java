package ec.edu.ups.tipi.respaldos;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

public record ConexionBase(String host, int puerto, String base) {

    private static final String PREFIJO = "jdbc:postgresql://";
    private static final int PUERTO_POR_DEFECTO = 5432;

    public static ConexionBase desdeUrlJdbc(String url) {
        if (url == null || !url.startsWith(PREFIJO)) {
            throw new IllegalArgumentException("SPRING_DATASOURCE_URL debe tener la forma "
                    + "jdbc:postgresql://servidor:puerto/base para poder ejecutar pg_dump.");
        }
        String resto = url.substring(PREFIJO.length());
        int barra = resto.indexOf('/');
        if (barra <= 0) {
            throw new IllegalArgumentException("SPRING_DATASOURCE_URL no indica el servidor y la base de datos.");
        }
        String servidor = resto.substring(0, barra);
        String base = URLDecoder.decode(resto.substring(barra + 1).split("[?;]", 2)[0], StandardCharsets.UTF_8);
        if (servidor.contains(",")) {
            throw new IllegalArgumentException("pg_dump no admite varios servidores; use uno solo en SPRING_DATASOURCE_URL.");
        }
        String host;
        String puerto = null;
        if (servidor.startsWith("[")) {
            int cierre = servidor.indexOf(']');
            if (cierre < 0) {
                throw new IllegalArgumentException("La dirección IPv6 de SPRING_DATASOURCE_URL no está cerrada con ].");
            }
            host = servidor.substring(1, cierre);
            String sufijo = servidor.substring(cierre + 1);
            if (sufijo.startsWith(":")) {
                puerto = sufijo.substring(1);
            } else if (!sufijo.isEmpty()) {
                throw new IllegalArgumentException("El servidor de SPRING_DATASOURCE_URL no es válido.");
            }
        } else {
            int dosPuntos = servidor.lastIndexOf(':');
            host = dosPuntos >= 0 ? servidor.substring(0, dosPuntos) : servidor;
            puerto = dosPuntos >= 0 ? servidor.substring(dosPuntos + 1) : null;
        }
        if (host.isBlank()) {
            throw new IllegalArgumentException("SPRING_DATASOURCE_URL no indica el servidor de la base de datos.");
        }
        if (base.isBlank()) {
            throw new IllegalArgumentException("SPRING_DATASOURCE_URL no indica el nombre de la base de datos.");
        }
        return new ConexionBase(host, puerto(puerto), base);
    }

    private static int puerto(String texto) {
        if (texto == null || texto.isEmpty()) {
            return PUERTO_POR_DEFECTO;
        }
        try {
            int valor = Integer.parseInt(texto);
            if (valor < 1 || valor > 65535) {
                throw new NumberFormatException();
            }
            return valor;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("El puerto de SPRING_DATASOURCE_URL no es válido.");
        }
    }
}
