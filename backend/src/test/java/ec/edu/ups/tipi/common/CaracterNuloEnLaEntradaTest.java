package ec.edu.ups.tipi.common;

import ec.edu.ups.tipi.apoyo.ClienteApi;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.DatosDePrueba.Cuenta;
import ec.edu.ups.tipi.apoyo.Respuesta;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CaracterNuloEnLaEntradaTest {

    private static final String MENSAJE = "La solicitud contiene un carácter que no se puede guardar. Quítelo e intente de nuevo.";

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
    void unUsuarioConUnCaracterNuloAlIniciarSesionRespondeSolicitudIncorrecta() {
        Respuesta respuesta = api.login("a\u0000b", DatosDePrueba.CLAVE);

        assertThat(respuesta.estado()).isEqualTo(400);
        assertThat(respuesta.detalle()).isEqualTo(MENSAJE);
    }

    @Test
    void unTextoConUnCaracterNuloNoSeGuardaNiSeInformaComoDuplicado() {
        Cuenta admin = datos.usuario("ADMIN", null);
        String token = api.token(admin.usuario(), DatosDePrueba.CLAVE);
        Integer antes = jdbc.queryForObject("select count(*) from instituciones", Integer.class);

        Respuesta respuesta = api.post("/api/instituciones", token, Map.of("codigoAmie", "09H99999",
                "nombre", "Unidad\u0000Educativa", "provincia", "Guayas", "canton", "Guayaquil"));

        assertThat(respuesta.estado()).isEqualTo(400);
        assertThat(respuesta.detalle()).isEqualTo(MENSAJE);
        assertThat(jdbc.queryForObject("select count(*) from instituciones", Integer.class)).isEqualTo(antes);
    }
}
