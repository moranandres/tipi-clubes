package ec.edu.ups.tipi.config;

import ec.edu.ups.tipi.common.ReglasValidacion;
import ec.edu.ups.tipi.correo.ConfiguracionCorreo;
import ec.edu.ups.tipi.correo.DireccionesCorreo;
import ec.edu.ups.tipi.respaldos.ClaveRespaldo;
import ec.edu.ups.tipi.respaldos.DirectorioRespaldos;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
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
    private static final List<String> SERVIDORES_DE_DESARROLLO = List.of("localhost", "127.0.0.1", "::1", "mailpit");
    static final String CLAVE_INICIAL_DE_DESARROLLO = "Cambiar#2026";
    static final String CLAVE_DE_BASE_DE_DESARROLLO = "Salesiana";

    private final String jwtSecret;
    private final String frontendBaseUrl;
    private final String origenesCors;
    private final boolean respaldosHabilitados;
    private final String claveRespaldo;
    private final String directorioRespaldos;
    private final String directorioArchivos;
    private final Correo correo;
    private final ClavesDelRepositorio claves;

    @Autowired
    public ValidacionConfiguracionProduccion(@Value("${tipi.security.jwt-secret}") String jwtSecret,
                                             @Value("${tipi.frontend.base-url}") String frontendBaseUrl,
                                             @Value("${tipi.cors.allowed-origins}") String origenesCors,
                                             @Value("${tipi.respaldos.habilitado}") boolean respaldosHabilitados,
                                             @Value("${tipi.respaldos.clave:}") String claveRespaldo,
                                             @Value("${tipi.respaldos.directorio}") String directorioRespaldos,
                                             @Value("${tipi.storage.directorio}") String directorioArchivos,
                                             @Value("${spring.mail.host:}") String servidorCorreo,
                                             @Value("${tipi.correo.remitente:}") String remitente,
                                             @Value("${spring.mail.properties.mail.smtp.auth:false}") boolean autenticacion,
                                             @Value("${spring.mail.username:}") String usuarioCorreo,
                                             @Value("${spring.mail.password:}") String contrasenaCorreo,
                                             @Value("${spring.mail.properties.mail.smtp.ssl.enable:false}") boolean ssl,
                                             @Value("${spring.mail.properties.mail.smtp.starttls.enable:false}") boolean starttls,
                                             @Value("${tipi.bootstrap.admin-password:}") String claveInicialAdmin,
                                             @Value("${spring.datasource.password:}") String claveBaseDeDatos) {
        this(jwtSecret, frontendBaseUrl, origenesCors, respaldosHabilitados, claveRespaldo, directorioRespaldos,
                directorioArchivos, new Correo(servidorCorreo, remitente, autenticacion, usuarioCorreo, contrasenaCorreo,
                        ssl, starttls), new ClavesDelRepositorio(claveInicialAdmin, claveBaseDeDatos));
    }

    ValidacionConfiguracionProduccion(String jwtSecret, String frontendBaseUrl, String origenesCors,
                                      boolean respaldosHabilitados, String claveRespaldo, String directorioRespaldos,
                                      String directorioArchivos, Correo correo) {
        this(jwtSecret, frontendBaseUrl, origenesCors, respaldosHabilitados, claveRespaldo, directorioRespaldos,
                directorioArchivos, correo, new ClavesDelRepositorio("", ""));
    }

    ValidacionConfiguracionProduccion(String jwtSecret, String frontendBaseUrl, String origenesCors,
                                      boolean respaldosHabilitados, String claveRespaldo, String directorioRespaldos,
                                      String directorioArchivos, Correo correo, ClavesDelRepositorio claves) {
        this.jwtSecret = jwtSecret;
        this.frontendBaseUrl = frontendBaseUrl;
        this.origenesCors = origenesCors;
        this.respaldosHabilitados = respaldosHabilitados;
        this.claveRespaldo = claveRespaldo;
        this.directorioRespaldos = directorioRespaldos;
        this.directorioArchivos = directorioArchivos;
        this.correo = correo;
        this.claves = claves;
    }

    @Override
    public void afterPropertiesSet() {
        List<String> problemas = new ArrayList<>(problemas(jwtSecret, frontendBaseUrl, origenesCors));
        problemas.addAll(problemasDeRespaldos(respaldosHabilitados, claveRespaldo, directorioRespaldos,
                directorioArchivos));
        problemas.addAll(problemasDeCorreo(correo));
        problemas.addAll(problemasDeClavesDelRepositorio(claves));
        if (!problemas.isEmpty()) {
            throw new IllegalStateException("Configuración de producción incompleta: " + String.join(" ", problemas));
        }
        if (!respaldosHabilitados) {
            log.warn("RESPALDO_HABILITADO=false: el servidor no generará respaldos diarios cifrados.");
        }
        if (!correo.autenticacion()) {
            log.warn("MAIL_SMTP_AUTH=false: el servidor SMTP {} debe aceptar el envío sin usuario ni contraseña.",
                    correo.servidor());
        }
    }

    static List<String> problemasDeCorreo(Correo correo) {
        List<String> problemas = new ArrayList<>();
        String servidor = correo.servidor() == null ? "" : correo.servidor().trim().toLowerCase(Locale.ROOT);
        if (servidor.isEmpty() || SERVIDORES_DE_DESARROLLO.contains(servidor)) {
            problemas.add("MAIL_HOST debe ser el servidor SMTP real (no localhost, 127.0.0.1 ni mailpit).");
        }
        String remitente = correo.remitente() == null ? "" : correo.remitente().trim();
        if (remitente.isEmpty()) {
            problemas.add("MAIL_FROM debe indicar el remitente de los correos, por ejemplo TIPI 3.0 <no-responder@su-dominio.ec>.");
        } else if (!DireccionesCorreo.esValida(remitente)) {
            problemas.add("MAIL_FROM no es una dirección de correo válida.");
        } else if (DireccionesCorreo.esDeEjemplo(remitente)) {
            problemas.add("MAIL_FROM usa un dominio de ejemplo (" + String.join(", ", DireccionesCorreo.DOMINIOS_DE_EJEMPLO)
                    + "); use una dirección del dominio real del remitente.");
        }
        if (correo.autenticacion() && (estaVacio(correo.usuario()) || estaVacio(correo.contrasena()))) {
            problemas.add("MAIL_SMTP_AUTH=true exige MAIL_USERNAME y MAIL_PASSWORD.");
        }
        if (correo.ssl() && correo.starttls()) {
            problemas.add(ConfiguracionCorreo.MENSAJE_SSL_Y_STARTTLS);
        } else if (!correo.ssl() && !correo.starttls()) {
            problemas.add("Producción exige correo cifrado: defina MAIL_STARTTLS=true (puerto 587) o MAIL_SSL=true (puerto 465).");
        }
        return problemas;
    }

    static List<String> problemasDeClavesDelRepositorio(ClavesDelRepositorio claves) {
        List<String> problemas = new ArrayList<>();
        if (CLAVE_INICIAL_DE_DESARROLLO.equals(recortar(claves.inicialAdmin()))) {
            problemas.add("ADMIN_INITIAL_PASSWORD usa la clave inicial de desarrollo publicada en el repositorio; "
                    + "defina una propia o déjela vacía si la base ya tiene usuarios.");
        } else if (!estaVacio(claves.inicialAdmin())
                && ReglasValidacion.problemaDeClave(claves.inicialAdmin()) != null) {
            problemas.add("ADMIN_INITIAL_PASSWORD no cumple la regla de contraseñas: "
                    + ReglasValidacion.problemaDeClave(claves.inicialAdmin())
                    + " Corríjala, o déjela vacía si la base ya tiene usuarios.");
        }
        if (CLAVE_DE_BASE_DE_DESARROLLO.equals(recortar(claves.baseDeDatos()))) {
            problemas.add("La contraseña de la base de datos (POSTGRES_PASSWORD o SPRING_DATASOURCE_PASSWORD) es la "
                    + "de desarrollo publicada en el repositorio; cámbiela en PostgreSQL y en el .env.");
        }
        return problemas;
    }

    private static String recortar(String valor) {
        return valor == null ? "" : valor.trim();
    }

    private static boolean estaVacio(String valor) {
        return valor == null || valor.isBlank();
    }

    static List<String> problemas(String jwtSecret, String frontendBaseUrl, String origenesCors) {
        List<String> problemas = new ArrayList<>();
        String secreto = jwtSecret == null ? "" : jwtSecret;
        if (secreto.getBytes(StandardCharsets.UTF_8).length < LONGITUD_MINIMA_SECRETO) {
            problemas.add("JWT_SECRET debe tener al menos " + LONGITUD_MINIMA_SECRETO + " bytes aleatorios ("
                    + LONGITUD_MINIMA_SECRETO + " caracteres ASCII, por ejemplo la salida de openssl rand -base64 48).");
        }
        String minusculas = secreto.toLowerCase(Locale.ROOT);
        if (MARCAS_DE_DESARROLLO.stream().anyMatch(minusculas::contains)) {
            problemas.add("JWT_SECRET parece una clave de ejemplo; genere una aleatoria.");
        }
        if (!esUrlAbsoluta(frontendBaseUrl)) {
            problemas.add("FRONTEND_BASE_URL debe ser la URL pública de web/ (por ejemplo https://clubes.ejemplo.ec).");
        } else if (!frontendBaseUrl.trim().startsWith("https://")) {
            problemas.add("FRONTEND_BASE_URL debe usar https:// en producción: arma los enlaces de recuperación y "
                    + "los códigos QR de los certificados.");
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

    record Correo(String servidor, String remitente, boolean autenticacion, String usuario, String contrasena,
                  boolean ssl, boolean starttls) {

        @Override
        public String toString() {
            return "Correo[servidor=" + servidor + ", remitente=" + remitente + ", autenticacion=" + autenticacion
                    + ", ssl=" + ssl + ", starttls=" + starttls + "]";
        }
    }

    record ClavesDelRepositorio(String inicialAdmin, String baseDeDatos) {

        @Override
        public String toString() {
            return "ClavesDelRepositorio[ocultas]";
        }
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
