package ec.edu.ups.tipi.respaldos;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Component
public class EjecutorPgDump {

    private static final Pattern VERSION_POSTGRESQL = Pattern.compile("\\(PostgreSQL\\)\\s+(\\d+)");
    private static final Pattern PRIMER_NUMERO = Pattern.compile("(\\d+)");
    public static final Set<String> VARIABLES_QUE_REDIRIGEN = Set.of("PGHOST", "PGHOSTADDR", "PGPORT", "PGDATABASE",
            "PGUSER", "PGPASSWORD", "PGPASSFILE", "PGSERVICE", "PGSERVICEFILE", "PGOPTIONS");
    private static final Duration TIEMPO_VERSION = Duration.ofSeconds(30);
    private static final int MAXIMO_ERRORES = 64 * 1024;
    private static final int MAXIMO_MENSAJE = 220;

    private final String ejecutable;
    private final String url;
    private final String usuario;
    private final String contrasena;
    private final Duration tiempoMaximo;

    @Autowired
    public EjecutorPgDump(RespaldoPropiedades propiedades,
                          @Value("${spring.datasource.url}") String url,
                          @Value("${spring.datasource.username:}") String usuario,
                          @Value("${spring.datasource.password:}") String contrasena) {
        this(propiedades.pgDump(), url, usuario, contrasena, propiedades.tiempoMaximo());
    }

    public EjecutorPgDump(String ejecutable, String url, String usuario, String contrasena, Duration tiempoMaximo) {
        this.ejecutable = ejecutable;
        this.url = url;
        this.usuario = usuario;
        this.contrasena = contrasena == null ? "" : contrasena;
        this.tiempoMaximo = tiempoMaximo;
    }

    public List<String> argumentos() {
        return argumentos(ejecutable, ConexionBase.desdeUrlJdbc(url), usuario);
    }

    static List<String> argumentos(String ejecutable, ConexionBase conexion, String usuario) {
        if (usuario == null || usuario.isBlank()) {
            throw new IllegalArgumentException("SPRING_DATASOURCE_USERNAME es obligatorio para ejecutar pg_dump.");
        }
        return List.of(ejecutable,
                "--format=custom",
                "--no-owner",
                "--no-privileges",
                "--no-password",
                "--host=" + conexion.host(),
                "--port=" + conexion.puerto(),
                "--username=" + usuario,
                "--dbname=" + conexion.base());
    }

    public String version() {
        Process proceso = iniciar(List.of(ejecutable, "--version"));
        try {
            proceso.getOutputStream().close();
            LectorFlujo errores = LectorFlujo.iniciar(proceso.getErrorStream(), "respaldo-pg-dump-version");
            byte[] salida = proceso.getInputStream().readNBytes(4096);
            if (!proceso.waitFor(TIEMPO_VERSION.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new ErrorRespaldo("pg_dump --version no respondió en " + TIEMPO_VERSION.toSeconds() + " segundos.");
            }
            errores.esperar();
            String texto = new String(salida, StandardCharsets.UTF_8).trim();
            if (proceso.exitValue() != 0 || texto.isEmpty()) {
                throw new ErrorRespaldo("pg_dump --version falló: " + resumen(errores.texto()));
            }
            return texto.lines().findFirst().orElse(texto);
        } catch (IOException e) {
            throw new ErrorRespaldo("No se pudo leer la versión de pg_dump.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ErrorRespaldo("Se interrumpió la consulta de la versión de pg_dump.", e);
        } finally {
            proceso.destroyForcibly();
        }
    }

    public void volcar(OutputStream destino) throws IOException {
        Process proceso = iniciar(argumentos());
        AtomicBoolean expirado = new AtomicBoolean();
        Thread vigilante = new Thread(() -> {
            try {
                if (!proceso.waitFor(tiempoMaximo.toMillis(), TimeUnit.MILLISECONDS)) {
                    expirado.set(true);
                    proceso.destroyForcibly();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "respaldo-pg-dump-vigilante");
        vigilante.setDaemon(true);
        vigilante.start();
        boolean exito = false;
        try {
            proceso.getOutputStream().close();
            LectorFlujo errores = LectorFlujo.iniciar(proceso.getErrorStream(), "respaldo-pg-dump-errores");
            try (InputStream salida = proceso.getInputStream()) {
                salida.transferTo(destino);
            }
            int codigo = proceso.waitFor();
            errores.esperar();
            if (expirado.get()) {
                throw new ErrorRespaldo("pg_dump superó el tiempo máximo de " + tiempoMaximo.toMinutes()
                        + " minutos y se detuvo.");
            }
            if (codigo != 0) {
                throw new ErrorRespaldo("pg_dump terminó con código " + codigo + ": " + resumen(errores.texto()));
            }
            exito = true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Se interrumpió la ejecución de pg_dump.");
        } catch (IOException e) {
            if (expirado.get()) {
                throw new ErrorRespaldo("pg_dump superó el tiempo máximo de " + tiempoMaximo.toMinutes()
                        + " minutos y se detuvo.", e);
            }
            throw e;
        } finally {
            if (!exito) {
                proceso.destroyForcibly();
            }
            vigilante.interrupt();
        }
    }

    public String ocultarSecretos(String texto) {
        return ocultarSecretos(texto, contrasena);
    }

    public static String ocultarSecretos(String texto, String secreto) {
        if (texto == null) {
            return null;
        }
        return secreto != null && secreto.length() >= 3 ? texto.replace(secreto, "****") : texto;
    }

    public static void prepararEntorno(Map<String, String> entorno, String contrasena, String aplicacion) {
        entorno.keySet().removeIf(nombre -> VARIABLES_QUE_REDIRIGEN.contains(nombre.toUpperCase(Locale.ROOT)));
        entorno.put("PGPASSWORD", contrasena == null ? "" : contrasena);
        entorno.put("PGAPPNAME", aplicacion);
        entorno.put("PGCONNECT_TIMEOUT", "30");
    }

    public static int versionMayor(String texto) {
        if (texto == null) {
            throw new IllegalArgumentException("No se recibió una versión.");
        }
        Matcher postgres = VERSION_POSTGRESQL.matcher(texto);
        if (postgres.find()) {
            return Integer.parseInt(postgres.group(1));
        }
        Matcher numero = PRIMER_NUMERO.matcher(texto);
        if (numero.find()) {
            return Integer.parseInt(numero.group(1));
        }
        throw new IllegalArgumentException("No se reconoce la versión «" + texto + "».");
    }

    public static void comprobarCompatibilidad(int mayorCliente, int mayorServidor) {
        if (mayorCliente < mayorServidor) {
            throw new ErrorRespaldo("pg_dump " + mayorCliente + " es anterior al servidor PostgreSQL " + mayorServidor
                    + "; instale pg_dump " + mayorServidor + " o superior y configure RESPALDO_PG_DUMP.");
        }
    }

    private Process iniciar(List<String> comando) {
        ProcessBuilder constructor = new ProcessBuilder(comando);
        prepararEntorno(constructor.environment(), contrasena, "tipi-respaldos");
        try {
            return constructor.start();
        } catch (IOException e) {
            log.error("No se pudo iniciar pg_dump: {}", e.getMessage());
            throw new ErrorRespaldo("No se pudo ejecutar pg_dump («" + nombreEjecutable()
                    + "»); configure RESPALDO_PG_DUMP con la ruta del ejecutable.", e);
        }
    }

    private String nombreEjecutable() {
        try {
            Path nombre = Path.of(ejecutable).getFileName();
            return nombre == null ? ejecutable : nombre.toString();
        } catch (RuntimeException e) {
            return "pg_dump";
        }
    }

    private String resumen(String errores) {
        return resumirErrores(errores, contrasena);
    }

    public static String resumirErrores(String errores, String secreto) {
        String texto = ocultarSecretos(errores == null ? "" : errores, secreto);
        List<String> lineas = texto.lines().map(String::strip).filter(linea -> !linea.isEmpty()).toList();
        List<String> relevantes = lineas.stream()
                .filter(linea -> linea.toLowerCase(Locale.ROOT).contains("error")
                        || linea.toLowerCase(Locale.ROOT).contains("fatal"))
                .toList();
        String resumen = (relevantes.isEmpty() ? lineas : relevantes).stream()
                .limit(2)
                .collect(Collectors.joining(" | "));
        if (resumen.isEmpty()) {
            resumen = "sin mensaje de error";
        }
        return resumen.length() > MAXIMO_MENSAJE ? resumen.substring(0, MAXIMO_MENSAJE) + "…" : resumen;
    }

    public static final class LectorFlujo {

        private final ByteArrayOutputStream contenido = new ByteArrayOutputStream();
        private final Thread hilo;

        private LectorFlujo(InputStream origen, String nombre) {
            this.hilo = new Thread(() -> leer(origen), nombre);
            this.hilo.setDaemon(true);
        }

        public static LectorFlujo iniciar(InputStream origen, String nombre) {
            LectorFlujo lector = new LectorFlujo(origen, nombre);
            lector.hilo.start();
            return lector;
        }

        private void leer(InputStream origen) {
            byte[] bufer = new byte[4096];
            try (origen) {
                int leidos;
                while ((leidos = origen.read(bufer)) >= 0) {
                    synchronized (contenido) {
                        int espacio = MAXIMO_ERRORES - contenido.size();
                        if (espacio > 0) {
                            contenido.write(bufer, 0, Math.min(espacio, leidos));
                        }
                    }
                }
            } catch (IOException e) {
                log.debug("Se cerró la salida de errores de pg_dump: {}", e.getMessage());
            } finally {
                Arrays.fill(bufer, (byte) 0);
            }
        }

        public void esperar() throws InterruptedException {
            hilo.join(TimeUnit.SECONDS.toMillis(10));
        }

        public String texto() {
            synchronized (contenido) {
                return contenido.toString(StandardCharsets.UTF_8);
            }
        }
    }
}
