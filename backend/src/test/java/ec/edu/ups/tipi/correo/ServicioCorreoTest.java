package ec.edu.ups.tipi.correo;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class ServicioCorreoTest {

    private static final String CONTRASENA = "Clave-SMTP-Secreta-2026";
    private static final String USUARIO = "tipi.avisos@uni.edu.ec";
    private static final MensajeCorreo MENSAJE = new MensajeCorreo(
            "TIPI 3.0: aviso para {{nombre}}",
            "Hola, {{nombre}}. Enlace: {{enlace}}",
            "<p>Hola, {{nombre}}.</p><a href=\"{{enlace}}\">Abrir</a>",
            Map.of("nombre", "<script>alert('x')</script> & Cía", "enlace", "https://clubes.uni.edu.ec/a?b=1&c=2"));

    private JavaMailSender remitente;
    private ServicioCorreo servicio;
    private ListAppender<ILoggingEvent> registro;

    @BeforeEach
    void preparar() {
        remitente = CorreoDePrueba.remitenteSimulado();
        servicio = new ServicioCorreo(remitente, CorreoDePrueba.configuracion(), USUARIO, CONTRASENA);
        registro = new ListAppender<>();
        registro.start();
        ((Logger) LoggerFactory.getLogger(ServicioCorreo.class)).addAppender(registro);
    }

    @AfterEach
    void limpiar() {
        ((Logger) LoggerFactory.getLogger(ServicioCorreo.class)).detachAppender(registro);
    }

    @Test
    void enviaUnMensajePorDestinatarioSinListaVisible() throws Exception {
        ResultadoEnvio resultado = servicio.enviar(List.of("ana@uni.edu.ec", "luis@otro.ec", "maria@uni.edu.ec"),
                MENSAJE);

        assertThat(resultado).isEqualTo(new ResultadoEnvio(3, 3, null));
        ArgumentCaptor<MimeMessage> enviados = ArgumentCaptor.forClass(MimeMessage.class);
        verify(remitente, times(3)).send(enviados.capture());
        assertThat(enviados.getAllValues()).allSatisfy(mensaje -> {
            assertThat(mensaje.getAllRecipients()).hasSize(1);
            assertThat(mensaje.getRecipients(jakarta.mail.Message.RecipientType.CC)).isNull();
            assertThat(mensaje.getRecipients(jakarta.mail.Message.RecipientType.BCC)).isNull();
            assertThat(((InternetAddress) mensaje.getFrom()[0]).getAddress()).isEqualTo("no-responder@uni.edu.ec");
        });
        assertThat(enviados.getAllValues().stream().map(this::destinatario).toList())
                .containsExactly("ana@uni.edu.ec", "luis@otro.ec", "maria@uni.edu.ec");
    }

    @Test
    void escapaLosValoresEnElHtmlYNoEnElTextoPlano() throws Exception {
        servicio.enviar("ana@uni.edu.ec", MENSAJE);

        ArgumentCaptor<MimeMessage> enviado = ArgumentCaptor.forClass(MimeMessage.class);
        verify(remitente).send(enviado.capture());
        String html = CorreoDePrueba.html(enviado.getValue());
        String texto = CorreoDePrueba.texto(enviado.getValue());
        assertThat(html).doesNotContain("<script>")
                .contains("&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt; &amp; C&iacute;a")
                .contains("href=\"https://clubes.uni.edu.ec/a?b=1&amp;c=2\"");
        assertThat(texto).contains("Hola, <script>alert('x')</script> & Cía.")
                .contains("https://clubes.uni.edu.ec/a?b=1&c=2");
        assertThat(enviado.getValue().getSubject()).isEqualTo("TIPI 3.0: aviso para <script>alert('x')</script> & Cía");
    }

    @Test
    void unFalloDevuelveElResultadoSinLanzarLaExcepcion() {
        doThrow(new MailAuthenticationException(new AuthenticationFailedException(
                "535 5.7.8 Username and Password not accepted for " + USUARIO + " / " + CONTRASENA)))
                .when(remitente).send(any(MimeMessage.class));

        ResultadoEnvio resultado = servicio.enviar(List.of("ana@uni.edu.ec", "luis@uni.edu.ec"), MENSAJE);

        assertThat(resultado.enviados()).isZero();
        assertThat(resultado.destinatarios()).isEqualTo(2);
        assertThat(resultado.error()).isEqualTo("El servidor SMTP rechazó el usuario o la contraseña; revise "
                + "MAIL_USERNAME y MAIL_PASSWORD (código SMTP 535).");
        verify(remitente, times(1)).send(any(MimeMessage.class));
    }

    @Test
    void describeLosFallosDeConexionTiempoYTls() {
        doThrow(new MailSendException("Mail server connection failed",
                new MessagingException("Couldn't connect to host, port: smtp.uni.edu.ec, 587",
                        new ConnectException("Connection refused"))))
                .when(remitente).send(any(MimeMessage.class));
        assertThat(servicio.enviar("ana@uni.edu.ec", MENSAJE).error())
                .isEqualTo("No se pudo conectar con el servidor SMTP smtp.uni.edu.ec:587.");

        doThrow(new MailSendException("Mail server connection failed",
                new MessagingException("Exception reading response", new SocketTimeoutException("Read timed out"))))
                .when(remitente).send(any(MimeMessage.class));
        assertThat(servicio.enviar("ana@uni.edu.ec", MENSAJE).error())
                .isEqualTo("El servidor SMTP smtp.uni.edu.ec:587 no respondió en 10 segundos.");

        doThrow(new MailSendException("Mail server connection failed",
                new MessagingException("STARTTLS is required but host does not support STARTTLS")))
                .when(remitente).send(any(MimeMessage.class));
        assertThat(servicio.enviar("ana@uni.edu.ec", MENSAJE).error())
                .startsWith("No se pudo establecer la conexión cifrada con smtp.uni.edu.ec:587");
    }

    @Test
    void elRegistroNoContieneLaContrasenaNiElCuerpo() {
        servicio.enviar("ana@uni.edu.ec", MENSAJE);
        doThrow(new MailAuthenticationException("535 Authentication failed: " + CONTRASENA))
                .when(remitente).send(any(MimeMessage.class));
        servicio.enviar("luis@otro.ec", MENSAJE);

        List<String> lineas = registro.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
        assertThat(lineas).hasSize(2);
        assertThat(lineas.get(0)).contains("uni.edu.ec").contains("enviado");
        assertThat(lineas.get(1)).contains("otro.ec").contains("No se pudo enviar");
        assertThat(String.join("\n", lineas))
                .doesNotContain(CONTRASENA)
                .doesNotContain("ana@")
                .doesNotContain("luis@")
                .doesNotContain("Hola,")
                .doesNotContain("clubes.uni.edu.ec/a");
    }

    @Test
    void unaDireccionRechazadaNoDetieneLasDemas() {
        doThrow(new MailSendException("Failed messages",
                new jakarta.mail.SendFailedException("550 5.1.1 Invalid recipient")))
                .doNothing()
                .when(remitente).send(any(MimeMessage.class));

        ResultadoEnvio resultado = servicio.enviar(List.of("noexiste@uni.edu.ec", "ana@uni.edu.ec"), MENSAJE);

        assertThat(resultado.enviados()).isEqualTo(1);
        assertThat(resultado.error()).contains("dirección").contains("550");
    }

    private String destinatario(MimeMessage mensaje) {
        try {
            return ((InternetAddress) mensaje.getAllRecipients()[0]).getAddress();
        } catch (MessagingException e) {
            throw new IllegalStateException(e);
        }
    }
}
