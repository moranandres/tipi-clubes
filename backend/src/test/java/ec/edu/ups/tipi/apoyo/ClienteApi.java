package ec.edu.ups.tipi.apoyo;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class ClienteApi {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final String base;

    public ClienteApi(int puerto) {
        this.base = "http://127.0.0.1:" + puerto;
    }

    public Respuesta login(String identificador, String clave) {
        return enviar("POST", "/api/auth/login", null, Map.of("identificador", identificador, "password", clave));
    }

    public String token(String identificador, String clave) {
        Respuesta respuesta = login(identificador, clave);
        assertEquals(200, respuesta.estado(), () -> "Login de " + identificador + ": " + respuesta.texto());
        return respuesta.json().get("accessToken").asString();
    }

    public Respuesta get(String ruta, String token) {
        return enviar("GET", ruta, token, null);
    }

    public Respuesta post(String ruta, String token, Object cuerpo) {
        return enviar("POST", ruta, token, cuerpo);
    }

    public Respuesta put(String ruta, String token, Object cuerpo) {
        return enviar("PUT", ruta, token, cuerpo);
    }

    public Respuesta patch(String ruta, String token, Object cuerpo) {
        return enviar("PATCH", ruta, token, cuerpo);
    }

    public Respuesta delete(String ruta, String token) {
        return enviar("DELETE", ruta, token, null);
    }

    public Respuesta enviar(String metodo, String ruta, String token, Object cuerpo) {
        HttpRequest.BodyPublisher publicador = cuerpo == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(cuerpo instanceof String texto ? texto : json(cuerpo));
        HttpRequest.Builder peticion = HttpRequest.newBuilder(URI.create(base + ruta))
                .timeout(Duration.ofSeconds(60))
                .method(metodo, publicador);
        if (cuerpo != null) {
            peticion.header("Content-Type", "application/json");
        }
        if (token != null) {
            peticion.header("Authorization", "Bearer " + token);
        }
        return ejecutar(peticion.build());
    }

    public Respuesta multipart(String ruta, String token, Map<String, String> campos, String nombreArchivo,
                               String tipoArchivo, byte[] contenido) {
        String limite = "----tipi" + System.nanoTime();
        StringBuilder texto = new StringBuilder();
        campos.forEach((clave, valor) -> texto.append("--").append(limite).append("\r\n")
                .append("Content-Disposition: form-data; name=\"").append(clave).append("\"\r\n\r\n")
                .append(valor).append("\r\n"));
        texto.append("--").append(limite).append("\r\n")
                .append("Content-Disposition: form-data; name=\"archivo\"; filename=\"").append(nombreArchivo)
                .append("\"\r\nContent-Type: ").append(tipoArchivo).append("\r\n\r\n");
        byte[] cabecera = texto.toString().getBytes(StandardCharsets.UTF_8);
        byte[] cierre = ("\r\n--" + limite + "--\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] cuerpo = new byte[cabecera.length + contenido.length + cierre.length];
        System.arraycopy(cabecera, 0, cuerpo, 0, cabecera.length);
        System.arraycopy(contenido, 0, cuerpo, cabecera.length, contenido.length);
        System.arraycopy(cierre, 0, cuerpo, cabecera.length + contenido.length, cierre.length);
        HttpRequest peticion = HttpRequest.newBuilder(URI.create(base + ruta))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "multipart/form-data; boundary=" + limite)
                .header("Authorization", "Bearer " + token)
                .POST(HttpRequest.BodyPublishers.ofByteArray(cuerpo))
                .build();
        return ejecutar(peticion);
    }

    private Respuesta ejecutar(HttpRequest peticion) {
        long inicio = System.nanoTime();
        try {
            HttpResponse<byte[]> respuesta = HTTP.send(peticion, HttpResponse.BodyHandlers.ofByteArray());
            long fin = System.nanoTime();
            return new Respuesta(respuesta.statusCode(), respuesta.body(),
                    respuesta.headers().firstValue("Content-Type").orElse(""), inicio, fin);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    public static String json(Object valor) {
        return JSON.writeValueAsString(valor);
    }

    public static JsonNode leer(String texto) {
        return JSON.readTree(texto);
    }
}
