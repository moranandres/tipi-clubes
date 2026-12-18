package ec.edu.ups.tipi.security;

import ec.edu.ups.tipi.apoyo.ClienteApi;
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
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "tipi.limites.login.fallidos-por-ip=0",
        "tipi.limites.login.alerta-por-cuenta=7",
        "tipi.limites.login.alerta-ventana-minutos=60"
})
class BloqueoPorCuentaEIpIntegracionTest {

    private static final HttpClient CLIENTE = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private static final AtomicInteger CONEXIONES = new AtomicInteger();
    private static final String INCORRECTA = "Incorrecta2026";
    private static final String AVISO = "Demasiados intentos con este usuario desde esta conexión. Espera 15 minutos.";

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
    void cincoFallosDesdeUnaConexionNoImpidenEntrarDesdeOtra() throws Exception {
        DatosDePrueba.Cuenta cuenta = datos.usuario("CONSULTA", null);
        String conexionA = ip();
        String conexionB = ip();

        for (int intento = 1; intento < 5; intento++) {
            assertThat(login(conexionA, cuenta.usuario(), INCORRECTA).statusCode()).isEqualTo(401);
        }
        HttpResponse<String> quinto = login(conexionA, cuenta.usuario(), INCORRECTA);

        assertThat(quinto.statusCode()).isEqualTo(429);
        assertThat(detalle(quinto)).isEqualTo(AVISO);
        assertThat(Long.parseLong(quinto.headers().firstValue("Retry-After").orElseThrow())).isBetween(840L, 900L);

        HttpResponse<String> conClaveCorrecta = login(conexionA, cuenta.usuario(), DatosDePrueba.CLAVE);
        assertThat(conClaveCorrecta.statusCode()).isEqualTo(429);
        assertThat(detalle(conClaveCorrecta)).startsWith("Demasiados intentos con este usuario desde esta conexión.");

        assertThat(login(conexionB, cuenta.usuario(), DatosDePrueba.CLAVE).statusCode()).isEqualTo(200);

        Map<String, Object> fila = jdbc.queryForMap(
                "select intentos_fallidos, bloqueado_hasta from usuarios where id = ?", cuenta.id());
        assertThat(((Number) fila.get("intentos_fallidos")).intValue()).isZero();
        assertThat(fila.get("bloqueado_hasta")).isNull();
        assertThat(contar("CUENTA_BLOQUEADA", cuenta.id())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select detalle from auditoria where accion = 'CUENTA_BLOQUEADA' and usuario_id = ?",
                String.class, cuenta.id()))
                .isEqualTo("Bloqueo de 15 minutos de los intentos desde una conexión por intentos fallidos");
    }

    @Test
    void elIdentificadorInexistenteRecibeLaMismaRespuestaYSeNormaliza() throws Exception {
        String conexion = ip();
        String inexistente = "NoExiste-" + UUID.randomUUID();
        DatosDePrueba.Cuenta cuenta = datos.usuario("CONSULTA", null);
        String conexionDeLaCuenta = ip();

        List<String> variantes = List.of(inexistente, " " + inexistente.toLowerCase() + " ",
                inexistente.toUpperCase(), inexistente, "  " + inexistente);
        for (int intento = 0; intento < 4; intento++) {
            HttpResponse<String> fallo = login(conexion, variantes.get(intento), INCORRECTA);
            HttpResponse<String> real = login(conexionDeLaCuenta, cuenta.usuario(), INCORRECTA);
            assertThat(fallo.statusCode()).isEqualTo(401).isEqualTo(real.statusCode());
            assertThat(detalle(fallo)).isEqualTo(detalle(real));
        }
        HttpResponse<String> inexistenteBloqueado = login(conexion, variantes.get(4), INCORRECTA);
        HttpResponse<String> realBloqueado = login(conexionDeLaCuenta, cuenta.usuario(), INCORRECTA);

        assertThat(inexistenteBloqueado.statusCode()).isEqualTo(429).isEqualTo(realBloqueado.statusCode());
        assertThat(detalle(inexistenteBloqueado)).isEqualTo(AVISO).isEqualTo(detalle(realBloqueado));
        assertThat(inexistenteBloqueado.headers().firstValue("Retry-After"))
                .isEqualTo(realBloqueado.headers().firstValue("Retry-After"));
        assertThat(jdbc.queryForObject(
                "select count(*) from auditoria where accion in ('CUENTA_BLOQUEADA', 'CUENTA_ATACADA') "
                        + "and lower(identificador) like ?", Long.class, "%" + inexistente.toLowerCase() + "%"))
                .isZero();
    }

    @Test
    void elUmbralGlobalRegistraCuentaAtacadaUnaSolaVezSinBloquear() throws Exception {
        DatosDePrueba.Cuenta cuenta = datos.usuario("CONSULTA", null);

        for (int conexion = 0; conexion < 4; conexion++) {
            String ip = ip();
            for (int intento = 0; intento < 4; intento++) {
                assertThat(login(ip, cuenta.usuario(), INCORRECTA).statusCode()).isEqualTo(401);
            }
        }

        assertThat(contar("CUENTA_ATACADA", cuenta.id())).isEqualTo(1);
        assertThat(contar("CUENTA_BLOQUEADA", cuenta.id())).isZero();
        assertThat(jdbc.queryForObject("select detalle from auditoria where accion = 'CUENTA_ATACADA' and usuario_id = ?",
                String.class, cuenta.id()))
                .isEqualTo("Se alcanzaron 7 intentos fallidos en 60 minutos desde una o varias conexiones; "
                        + "la cuenta no se bloqueó")
                .doesNotContain(cuenta.usuario());
        assertThat(login(ip(), cuenta.usuario(), DatosDePrueba.CLAVE).statusCode()).isEqualTo(200);
    }

    @Test
    void cambiarLaContrasenaConCincoActualesErroneasRespondeDemasiadasSolicitudes() throws Exception {
        DatosDePrueba.Cuenta cuenta = datos.usuario("RESP_INSTITUCIONAL", datos.institucion());
        String conexion = ip();
        String token = ClienteApi.leer(login(conexion, cuenta.usuario(), DatosDePrueba.CLAVE).body())
                .get("accessToken").asString();

        for (int intento = 1; intento < 5; intento++) {
            HttpResponse<String> fallo = cambiar(conexion, token, "ActualErronea" + intento, "ClaveNueva2027x");
            assertThat(fallo.statusCode()).isEqualTo(400);
            assertThat(detalle(fallo)).isEqualTo("La contraseña actual es incorrecta.");
        }
        HttpResponse<String> quinto = cambiar(conexion, token, "ActualErronea5", "ClaveNueva2027x");
        assertThat(quinto.statusCode()).isEqualTo(429);
        assertThat(detalle(quinto)).isEqualTo(AVISO);
        assertThat(quinto.headers().firstValue("Retry-After")).isPresent();

        assertThat(cambiar(conexion, token, DatosDePrueba.CLAVE, "ClaveNueva2027x").statusCode()).isEqualTo(429);
        assertThat(login(conexion, cuenta.usuario(), DatosDePrueba.CLAVE).statusCode()).isEqualTo(429);
        assertThat(contar("CAMBIO_PASSWORD_FALLIDO", cuenta.id())).isEqualTo(5);
        assertThat(contar("CUENTA_BLOQUEADA", cuenta.id())).isEqualTo(1);
        assertThat(cambiar(ip(), token, DatosDePrueba.CLAVE, "ClaveNueva2027x").statusCode()).isEqualTo(200);
    }

    private long contar(String accion, Long usuarioId) {
        return jdbc.queryForObject("select count(*) from auditoria where accion = ? and usuario_id = ?",
                Long.class, accion, usuarioId);
    }

    private HttpResponse<String> login(String ip, String identificador, String clave)
            throws IOException, InterruptedException {
        String cuerpo = ClienteApi.json(Map.of("identificador", identificador, "password", clave));
        return CLIENTE.send(peticion(ip, "/api/auth/login")
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(cuerpo))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> cambiar(String ip, String token, String actual, String nueva)
            throws IOException, InterruptedException {
        String cuerpo = ClienteApi.json(Map.of("passwordActual", actual, "passwordNueva", nueva));
        return CLIENTE.send(peticion(ip, "/api/auth/cambiar-password")
                        .header("Content-Type", "application/json")
                        .header("Authorization", "Bearer " + token)
                        .POST(HttpRequest.BodyPublishers.ofString(cuerpo))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder peticion(String ip, String ruta) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + puerto + ruta))
                .timeout(Duration.ofSeconds(20))
                .header("X-Forwarded-For", ip);
    }

    private static String detalle(HttpResponse<String> respuesta) {
        JsonNode cuerpo = ClienteApi.leer(respuesta.body());
        JsonNode detalle = cuerpo.get("detail");
        return detalle == null ? "" : detalle.asString();
    }

    private static String ip() {
        int numero = CONEXIONES.incrementAndGet();
        return "198.51." + (numero / 250) + "." + (numero % 250 + 1);
    }
}
