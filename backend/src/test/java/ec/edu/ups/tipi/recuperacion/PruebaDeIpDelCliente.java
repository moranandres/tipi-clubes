package ec.edu.ups.tipi.recuperacion;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

abstract class PruebaDeIpDelCliente {

    private static final HttpClient CLIENTE = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int puerto;

    @Autowired
    private JdbcTemplate jdbc;

    protected String ipRegistradaAlSolicitar(String cabeceraReenviada) throws IOException, InterruptedException {
        String identificador = "prueba-ip-" + UUID.randomUUID();
        HttpRequest.Builder peticion = HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + puerto + "/api/auth/recuperar"))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"identificador\":\"" + identificador + "\"}"));
        if (cabeceraReenviada != null) {
            peticion.header("X-Forwarded-For", cabeceraReenviada);
        }

        HttpResponse<String> respuesta = CLIENTE.send(peticion.build(), HttpResponse.BodyHandlers.ofString());

        assertEquals(202, respuesta.statusCode());
        return jdbc.queryForObject(
                "select ip from auditoria where identificador = ? and accion = 'RECUPERACION_SOLICITADA'",
                String.class, identificador);
    }
}
