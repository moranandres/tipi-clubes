package ec.edu.ups.tipi.common;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.instituciones.Institucion;
import ec.edu.ups.tipi.instituciones.InstitucionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ProblemDetail;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class IntegridadSinValoresEnElLogTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder codificador;

    @Autowired
    private InstitucionRepository instituciones;

    @Value("${tipi.storage.directorio}")
    private String directorio;

    private final GlobalExceptionHandler manejador = new GlobalExceptionHandler();
    private ListAppender<ILoggingEvent> registro;
    private Logger logger;
    private DatosDePrueba datos;

    @BeforeEach
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        registro = new ListAppender<>();
        registro.start();
        logger.addAppender(registro);
    }

    @AfterEach
    void limpiar() {
        logger.detachAppender(registro);
    }

    @Test
    void unAmieDuplicadoPorJpaSoloRegistraElNombreDeLaRestriccion() {
        String amie = jdbc.queryForObject("select codigo_amie from instituciones where id = ?", String.class,
                datos.institucion());
        Institucion copia = new Institucion();
        copia.setCodigoAmie(amie);
        copia.setNombre("Copia de la institución " + amie);
        copia.setProvincia("Guayas");
        copia.setCanton("Guayaquil");

        DataIntegrityViolationException error = catchThrowableOfType(DataIntegrityViolationException.class,
                () -> instituciones.saveAndFlush(copia));
        assertThat(error.getMostSpecificCause().getMessage()).contains(amie);

        ProblemDetail respuesta = manejador.integridad(error);

        assertThat(respuesta.getStatus()).isEqualTo(409);
        assertThat(respuesta.getDetail()).doesNotContain(amie);
        assertThat(mensajes()).singleElement().asString()
                .startsWith("Violación de integridad de datos: restricción=")
                .contains("sqlstate=23505")
                .doesNotContain(amie)
                .doesNotContain("desconocida");
    }

    @Test
    void unCorreoDuplicadoPorJdbcSoloRegistraLaRestriccionYElSqlState() {
        DatosDePrueba.Cuenta cuenta = datos.usuario("CONSULTA", null);
        String correo = cuenta.usuario() + "@prueba.tipi.test";

        DataIntegrityViolationException error = catchThrowableOfType(DataIntegrityViolationException.class,
                () -> jdbc.update("""
                        insert into usuarios (username, email, password_hash, nombres, apellidos, rol_id)
                        values (?, ?, 'x', 'Copia', 'Copia', (select id from roles where codigo = 'CONSULTA'))
                        """, "copia_" + DatosDePrueba.sufijo(), correo));
        assertThat(error.getMostSpecificCause().getMessage()).contains(correo);

        manejador.integridad(error);

        assertThat(mensajes()).singleElement().asString()
                .contains("sqlstate=23505")
                .doesNotContain(correo)
                .doesNotContain(cuenta.usuario())
                .doesNotContain("restricción=desconocida");
    }

    private List<String> mensajes() {
        return registro.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }
}
