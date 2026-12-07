package ec.edu.ups.tipi.correo;

import ec.edu.ups.tipi.respaldos.EstadoRespaldo;
import ec.edu.ups.tipi.respaldos.Respaldo;
import ec.edu.ups.tipi.respaldos.RespaldoRepository;
import ec.edu.ups.tipi.respaldos.RespaldoService;
import ec.edu.ups.tipi.respaldos.dto.RespaldoResponse;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.usuarios.UsuarioRepository;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.ConnectException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

@ActiveProfiles("test")
@SpringBootTest
class AvisosCorreoIntegracionTest {

    private static final String ADICIONAL = "avisos.pruebas@uni-tipi.edu.ec";

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transacciones;

    @Autowired
    private DestinatariosAvisos destinatarios;

    @Autowired
    private RespaldoService respaldos;

    @Autowired
    private RespaldoRepository respaldoRepository;

    @Autowired
    private UsuarioRepository usuarios;

    @MockitoBean
    private JavaMailSender remitente;

    @DynamicPropertySource
    static void propiedades(DynamicPropertyRegistry registro) {
        registro.add("tipi.correo.avisos", () -> ADICIONAL);
        registro.add("tipi.respaldos.habilitado", () -> "true");
        registro.add("tipi.respaldos.clave", () -> Base64.getEncoder().encodeToString(claveAleatoria()));
        registro.add("tipi.respaldos.directorio", () -> "target/respaldos-avisos-correo");
        registro.add("tipi.respaldos.pg-dump", () -> "target/no-existe/pg_dump-" + UUID.randomUUID());
    }

    @AfterEach
    void limpiarSesion() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void laTablaAdmiteInsercionesYRechazaCambiosBorradosYDuplicadosEnviados() {
        transacciones.executeWithoutResult(estado -> {
            long respaldo = insertarRespaldoFallido();
            long aviso = insertarAviso("RESPALDO_FALLIDO", respaldo, "ENVIADO");
            insertarAviso("RESPALDO_FALLIDO", respaldo, "FALLIDO");
            insertarAviso("RESPALDO_FALLIDO", respaldo, "OMITIDO");
            jdbc.update("insert into avisos_correo (tipo, estado, destinatarios, enviados, mensaje_error) "
                    + "values ('SIN_RESPALDO_RECIENTE', 'SIN_DESTINATARIOS', 0, 0, 'Sin destinatarios.')");
            assertThat(jdbc.queryForObject("select count(*) from avisos_correo where respaldo_id = ?", Long.class,
                    respaldo)).isEqualTo(3);

            jdbc.execute("savepoint antes_de_actualizar");
            assertThatThrownBy(() -> jdbc.update("update avisos_correo set estado = 'FALLIDO' where id = ?", aviso))
                    .hasMessageContaining("solo admite registros nuevos");
            jdbc.execute("rollback to savepoint antes_de_actualizar");
            assertThatThrownBy(() -> jdbc.update("delete from avisos_correo where id = ?", aviso))
                    .hasMessageContaining("solo admite registros nuevos");
            jdbc.execute("rollback to savepoint antes_de_actualizar");
            assertThatThrownBy(() -> insertarAviso("RESPALDO_FALLIDO", respaldo, "ENVIADO"))
                    .hasMessageContaining("ux_avisos_correo_enviado_por_respaldo");
            jdbc.execute("rollback to savepoint antes_de_actualizar");
            assertThatThrownBy(() -> jdbc.update("insert into avisos_correo (tipo, estado, destinatarios, enviados) "
                    + "values ('RESPALDO_FALLIDO', 'ENVIADO', 1, 1)"))
                    .hasMessageContaining("ck_avisos_correo_respaldo");
            jdbc.execute("rollback to savepoint antes_de_actualizar");
            assertThatThrownBy(() -> jdbc.update("insert into avisos_correo (tipo, estado, destinatarios, enviados) "
                    + "values ('PRUEBA', 'ENVIADO', 1, 1)"))
                    .hasMessageContaining("ck_avisos_correo_solicitante");
            estado.setRollbackOnly();
        });
    }

    @Test
    void unAdministradorInactivoNoRecibeYNoHayDuplicados() {
        transacciones.executeWithoutResult(estado -> {
            String sufijo = UUID.randomUUID().toString().substring(0, 8);
            insertarAdmin("activo_" + sufijo, "activo." + sufijo + "@uni-tipi.edu.ec", true);
            insertarAdmin("inactivo_" + sufijo, "inactivo." + sufijo + "@uni-tipi.edu.ec", false);
            insertarAdmin("repetido_" + sufijo, ADICIONAL.toUpperCase(), true);

            List<String> lista = destinatarios.resolver();

            assertThat(lista).contains("activo." + sufijo + "@uni-tipi.edu.ec")
                    .doesNotContain("inactivo." + sufijo + "@uni-tipi.edu.ec");
            assertThat(lista.stream().filter(correo -> correo.equalsIgnoreCase(ADICIONAL))).hasSize(1);
            assertThat(lista.stream().map(String::toLowerCase).distinct()).hasSameSizeAs(lista);
            estado.setRollbackOnly();
        });
    }

    @Test
    void unRespaldoFallidoConElSmtpCaidoQuedaFallidoYElAvisoTambien() throws Exception {
        when(remitente.createMimeMessage()).thenAnswer(i -> new MimeMessage(Session.getInstance(new Properties())));
        doThrow(new MailSendException("Mail server connection failed",
                new MessagingException("Couldn't connect to host", new ConnectException("Connection refused"))))
                .when(remitente).send(any(MimeMessage.class));
        UsuarioPrincipal admin = new UsuarioPrincipal(usuarios.buscarPorIdentificador("admin").orElseThrow());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, admin.getAuthorities()));
        esperarCerrojoLibre();

        RespaldoResponse iniciado = respaldos.solicitar(admin);

        Map<String, Object> aviso = esperarAviso(iniciado.id());
        Respaldo respaldo = respaldoRepository.findById(iniciado.id()).orElseThrow();
        assertThat(respaldo.getEstado()).isEqualTo(EstadoRespaldo.FALLIDO);
        assertThat(respaldo.getMensajeError()).contains("pg_dump");
        assertThat(aviso).containsEntry("tipo", "RESPALDO_FALLIDO").containsEntry("estado", "FALLIDO")
                .containsEntry("enviados", 0);
        assertThat((String) aviso.get("mensaje_error")).contains("No se pudo conectar con el servidor SMTP");
        assertThat(jdbc.queryForList("select accion from auditoria where entidad = 'RESPALDO' and entidad_id = ? "
                + "order by id", String.class, iniciado.id()))
                .contains(RespaldoService.ACCION_FALLIDO, AvisosCorreo.ACCION_AVISO_FALLIDO);
    }

    private Map<String, Object> esperarAviso(Long respaldo) throws InterruptedException {
        Instant limite = Instant.now().plus(Duration.ofSeconds(60));
        while (Instant.now().isBefore(limite)) {
            List<Map<String, Object>> filas = jdbc.queryForList(
                    "select * from avisos_correo where respaldo_id = ? order by id", respaldo);
            if (!filas.isEmpty()) {
                return filas.get(0);
            }
            Thread.sleep(200);
        }
        throw new AssertionError("No se registró el aviso del respaldo " + respaldo);
    }

    private void esperarCerrojoLibre() throws InterruptedException {
        Instant limite = Instant.now().plus(Duration.ofSeconds(60));
        while (Instant.now().isBefore(limite)) {
            if (!respaldoRepository.existsByEstado(EstadoRespaldo.EN_CURSO)) {
                return;
            }
            Thread.sleep(200);
        }
    }

    private long insertarRespaldoFallido() {
        ThreadLocalRandom azar = ThreadLocalRandom.current();
        String nombre = String.format("tipi-respaldo-1999%02d%02d-%06d.tipibak", azar.nextInt(1, 13),
                azar.nextInt(1, 29), azar.nextInt(0, 1_000_000));
        return jdbc.queryForObject("insert into respaldos (nombre_archivo, origen, estado, inicio, fin, huella_clave, "
                + "mensaje_error) values (?, 'PROGRAMADO', 'FALLIDO', now(), now(), '0123456789abcdef', 'Prueba.') "
                + "returning id", Long.class, nombre);
    }

    private long insertarAviso(String tipo, long respaldo, String estado) {
        int enviados = "ENVIADO".equals(estado) ? 1 : 0;
        String mensaje = "FALLIDO".equals(estado) ? "Sin conexión." : null;
        return jdbc.queryForObject("insert into avisos_correo (tipo, respaldo_id, estado, destinatarios, enviados, "
                + "mensaje_error) values (?, ?, ?, 1, ?, ?) returning id", Long.class, tipo, respaldo, estado, enviados,
                mensaje);
    }

    private static byte[] claveAleatoria() {
        byte[] clave = new byte[32];
        new SecureRandom().nextBytes(clave);
        return clave;
    }

    private void insertarAdmin(String usuario, String correo, boolean activo) {
        jdbc.update("insert into usuarios (username, email, password_hash, nombres, apellidos, rol_id, activo) "
                + "values (?, ?, 'x', 'Prueba', 'Avisos', (select id from roles where codigo = 'ADMIN'), ?)",
                usuario, correo, activo);
    }
}
