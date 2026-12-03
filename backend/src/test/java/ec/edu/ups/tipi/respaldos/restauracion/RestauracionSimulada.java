package ec.edu.ups.tipi.respaldos.restauracion;

import ec.edu.ups.tipi.respaldos.ConexionBase;
import ec.edu.ups.tipi.respaldos.EjecutorPgDump;
import ec.edu.ups.tipi.respaldos.GeneradorRespaldo;
import ec.edu.ups.tipi.respaldos.MetadatosRespaldo;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

final class RestauracionSimulada {

    private static final SecureRandom AZAR = new SecureRandom();

    static final String NOMBRE = "tipi-respaldo-20261203-023000.tipibak";
    static final MetadatosRespaldo METADATOS =
            new MetadatosRespaldo("prueba", "23", "pg_dump (PostgreSQL) 16.4", "16.4");
    static final String CONTRASENA_PG = "Contrasena-De-Prueba-PG";
    static final byte[] CERTIFICADO = "%PDF-1.7 certificado".getBytes(StandardCharsets.UTF_8);
    static final byte[] EVIDENCIA = aleatorio(90_000);
    static final String RUTA_CERTIFICADO = "certificados/2026/12/certificado.pdf";
    static final String RUTA_EVIDENCIA = "evidencias/2026/11/foto.jpg";

    final byte[] clave = aleatorio(32);
    final String claveTexto = Base64.getEncoder().encodeToString(clave);
    final byte[] volcado;
    final Path respaldo;
    final PgRestoreSimulado pgRestore = new PgRestoreSimulado();
    final BaseSimulada base = new BaseSimulada();
    final Map<String, String> variables = new HashMap<>();
    final ByteArrayOutputStream salida = new ByteArrayOutputStream();
    final ByteArrayOutputStream errores = new ByteArrayOutputStream();

    RestauracionSimulada(Path temporal) throws IOException {
        Path respaldos = Files.createDirectories(temporal.resolve("respaldos"));
        Path archivos = Files.createDirectories(temporal.resolve("archivos"));
        Files.createDirectories(archivos.resolve("certificados/2026/12"));
        Files.createDirectories(archivos.resolve("evidencias/2026/11"));
        Files.write(archivos.resolve(RUTA_CERTIFICADO), CERTIFICADO);
        Files.write(archivos.resolve(RUTA_EVIDENCIA), EVIDENCIA);
        byte[] cuerpo = aleatorio((1 << 17) + 12_345);
        volcado = new byte[cuerpo.length + 5];
        System.arraycopy("PGDMP".getBytes(StandardCharsets.US_ASCII), 0, volcado, 0, 5);
        System.arraycopy(cuerpo, 0, volcado, 5, cuerpo.length);
        EjecutorPgDump pgDump = mock(EjecutorPgDump.class);
        doAnswer(invocacion -> {
            OutputStream destino = invocacion.getArgument(0);
            destino.write(volcado);
            return null;
        }).when(pgDump).volcar(any());
        Clock reloj = Clock.fixed(Instant.parse("2026-12-03T07:30:00Z"), ZoneId.of("America/Guayaquil"));
        new GeneradorRespaldo(respaldos, archivos, pgDump, reloj).generar(NOMBRE, clave, METADATOS);
        respaldo = respaldos.resolve(NOMBRE);
        variables.put(RestauradorRespaldo.VARIABLE_CLAVE, claveTexto);
        variables.put(RestauradorRespaldo.VARIABLE_CONTRASENA, CONTRASENA_PG);
        base.flyway = METADATOS.versionEsquema();
        base.rutas.add(new RutaRegistrada("certificados", 2L, RUTA_CERTIFICADO, sha256(CERTIFICADO)));
        base.rutas.add(new RutaRegistrada("evidencias", 5L, RUTA_EVIDENCIA, sha256(EVIDENCIA)));
    }

    int ejecutar(String... argumentos) {
        Entorno entorno = new Entorno() {
            @Override
            public String variable(String nombre) {
                return variables.get(nombre);
            }

            @Override
            public char[] leerOculto(String indicacion) {
                return null;
            }
        };
        RestauradorRespaldo.Dependencias dependencias = new RestauradorRespaldo.Dependencias() {
            @Override
            public EjecutorPgRestore pgRestore(String ejecutable, ConexionBase conexion, String usuario,
                                               String contrasena, Duration tiempoMaximo) {
                return pgRestore;
            }

            @Override
            public BaseDestino base(ConexionBase conexion, String usuario, String contrasena) {
                return base;
            }
        };
        return new RestauradorRespaldo(entorno, dependencias,
                new PrintStream(salida, true, StandardCharsets.UTF_8),
                new PrintStream(errores, true, StandardCharsets.UTF_8)).ejecutar(argumentos);
    }

    String[] restaurar(Path destino) {
        return new String[]{"restaurar", "--archivo", respaldo.toString(), "--usuario", "postgres",
                "--base", "tipi_clubes_restauracion", "--archivos-destino", destino.toString(),
                "--confirmar", "tipi_clubes_restauracion"};
    }

    String salida() {
        return salida.toString(StandardCharsets.UTF_8);
    }

    String errores() {
        return errores.toString(StandardCharsets.UTF_8);
    }

    static byte[] aleatorio(int longitud) {
        byte[] datos = new byte[longitud];
        AZAR.nextBytes(datos);
        return datos;
    }

    static String sha256(byte[] datos) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(datos));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static final class PgRestoreSimulado implements EjecutorPgRestore {

        final ByteArrayOutputStream recibido = new ByteArrayOutputStream();
        String version = "pg_restore (PostgreSQL) 16.4";
        IOException falla;
        int llamadas;

        @Override
        public String version() {
            return version;
        }

        @Override
        public void restaurar(EscritorVolcado escritor) throws IOException {
            llamadas++;
            escritor.escribir(recibido);
            if (falla != null) {
                throw falla;
            }
        }
    }

    static final class BaseSimulada implements BaseDestino {

        int versionServidor = 16;
        List<String> objetos = new ArrayList<>();
        String flyway;
        final List<RutaRegistrada> rutas = new ArrayList<>();
        CierreRespaldoRestaurado cierre;
        String detalle;

        @Override
        public int versionMayorServidor() {
            return versionServidor;
        }

        @Override
        public List<String> objetosDeUsuario(int limite) {
            return objetos.stream().limit(limite).toList();
        }

        @Override
        public String ultimaVersionFlyway() {
            return flyway;
        }

        @Override
        public List<RutaRegistrada> rutasRegistradas() {
            return rutas;
        }

        @Override
        public Map<String, Long> conteos(List<String> tablas) {
            Map<String, Long> conteos = new LinkedHashMap<>();
            tablas.forEach(tabla -> conteos.put(tabla, 3L));
            return conteos;
        }

        @Override
        public CierreRespaldoRestaurado.Resultado cerrarRespaldo(CierreRespaldoRestaurado cierre, String detalle) {
            this.cierre = cierre;
            this.detalle = detalle;
            return new CierreRespaldoRestaurado.Resultado(1L, "EN_CURSO", true);
        }
    }
}
