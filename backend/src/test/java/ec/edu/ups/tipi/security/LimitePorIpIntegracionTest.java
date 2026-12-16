package ec.edu.ups.tipi.security;

import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "tipi.limites.login.fallidos-por-ip=3",
        "tipi.limites.login.ventana-minutos=15",
        "tipi.limites.verificacion.consultas-por-ip=3",
        "tipi.limites.verificacion.ventana-minutos=1"
})
class LimitePorIpIntegracionTest {

    private static final HttpClient CLIENTE = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private static final String CODIGO_INEXISTENTE = "TIPI-0000-0000-0000";

    @LocalServerPort
    private int puerto;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder codificador;

    @Value("${tipi.storage.directorio}")
    private String directorio;

    private DatosDePrueba datos;

    @BeforeEach
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
    }

    @Test
    void bloqueaLaIpTrasLosIntentosFallidosConRetryAfterYProblemDetail() throws Exception {
        String ip = "203.0.113.31";
        for (int intento = 0; intento < 3; intento++) {
            assertThat(login(ip, identificadorInexistente(), "Incorrecta2026").statusCode()).isEqualTo(401);
        }

        HttpResponse<String> bloqueada = login(ip, identificadorInexistente(), "Incorrecta2026");

        assertThat(bloqueada.statusCode()).isEqualTo(429);
        assertThat(bloqueada.headers().firstValue("Content-Type")).hasValueSatisfying(tipo ->
                assertThat(tipo).startsWith("application/problem+json"));
        assertThat(bloqueada.body()).contains("\"status\":429")
                .contains("Demasiados intentos fallidos desde esta conexión. Espera 15 minutos.");
        long segundos = Long.parseLong(bloqueada.headers().firstValue("Retry-After").orElseThrow());
        assertThat(segundos).isBetween(840L, 900L);

        DatosDePrueba.Cuenta cuenta = datos.usuario("CONSULTA", null);
        assertThat(login(ip, cuenta.usuario(), DatosDePrueba.CLAVE).statusCode()).isEqualTo(429);
    }

    @Test
    void unLoginCorrectoNoSumaAlContadorDeLaIp() throws Exception {
        String ip = "203.0.113.32";
        DatosDePrueba.Cuenta cuenta = datos.usuario("CONSULTA", null);
        for (int ingreso = 0; ingreso < 8; ingreso++) {
            assertThat(login(ip, cuenta.usuario(), DatosDePrueba.CLAVE).statusCode()).isEqualTo(200);
        }

        for (int intento = 0; intento < 3; intento++) {
            assertThat(login(ip, identificadorInexistente(), "Incorrecta2026").statusCode()).isEqualTo(401);
        }
        assertThat(login(ip, identificadorInexistente(), "Incorrecta2026").statusCode()).isEqualTo(429);
    }

    @Test
    void dosIpsDistintasNoCompartenElContador() throws Exception {
        String bloqueada = "203.0.113.33";
        String vecina = "203.0.113.34";
        for (int intento = 0; intento < 3; intento++) {
            login(bloqueada, identificadorInexistente(), "Incorrecta2026");
        }
        assertThat(login(bloqueada, identificadorInexistente(), "Incorrecta2026").statusCode()).isEqualTo(429);

        assertThat(login(vecina, identificadorInexistente(), "Incorrecta2026").statusCode()).isEqualTo(401);
        DatosDePrueba.Cuenta cuenta = datos.usuario("CONSULTA", null);
        assertThat(login(vecina, cuenta.usuario(), DatosDePrueba.CLAVE).statusCode()).isEqualTo(200);
    }

    @Test
    void laVerificacionPublicaCuentaTodasLasConsultasPorIp() throws Exception {
        String ip = "203.0.113.35";
        for (int consulta = 0; consulta < 3; consulta++) {
            assertThat(verificar(ip).statusCode()).isEqualTo(404);
        }

        HttpResponse<String> bloqueada = verificar(ip);

        assertThat(bloqueada.statusCode()).isEqualTo(429);
        assertThat(bloqueada.body()).contains("Demasiadas consultas de certificados desde esta conexión. Espera 1 minuto.");
        assertThat(Long.parseLong(bloqueada.headers().firstValue("Retry-After").orElseThrow())).isBetween(1L, 60L);
        assertThat(verificar("203.0.113.36").statusCode()).isEqualTo(404);
    }

    private HttpResponse<String> login(String ip, String identificador, String clave)
            throws IOException, InterruptedException {
        String cuerpo = "{\"identificador\":\"" + identificador + "\",\"password\":\"" + clave + "\"}";
        return CLIENTE.send(peticion(ip, "/api/auth/login")
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(cuerpo))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> verificar(String ip) throws IOException, InterruptedException {
        return CLIENTE.send(peticion(ip, "/api/publico/certificados/" + CODIGO_INEXISTENTE).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder peticion(String ip, String ruta) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + puerto + ruta))
                .timeout(Duration.ofSeconds(20))
                .header("X-Forwarded-For", ip);
    }

    private static String identificadorInexistente() {
        return "limite-ip-" + UUID.randomUUID();
    }
}
