package ec.edu.ups.tipi.correo;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public record MensajeCorreo(String asunto, String textoPlano, String html, Map<String, String> valores) {

    public MensajeCorreo {
        Objects.requireNonNull(asunto, "asunto");
        Objects.requireNonNull(textoPlano, "textoPlano");
        Objects.requireNonNull(html, "html");
        Map<String, String> copia = new LinkedHashMap<>();
        if (valores != null) {
            valores.forEach((clave, valor) -> copia.put(clave, valor == null ? "" : valor));
        }
        valores = Collections.unmodifiableMap(copia);
    }
}
