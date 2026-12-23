package ec.edu.ups.tipi.clubes;

import ec.edu.ups.tipi.apoyo.ClienteApi;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.Respuesta;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class HorarioDelClubTest {

    private static final String INCOMPLETO = "El horario requiere día de la semana, hora de inicio y hora de fin.";
    private static final String FIN_INVALIDO = "La hora de fin debe ser posterior a la hora de inicio.";

    @LocalServerPort
    private int puerto;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder codificador;

    @Value("${tipi.storage.directorio}")
    private String directorio;

    private ClienteApi api;
    private Long institucion;
    private Integer periodo;
    private Long docente;
    private String token;

    @BeforeEach
    void preparar() {
        DatosDePrueba datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
        institucion = datos.institucion();
        periodo = datos.periodo();
        docente = datos.docente(institucion, datos.usuario("DOCENTE", institucion).id());
        token = api.token(datos.usuario("RESP_INSTITUCIONAL", institucion).usuario(), DatosDePrueba.CLAVE);
    }

    @Test
    void unClubSePuedeCrearSinHorario() {
        Respuesta respuesta = crear(null, null, null);

        assertEquals(201, respuesta.estado(), respuesta.texto());
        JsonNode club = respuesta.json();
        assertTrue(club.get("diaSemana").isNull(), respuesta.texto());
        assertTrue(club.get("horaInicio").isNull(), respuesta.texto());
        assertTrue(club.get("horaFin").isNull(), respuesta.texto());
    }

    @Test
    void unClubGuardaElHorarioCompleto() {
        Respuesta respuesta = crear(3, "14:00", "15:30");

        assertEquals(201, respuesta.estado(), respuesta.texto());
        Map<String, Object> club = jdbc.queryForMap(
                "select dia_semana, hora_inicio::text as inicio, hora_fin::text as fin from clubes where id = ?",
                respuesta.json().get("id").asLong());
        assertEquals(3, ((Number) club.get("dia_semana")).intValue());
        assertEquals("14:00:00", club.get("inicio"));
        assertEquals("15:30:00", club.get("fin"));
    }

    @ParameterizedTest
    @CsvSource({"3,,", ",14:00,", ",,15:30", "3,14:00,", "3,,15:30", ",14:00,15:30"})
    void unHorarioIncompletoSeRechazaAlCrearYAlActualizar(Integer dia, String inicio, String fin) {
        comprobarRechazo(dia, inicio, fin, INCOMPLETO);
    }

    @ParameterizedTest
    @CsvSource({"3,15:30,14:00", "3,14:00,14:00"})
    void laHoraDeFinDebeSerPosteriorALaDeInicio(Integer dia, String inicio, String fin) {
        comprobarRechazo(dia, inicio, fin, FIN_INVALIDO);
    }

    private void comprobarRechazo(Integer dia, String inicio, String fin, String mensaje) {
        Respuesta creacion = crear(dia, inicio, fin);
        assertEquals(400, creacion.estado(), creacion.texto());
        assertEquals(mensaje, creacion.detalle());
        assertEquals(0L, jdbc.queryForObject("select count(*) from clubes where institucion_id = ?", Long.class,
                institucion));

        long club = crear(2, "10:00", "11:00").json().get("id").asLong();
        Respuesta cambio = api.put("/api/clubes/" + club, token, cuerpo(dia, inicio, fin));
        assertEquals(400, cambio.estado(), cambio.texto());
        assertEquals(mensaje, cambio.detalle());
        assertEquals("10:00:00", jdbc.queryForObject("select hora_inicio::text from clubes where id = ?",
                String.class, club));
    }

    private Respuesta crear(Integer dia, String inicio, String fin) {
        return api.post("/api/clubes", token, cuerpo(dia, inicio, fin));
    }

    private Map<String, Object> cuerpo(Integer dia, String inicio, String fin) {
        Map<String, Object> cuerpo = new HashMap<>();
        cuerpo.put("institucionId", institucion);
        cuerpo.put("periodoId", periodo);
        cuerpo.put("docenteId", docente);
        cuerpo.put("nombre", "Club de horario " + DatosDePrueba.sufijo());
        cuerpo.put("objetivo", "Construir y programar robots");
        cuerpo.put("cupoMaximo", 10);
        cuerpo.put("diaSemana", dia);
        cuerpo.put("horaInicio", inicio);
        cuerpo.put("horaFin", fin);
        return cuerpo;
    }
}
