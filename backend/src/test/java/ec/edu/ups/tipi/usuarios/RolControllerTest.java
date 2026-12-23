package ec.edu.ups.tipi.usuarios;

import ec.edu.ups.tipi.apoyo.ClienteApi;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.Respuesta;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RolControllerTest {

    private static final String RUTA = "/api/roles";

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
    void elAdministradorRecibeTodosLosRolesEnElOrdenDeLaBase() {
        Respuesta respuesta = api.get(RUTA, token("ADMIN", null));

        assertEquals(200, respuesta.estado(), respuesta.texto());
        List<Map<String, Object>> esperados = jdbc.queryForList(
                "select codigo, nombre, descripcion from roles order by id");
        JsonNode roles = respuesta.json();
        assertFalse(esperados.isEmpty());
        assertEquals(esperados.size(), roles.size());
        for (int i = 0; i < esperados.size(); i++) {
            JsonNode rol = roles.get(i);
            assertEquals(3, rol.size(), rol.toString());
            assertEquals(esperados.get(i).get("codigo"), rol.get("codigo").asString());
            assertEquals(esperados.get(i).get("nombre"), rol.get("nombre").asString());
            assertEquals(esperados.get(i).get("descripcion"), rol.get("descripcion").asString());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"COORDINADOR", "CONSULTA", "RESP_INSTITUCIONAL", "DOCENTE"})
    void losDemasRolesNoConsultanElCatalogoDeRoles(String rol) {
        Long institucion = List.of("RESP_INSTITUCIONAL", "DOCENTE").contains(rol) ? datos.institucion() : null;

        assertEquals(403, api.get(RUTA, token(rol, institucion)).estado());
    }

    @Test
    void sinSesionRespondeNoAutorizado() {
        assertEquals(401, api.get(RUTA, null).estado());
    }

    private String token(String rol, Long institucion) {
        return api.token(datos.usuario(rol, institucion).usuario(), DatosDePrueba.CLAVE);
    }
}
