package ec.edu.ups.tipi.respaldos;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.scheduling.support.CronExpression;

import java.time.Duration;

@ConfigurationProperties("tipi.respaldos")
public record RespaldoPropiedades(boolean habilitado,
                                  String clave,
                                  String directorio,
                                  String cron,
                                  int retencionDias,
                                  String pgDump,
                                  String pgRestore,
                                  int tiempoMaximoMinutos) {

    public static final String ZONA_HORARIA = "America/Guayaquil";

    public RespaldoPropiedades {
        if (directorio == null || directorio.isBlank()) {
            throw new IllegalArgumentException("RESPALDO_DIR no puede estar vacío.");
        }
        if (cron == null || !CronExpression.isValidExpression(cron)) {
            throw new IllegalArgumentException("RESPALDO_CRON no es una expresión cron válida de seis campos: " + cron);
        }
        if (retencionDias < 1) {
            throw new IllegalArgumentException("RESPALDO_RETENCION_DIAS debe ser al menos 1.");
        }
        if (tiempoMaximoMinutos < 1) {
            throw new IllegalArgumentException("RESPALDO_TIEMPO_MAXIMO_MINUTOS debe ser al menos 1.");
        }
        if (pgDump == null || pgDump.isBlank()) {
            pgDump = "pg_dump";
        }
        if (pgRestore == null || pgRestore.isBlank()) {
            pgRestore = "pg_restore";
        }
        clave = clave == null ? "" : clave.trim();
    }

    public Duration tiempoMaximo() {
        return Duration.ofMinutes(tiempoMaximoMinutos);
    }

    @Override
    public String toString() {
        return "RespaldoPropiedades[habilitado=" + habilitado + ", clave=" + (clave.isEmpty() ? "ausente" : "definida")
                + ", directorio=" + directorio + ", cron=" + cron + ", retencionDias=" + retencionDias
                + ", pgDump=" + pgDump + ", pgRestore=" + pgRestore + ", tiempoMaximoMinutos=" + tiempoMaximoMinutos + "]";
    }
}
