package ec.edu.ups.tipi.apoyo;

import tools.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;

public record Respuesta(int estado, byte[] cuerpo, String tipoContenido, long inicioNanos, long finNanos) {

    public String texto() {
        return cuerpo == null ? "" : new String(cuerpo, StandardCharsets.UTF_8);
    }

    public JsonNode json() {
        return ClienteApi.leer(texto());
    }

    public String detalle() {
        if (!tipoContenido.contains("json") || cuerpo == null || cuerpo.length == 0) {
            return "";
        }
        JsonNode detalle = json().get("detail");
        return detalle == null ? "" : detalle.asString();
    }

    public double milisegundos() {
        return (finNanos - inicioNanos) / 1_000_000.0;
    }

    public boolean exitosa() {
        return estado >= 200 && estado < 300;
    }
}
