package ec.edu.ups.tipi.correo;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.scheduling.support.CronExpression;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@ConfigurationProperties("tipi.correo")
public record CorreoPropiedades(String remitente, List<String> avisos, String avisosCron) {

    public CorreoPropiedades {
        remitente = remitente == null ? "" : remitente.trim();
        Map<String, String> unicas = new LinkedHashMap<>();
        for (String valor : avisos == null ? List.<String>of() : avisos) {
            if (valor == null || valor.isBlank()) {
                continue;
            }
            String direccion;
            try {
                direccion = DireccionesCorreo.direccion(valor);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("TIPI_CORREO_AVISOS contiene una dirección no válida («"
                        + valor.trim() + "»): " + e.getMessage() + ". Separe las direcciones con comas.");
            }
            unicas.putIfAbsent(direccion.toLowerCase(Locale.ROOT), direccion);
        }
        avisos = List.copyOf(unicas.values());
        if (avisosCron == null || !CronExpression.isValidExpression(avisosCron)) {
            throw new IllegalArgumentException("AVISO_RESPALDOS_CRON no es una expresión cron válida de seis campos: "
                    + avisosCron);
        }
    }
}
