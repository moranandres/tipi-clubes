package ec.edu.ups.tipi.auth;

import ec.edu.ups.tipi.apoyo.ClienteApi;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.DatosDePrueba.Cuenta;
import ec.edu.ups.tipi.apoyo.Respuesta;
import ec.edu.ups.tipi.common.ReglasValidacion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ContrasenasLargasTest {

    private static final String CAMBIAR = "/api/auth/cambiar-password";
    private static final String SESENTA_Y_CUATRO_CON_TILDES = "Aa1" + "ñ".repeat(61);
    private static final String SESENTA_Y_CINCO = "Aa1" + "x".repeat(62);
    private static final String SESENTA_Y_CUATRO = "Aa1" + "x".repeat(61);

    @LocalServerPort
    private int puerto;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder codificador;

    @Value("${tipi.storage.directorio}")
    private String directorio;

    private DatosDePrueba datos;
    private ClienteApi api;

    @BeforeEach
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
    }

    @Test
    void unaClaveNuevaDeSesentaYCuatroCaracteresConTildesQueSuperaLosSetentaYDosBytesSeRechaza() {
        assertThat(SESENTA_Y_CUATRO_CON_TILDES).hasSize(64);
        assertThat(SESENTA_Y_CUATRO_CON_TILDES.getBytes(StandardCharsets.UTF_8).length).isGreaterThan(72);
        Cuenta cuenta = datos.usuario("RESP_INSTITUCIONAL", datos.institucion());
        String token = api.token(cuenta.usuario(), DatosDePrueba.CLAVE);

        Respuesta respuesta = api.post(CAMBIAR, token,
                Map.of("passwordActual", DatosDePrueba.CLAVE, "passwordNueva", SESENTA_Y_CUATRO_CON_TILDES));

        assertThat(respuesta.estado()).isEqualTo(400);
        assertThat(respuesta.json().get("errores").get("passwordNueva").asString())
                .isEqualTo(ReglasValidacion.PASSWORD_BYTES_MSG);
    }

    @Test
    void unaClaveNuevaDeSesentaYCincoCaracteresSeRechazaYUnaDeSesentaYCuatroSeAcepta() {
        Cuenta cuenta = datos.usuario("RESP_INSTITUCIONAL", datos.institucion());
        String token = api.token(cuenta.usuario(), DatosDePrueba.CLAVE);

        Respuesta larga = api.post(CAMBIAR, token,
                Map.of("passwordActual", DatosDePrueba.CLAVE, "passwordNueva", SESENTA_Y_CINCO));
        assertThat(larga.estado()).isEqualTo(400);
        assertThat(larga.json().get("errores").get("passwordNueva").asString())
                .isEqualTo(ReglasValidacion.PASSWORD_MSG);

        Respuesta justa = api.post(CAMBIAR, token,
                Map.of("passwordActual", DatosDePrueba.CLAVE, "passwordNueva", SESENTA_Y_CUATRO));
        assertThat(justa.estado()).isEqualTo(200);
        assertThat(api.login(cuenta.usuario(), SESENTA_Y_CUATRO).estado()).isEqualTo(200);
    }

    @Test
    void unLoginConClavesDeMasDeSetentaYDosBytesRespondeComoUnaClaveIncorrecta() {
        Cuenta cuenta = datos.usuario("CONSULTA", null);

        assertThat(api.login(cuenta.usuario(), "ñ".repeat(50)).estado()).isEqualTo(401);
        assertThat(api.login(cuenta.usuario(), "Clave" + "ñ".repeat(34)).estado()).isEqualTo(401);
        assertThat(api.login("no-existe-" + DatosDePrueba.sufijo(), "ñ".repeat(100)).estado()).isEqualTo(401);
        assertThat(api.login(cuenta.usuario(), DatosDePrueba.CLAVE).estado()).isEqualTo(200);
    }

    @Test
    void unaClaveActualDeMasDeSetentaYDosBytesRespondeComoIncorrecta() {
        Cuenta cuenta = datos.usuario("RESP_INSTITUCIONAL", datos.institucion());
        String token = api.token(cuenta.usuario(), DatosDePrueba.CLAVE);

        for (String actual : new String[]{"ñ".repeat(37), "ñ".repeat(100)}) {
            Respuesta respuesta = api.post(CAMBIAR, token, Map.of("passwordActual", actual,
                    "passwordNueva", "ClaveNueva2027x"));
            assertThat(respuesta.estado()).isEqualTo(400);
            assertThat(respuesta.detalle()).isEqualTo("La contraseña actual es incorrecta.");
        }
    }

    @Test
    void unaClaveGuardadaDeMasDeSesentaYCuatroCaracteresSigueEntrando() {
        Cuenta cuenta = datos.usuario("CONSULTA", null);
        String antigua = "Antigua1" + "z".repeat(62);
        jdbc.update("update usuarios set password_hash = ? where id = ?", codificador.encode(antigua), cuenta.id());

        assertThat(antigua).hasSize(70);
        assertThat(api.login(cuenta.usuario(), antigua).estado()).isEqualTo(200);
    }

    @Test
    void laContrasenaTemporalYLaDeUnaCuentaNuevaAplicanLaMismaRegla() {
        Cuenta admin = datos.usuario("ADMIN", null);
        Cuenta destino = datos.usuario("CONSULTA", null);
        String token = api.token(admin.usuario(), DatosDePrueba.CLAVE);

        Respuesta temporal = api.post("/api/usuarios/" + destino.id() + "/restablecer-password", token,
                Map.of("passwordTemporal", SESENTA_Y_CUATRO_CON_TILDES));
        assertThat(temporal.estado()).isEqualTo(400);
        assertThat(temporal.json().get("errores").get("passwordTemporal").asString())
                .isEqualTo(ReglasValidacion.PASSWORD_BYTES_MSG);

        String usuario = "b22_" + DatosDePrueba.sufijo();
        Respuesta nueva = api.post("/api/usuarios", token, Map.of("username", usuario,
                "email", usuario + "@prueba.tipi.test", "nombres", "Cuenta", "apellidos", "Nueva",
                "rolCodigo", "CONSULTA", "passwordTemporal", SESENTA_Y_CINCO));
        assertThat(nueva.estado()).isEqualTo(400);
        assertThat(nueva.json().get("errores").get("passwordTemporal").asString())
                .isEqualTo(ReglasValidacion.PASSWORD_MSG);

        Respuesta restablecer = api.post("/api/auth/restablecer", null, Map.of(
                "token", "a".repeat(43), "passwordNueva", SESENTA_Y_CUATRO_CON_TILDES));
        assertThat(restablecer.estado()).isEqualTo(400);
        assertThat(restablecer.json().get("errores").get("passwordNueva").asString())
                .isEqualTo(ReglasValidacion.PASSWORD_BYTES_MSG);
    }
}
