package ec.edu.ups.tipi.respaldos.restauracion;

import ec.edu.ups.tipi.respaldos.ConexionBase;
import ec.edu.ups.tipi.respaldos.EjecutorPgDump;
import ec.edu.ups.tipi.respaldos.RespaldoInvalidoException;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class EjecutorPgRestoreLocal implements EjecutorPgRestore {

    private static final Duration TIEMPO_VERSION = Duration.ofSeconds(30);
    private static final Duration ESPERA_TRAS_CIERRE = Duration.ofSeconds(30);
    private static final int BUFER = 1 << 16;

    private final String ejecutable;
    private final ConexionBase conexion;
    private final String usuario;
    private final String contrasena;
    private final Duration tiempoMaximo;

    public EjecutorPgRestoreLocal(String ejecutable, ConexionBase conexion, String usuario, String contrasena,
                                  Duration tiempoMaximo) {
        this.ejecutable = ejecutable;
        this.conexion = conexion;
        this.usuario = usuario;
        this.contrasena = contrasena == null ? "" : contrasena;
        this.tiempoMaximo = tiempoMaximo;
    }

    public List<String> argumentos() {
        return List.of(ejecutable,
                "--no-owner",
                "--no-privileges",
                "--exit-on-error",
                "--single-transaction",
                "--no-password",
                "--host=" + conexion.host(),
                "--port=" + conexion.puerto(),
                "--username=" + usuario,
                "--dbname=" + conexion.base());
    }

    @Override
    public String version() throws IOException {
        Process proceso = iniciar(List.of(ejecutable, "--version"), false);
        try {
            proceso.getOutputStream().close();
            EjecutorPgDump.LectorFlujo errores = EjecutorPgDump.LectorFlujo.iniciar(proceso.getErrorStream(),
                    "restauracion-pg-restore-version");
            byte[] salida = proceso.getInputStream().readNBytes(4096);
            if (!proceso.waitFor(TIEMPO_VERSION.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new FalloPgRestore("pg_restore --version no respondió en " + TIEMPO_VERSION.toSeconds()
                        + " segundos.");
            }
            errores.esperar();
            String texto = new String(salida, StandardCharsets.UTF_8).trim();
            if (proceso.exitValue() != 0 || texto.isEmpty()) {
                throw new FalloPgRestore("pg_restore --version falló: "
                        + EjecutorPgDump.resumirErrores(errores.texto(), contrasena));
            }
            return texto.lines().findFirst().orElse(texto);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Se interrumpió la consulta de la versión de pg_restore.");
        } finally {
            proceso.destroyForcibly();
        }
    }

    @Override
    public void restaurar(EscritorVolcado escritor) throws IOException {
        Process proceso = iniciar(argumentos(), true);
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
        }, "restauracion-pg-restore-vigilante");
        vigilante.setDaemon(true);
        vigilante.start();
        boolean exito = false;
        try {
            EjecutorPgDump.LectorFlujo errores = EjecutorPgDump.LectorFlujo.iniciar(proceso.getErrorStream(),
                    "restauracion-pg-restore-errores");
            IOException escritura = null;
            try (OutputStream entrada = new BufferedOutputStream(proceso.getOutputStream(), BUFER)) {
                escritor.escribir(entrada);
            } catch (RespaldoInvalidoException e) {
                proceso.destroyForcibly();
                throw e;
            } catch (IOException e) {
                escritura = e;
            }
            boolean termino = escritura == null
                    ? proceso.waitFor(tiempoMaximo.toMillis(), TimeUnit.MILLISECONDS)
                    : proceso.waitFor(ESPERA_TRAS_CIERRE.toMillis(), TimeUnit.MILLISECONDS);
            if (!termino) {
                proceso.destroyForcibly();
                proceso.waitFor(ESPERA_TRAS_CIERRE.toMillis(), TimeUnit.MILLISECONDS);
            }
            errores.esperar();
            if (expirado.get()) {
                throw new FalloPgRestore("pg_restore superó el tiempo máximo de " + tiempoMaximo.toMinutes()
                        + " minutos y se detuvo.");
            }
            int codigo = termino ? proceso.exitValue() : -1;
            if (codigo != 0) {
                throw new FalloPgRestore("pg_restore terminó con código " + codigo + ": "
                        + EjecutorPgDump.resumirErrores(errores.texto(), contrasena), escritura);
            }
            if (escritura != null) {
                throw new FalloPgRestore("No se pudo enviar el volcado a pg_restore: " + escritura.getMessage(),
                        escritura);
            }
            exito = true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Se interrumpió la ejecución de pg_restore.");
        } finally {
            if (!exito) {
                proceso.destroyForcibly();
            }
            vigilante.interrupt();
        }
    }

    private Process iniciar(List<String> comando, boolean descartarSalida) throws FalloPgRestore {
        ProcessBuilder constructor = new ProcessBuilder(comando);
        EjecutorPgDump.prepararEntorno(constructor.environment(), contrasena, "tipi-restauracion");
        if (descartarSalida) {
            constructor.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        }
        try {
            return constructor.start();
        } catch (IOException e) {
            throw new FalloPgRestore("No se pudo ejecutar pg_restore («" + nombreEjecutable()
                    + "»); indique su ruta con --pg-restore o RESPALDO_PG_RESTORE.", e);
        }
    }

    private String nombreEjecutable() {
        try {
            Path nombre = Path.of(ejecutable).getFileName();
            return nombre == null ? ejecutable : nombre.toString();
        } catch (RuntimeException e) {
            return "pg_restore";
        }
    }
}
