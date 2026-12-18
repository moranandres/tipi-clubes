package ec.edu.ups.tipi.auditoria;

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
import tools.jackson.databind.JsonNode;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DatosPersonalesReservadosTest {

    private static final String RESERVADO = "(reservado)";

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
    void elIdentificadorEscritoYLaIpDeUnLoginFallidoQuedanReservadosFueraDelAdministrador() {
        String escrito = "persona.real." + DatosDePrueba.sufijo() + "@correo.ec";
        assertThat(api.login(escrito, "ClaveEquivocada1").estado()).isEqualTo(401);
        Long id = jdbc.queryForObject("select id from auditoria where accion = 'LOGIN_FALLIDO' and identificador = ?",
                Long.class, escrito);
        Cuenta conCuenta = datos.usuario("RESP_INSTITUCIONAL", datos.institucion());
        assertThat(api.login(conCuenta.usuario(), "ClaveEquivocada1").estado()).isEqualTo(401);
        Long idConCuenta = jdbc.queryForObject(
                "select max(id) from auditoria where accion = 'LOGIN_FALLIDO' and usuario_id = ?", Long.class,
                conCuenta.id());

        String admin = api.token(datos.usuario("ADMIN", null).usuario(), DatosDePrueba.CLAVE);
        String consulta = api.token(datos.usuario("CONSULTA", null).usuario(), DatosDePrueba.CLAVE);

        JsonNode completo = fila(admin, "accion=LOGIN_FALLIDO", id);
        assertThat(completo.get("identificador").asString()).isEqualTo(escrito);
        assertThat(completo.get("ip").asString()).isEqualTo("127.0.0.1");

        JsonNode reservado = fila(consulta, "accion=LOGIN_FALLIDO", id);
        assertThat(reservado.get("identificador").asString()).isEqualTo(RESERVADO);
        assertThat(reservado.get("ip").asString()).isEqualTo(RESERVADO);
        assertThat(reservado.toString()).doesNotContain(escrito);

        JsonNode deUnaCuenta = fila(consulta, "accion=LOGIN_FALLIDO", idConCuenta);
        assertThat(deUnaCuenta.get("identificador").asString()).isEqualTo(conCuenta.usuario());
        assertThat(deUnaCuenta.get("ip").asString()).isEqualTo(RESERVADO);
    }

    @Test
    void elFiltroPorUsuarioNoBuscaEnLosIdentificadoresReservados() {
        String marca = "buscado" + DatosDePrueba.sufijo();
        assertThat(api.login(marca + "@correo.ec", "ClaveEquivocada1").estado()).isEqualTo(401);
        String admin = api.token(datos.usuario("ADMIN", null).usuario(), DatosDePrueba.CLAVE);
        String consulta = api.token(datos.usuario("CONSULTA", null).usuario(), DatosDePrueba.CLAVE);
        String filtro = "/api/auditoria?usuario=" + URLEncoder.encode(marca, StandardCharsets.UTF_8);

        assertThat(api.get(filtro, admin).json().get("totalElementos").asLong()).isEqualTo(1);
        Respuesta reservada = api.get(filtro, consulta);
        assertThat(reservada.estado()).isEqualTo(200);
        assertThat(reservada.json().get("totalElementos").asLong()).isZero();
    }

    @Test
    void elCorreoYElTelefonoDeUnDocenteQuedanReservadosEnSuHistorialFueraDelAdministrador() {
        Long institucion = datos.institucion();
        String admin = api.token(datos.usuario("ADMIN", null).usuario(), DatosDePrueba.CLAVE);
        String consulta = api.token(datos.usuario("CONSULTA", null).usuario(), DatosDePrueba.CLAVE);
        String coordinador = api.token(datos.usuario("COORDINADOR", null).usuario(), DatosDePrueba.CLAVE);
        String sufijo = DatosDePrueba.sufijo();

        Map<String, Object> cuerpo = new HashMap<>();
        cuerpo.put("institucionId", institucion);
        cuerpo.put("nombres", "Rosa");
        cuerpo.put("apellidos", "Andrade");
        cuerpo.put("correo", "rosa." + sufijo + "@correo.ec");
        cuerpo.put("telefono", "0991" + sufijo.substring(0, 6));
        Respuesta creado = api.post("/api/docentes", admin, cuerpo);
        assertThat(creado.estado()).isEqualTo(201);
        long docente = creado.json().get("id").asLong();

        cuerpo.remove("institucionId");
        cuerpo.put("apellidos", "Andrade Mora");
        cuerpo.put("correo", "rosa.nueva." + sufijo + "@correo.ec");
        cuerpo.put("telefono", "0982" + sufijo.substring(0, 6));
        assertThat(api.put("/api/docentes/" + docente, admin, cuerpo).estado()).isEqualTo(200);

        String filtro = "accion=DOCENTE_ACTUALIZADO&entidad=DOCENTE&entidadId=" + docente;
        String completo = unica(admin, filtro).get("detalle").asString();
        assertThat(completo).contains("rosa." + sufijo).contains("rosa.nueva." + sufijo)
                .contains("0991" + sufijo.substring(0, 6)).contains("0982" + sufijo.substring(0, 6));

        String reservado = unica(consulta, filtro).get("detalle").asString();
        assertThat(reservado)
                .isEqualTo("apellidos: 'Andrade' -> 'Andrade Mora'; correo: (reservado); telefono: (reservado)")
                .doesNotContain(sufijo);

        JsonNode vistaConsulta = api.get("/api/docentes/" + docente, consulta).json();
        assertThat(vistaConsulta.has("telefono")).isFalse();
        assertThat(vistaConsulta.get("apellidos").asString()).isEqualTo("Andrade Mora");
        JsonNode listaConsulta = api.get("/api/docentes?institucionId=" + institucion, consulta).json();
        assertThat(listaConsulta.get("contenido").get(0).has("telefono")).isFalse();
        assertThat(api.get("/api/docentes/" + docente, coordinador).json().get("telefono").asString())
                .isEqualTo("0982" + sufijo.substring(0, 6));
        assertThat(api.get("/api/docentes/" + docente, admin).json().get("telefono").asString())
                .isEqualTo("0982" + sufijo.substring(0, 6));
    }

    @Test
    void elContactoSeReservaSinTocarElRestoDelDetalle() {
        assertThat(AuditoriaService.conContactoReservado(
                "nombres: 'Ana' -> 'Ana María'; telefono: '0991' -> '0992'; usuarioId: '' -> '7'"))
                .isEqualTo("nombres: 'Ana' -> 'Ana María'; telefono: (reservado); usuarioId: '' -> '7'");
        assertThat(AuditoriaService.conContactoReservado("correo: '' -> 'a@b.ec'"))
                .isEqualTo("correo: (reservado)");
        assertThat(AuditoriaService.conContactoReservado("apellidos: 'Pérez' -> 'Pérez Loor'"))
                .isEqualTo("apellidos: 'Pérez' -> 'Pérez Loor'");
        assertThat(AuditoriaService.conContactoReservado("nombre=Loor Ana, institucionId=3, usuarioId=null"))
                .isEqualTo("nombre=Loor Ana, institucionId=3, usuarioId=null");
        assertThat(AuditoriaService.conContactoReservado(null)).isNull();
    }

    private JsonNode fila(String token, String filtro, Long id) {
        Respuesta respuesta = api.get("/api/auditoria?" + filtro + "&tamano=100", token);
        assertThat(respuesta.estado()).isEqualTo(200);
        for (JsonNode fila : respuesta.json().get("contenido")) {
            if (fila.get("id").asLong() == id) {
                return fila;
            }
        }
        throw new AssertionError("No se encontró el registro " + id + " de la auditoría");
    }

    private JsonNode unica(String token, String filtro) {
        Respuesta respuesta = api.get("/api/auditoria?" + filtro, token);
        assertThat(respuesta.estado()).isEqualTo(200);
        assertThat(respuesta.json().get("totalElementos").asLong()).isEqualTo(1);
        return respuesta.json().get("contenido").get(0);
    }
}
