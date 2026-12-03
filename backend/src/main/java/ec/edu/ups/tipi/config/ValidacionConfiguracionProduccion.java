package ec.edu.ups.tipi.config;

import ec.edu.ups.tipi.respaldos.ClaveRespaldo;
import ec.edu.ups.tipi.respaldos.DirectorioRespaldos;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

@Slf4j
@Component
@Profile("prod")
public class ValidacionConfiguracionProduccion implements InitializingBean {

    static final int LONGITUD_MINIMA_SECRETO = 64;
    private static final List<String> MARCAS_DE_DESARROLLO = List.of("desarrollo", "cambiala", "changeme", "secret");

    private final String jwtSecret;
    private final String frontendBaseUrl;
    private final String origenesCors;
    private final boolean respaldosHabilitados;
    private final String claveRespaldo;
    private final String directorioRespaldos;
    private final String directorioArchivos;

    public ValidacionConfiguracionProduccion(@Value("${tipi.security.jwt-secret}") String jwtSecret,
                                             @Value("${tipi.frontend.base-url}") String frontendBaseUrl,
                                             @Value("${tipi.cors.allowed-origins}") String origenesCors,
                                             @Value("${tipi.respaldos.habilitado}") boolean respaldosHabilitados,
                                             @Value("${tipi.respaldos.clave:}") String claveRespaldo,
                                             @Value("${tipi.respaldos.directorio}") String directorioRespaldos,
                                             @Value("${tipi.storage.directorio}") String directorioArchivos) {
        this.jwtSecret = jwtSecret;
        this.frontendBaseUrl = frontendBaseUrl;
        this.origenesCors = origenesCors;
        this.respaldosHabilitados = respaldosHabilitados;
        this.claveRespaldo = claveRespaldo;
        this.directorioRespaldos = directorioRespaldos;
        this.directorioArchivos = directorioArchivos;
    }

    @Override
    public void afterPropertiesSet() {
        List<String> problemas = new ArrayList<>(problemas(jwtSecret, frontendBaseUrl, origenesCors));
        problemas.addAll(problemasDeRespaldos(respaldosHabilitados, claveRespaldo, directorioRespaldos,
                directorioArchivos));
        if (!problemas.isEmpty()) {
            throw new IllegalStateException("Configuración de producción incompleta: " + String.join(" ", problemas));
        }
        if (!frontendBaseUrl.startsWith("https://")) {
            log.warn("FRONTEND_BASE_URL no usa HTTPS ({}); los enlaces de certificados y de recuperación no irán cifrados.",
                    frontendBaseUrl);
        }
        if (!respaldosHabilitados) {
            log.warn("RESPALDO_HABILITADO=false: el servidor no generará respaldos diarios cifrados.");
        }
    }

    static List<String> problemas(String jwtSecret, String frontendBaseUrl, String origenesCors) {
        List<String> problemas = new ArrayList<>();
        String secreto = jwtSecret == null ? "" : jwtSecret;
        if (secreto.getBytes(StandardCharsets.UTF_8).length < LONGITUD_MINIMA_SECRETO) {
            problemas.add("JWT_SECRET debe tener al menos " + LONGITUD_MINIMA_SECRETO + " caracteres aleatorios.");
        }
        String minusculas = secreto.toLowerCase(Locale.ROOT);
        if (MARCAS_DE_DESARROLLO.stream().anyMatch(minusculas::contains)) {
            problemas.add("JWT_SECRET parece una clave de ejemplo; genere una aleatoria.");
        }
        if (!esUrlAbsoluta(frontendBaseUrl)) {
            problemas.add("FRONTEND_BASE_URL debe ser la URL pública de web/ (por ejemplo https://clubes.ejemplo.ec).");
        }
        List<String> origenes = Arrays.stream(origenesCors == null ? new String[0] : origenesCors.split(","))
                .map(String::trim)
                .filter(origen -> !origen.isEmpty())
                .toList();
        if (origenes.isEmpty()) {
            problemas.add("CORS_ALLOWED_ORIGINS debe indicar al menos el dominio público de web/.");
        } else if (origenes.stream().anyMatch(origen -> origen.equals("*") || !esUrlAbsoluta(origen))) {
            problemas.add("CORS_ALLOWED_ORIGINS solo admite orígenes completos separados por comas, sin comodines.");
        }
        return problemas;
    }

    static List<String> problemasDeRespaldos(boolean habilitados, String clave, String directorioRespaldos,
                                             String directorioArchivos) {
        List<String> problemas = new ArrayList<>();
        if (habilitados) {
            try {
                byte[] decodificada = ClaveRespaldo.decodificar(clave);
                if (ClaveRespaldo.pareceDeEjemplo(clave, decodificada)) {
                    problemas.add("RESPALDO_CLAVE parece una clave de ejemplo; genere 32 bytes aleatorios en Base64.");
                }
                Arrays.fill(decodificada, (byte) 0);
            } catch (IllegalArgumentException e) {
                problemas.add(e.getMessage());
            }
        }
        String conflicto = DirectorioRespaldos.conflicto(directorioRespaldos, directorioArchivos);
        if (conflicto != null) {
            problemas.add(conflicto);
        }
        return problemas;
    }

    private static boolean esUrlAbsoluta(String valor) {
        if (valor == null || valor.isBlank()) {
            return false;
        }
        try {
            URI uri = URI.create(valor.trim());
            return ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) && uri.getHost() != null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
