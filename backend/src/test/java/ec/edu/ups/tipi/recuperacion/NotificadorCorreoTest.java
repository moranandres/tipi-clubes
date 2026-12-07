package ec.edu.ups.tipi.recuperacion;

import ec.edu.ups.tipi.correo.ConfiguracionCorreo;
import ec.edu.ups.tipi.correo.CorreoPropiedades;
import ec.edu.ups.tipi.correo.ServicioCorreo;
import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.util.HtmlUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NotificadorCorreoTest {

    private static final CorreoRecuperacion CORREO = new CorreoRecuperacion("docente@uni.edu.ec", "José <Ñandú>",
            "https://clubes.uni.edu.ec/restablecer#token=abc&x=1", 30);

    @Test
    void laRecuperacionSigueEnviandoElMismoTextoYElMismoHtml() throws Exception {
        JavaMailSender remitente = remitenteSimulado();
        NotificadorCorreo notificador = new NotificadorCorreo(servicio(remitente));

        notificador.enviarRecuperacion(CORREO);

        ArgumentCaptor<MimeMessage> enviado = ArgumentCaptor.forClass(MimeMessage.class);
        verify(remitente).send(enviado.capture());
        MimeMessage mensaje = enviado.getValue();
        assertThat(mensaje.getSubject()).isEqualTo("TIPI 3.0 - Recuperación de contraseña");
        assertThat(((InternetAddress) mensaje.getAllRecipients()[0]).getAddress()).isEqualTo("docente@uni.edu.ec");
        assertThat(((InternetAddress) mensaje.getFrom()[0]).getAddress()).isEqualTo("no-responder@uni.edu.ec");
        assertThat(parte(mensaje, "text/plain")).isEqualTo(textoAnterior(CORREO));
        assertThat(parte(mensaje, "text/html")).isEqualTo(htmlAnterior(CORREO));
    }

    @Test
    void sigueSiendoAsincronoYDespuesDelCommit() throws Exception {
        var metodo = NotificadorCorreo.class.getMethod("enviarRecuperacion", CorreoRecuperacion.class);

        assertThat(metodo.isAnnotationPresent(Async.class)).isTrue();
        assertThat(metodo.getAnnotation(TransactionalEventListener.class).phase())
                .isEqualTo(TransactionPhase.AFTER_COMMIT);
    }

    @Test
    void unFalloDelServidorNoSePropaga() {
        JavaMailSender remitente = remitenteSimulado();
        doThrow(new MailSendException("Mail server connection failed")).when(remitente).send(any(MimeMessage.class));

        assertThatCode(() -> new NotificadorCorreo(servicio(remitente)).enviarRecuperacion(CORREO))
                .doesNotThrowAnyException();
    }

    private static ServicioCorreo servicio(JavaMailSender remitente) {
        ConfiguracionCorreo configuracion = new ConfiguracionCorreo("localhost", 1025, false, false, false, 5000,
                new CorreoPropiedades("TIPI 3.0 <no-responder@uni.edu.ec>", List.of(), "0 0 8 * * *"));
        return new ServicioCorreo(remitente, configuracion, "", "");
    }

    private static JavaMailSender remitenteSimulado() {
        JavaMailSender remitente = mock(JavaMailSender.class);
        when(remitente.createMimeMessage()).thenAnswer(i -> new MimeMessage(Session.getInstance(new Properties())));
        return remitente;
    }

    private static String parte(Part raiz, String tipo) throws Exception {
        if (raiz instanceof MimeMessage mime) {
            mime.saveChanges();
        }
        List<Part> pendientes = new ArrayList<>(List.of(raiz));
        while (!pendientes.isEmpty()) {
            Part actual = pendientes.remove(0);
            Object contenido = actual.getContent();
            if (contenido instanceof Multipart multiparte) {
                for (int indice = 0; indice < multiparte.getCount(); indice++) {
                    BodyPart hija = multiparte.getBodyPart(indice);
                    pendientes.add(hija);
                }
            } else if (actual.isMimeType(tipo)) {
                return (String) contenido;
            }
        }
        throw new AssertionError("Falta la parte " + tipo);
    }

    private static String textoAnterior(CorreoRecuperacion correo) {
        return """
                Hola, %s:

                Recibimos una solicitud para restablecer la contraseña de su cuenta en el sistema de gestión de clubes de robótica y programación TIPI 3.0.

                Para elegir una nueva contraseña, abra este enlace:
                %s

                El enlace vence en %d minutos y solo puede usarse una vez.

                Si usted no solicitó este cambio, ignore este mensaje; su contraseña actual seguirá funcionando.

                Este es un mensaje automático; por favor no responda.
                """.formatted(correo.nombre(), correo.enlace(), correo.minutosValidez());
    }

    private static String htmlAnterior(CorreoRecuperacion correo) {
        String nombre = HtmlUtils.htmlEscape(correo.nombre());
        String enlace = HtmlUtils.htmlEscape(correo.enlace());
        return """
                <!DOCTYPE html>
                <html lang="es">
                <body style="font-family: Arial, sans-serif; color: #212529; line-height: 1.5;">
                  <h2 style="color: #0d6efd; margin-bottom: 16px;">TIPI 3.0</h2>
                  <p>Hola, %s:</p>
                  <p>Recibimos una solicitud para restablecer la contraseña de su cuenta en el sistema de gestión de clubes de robótica y programación TIPI 3.0.</p>
                  <p>
                    <a href="%s" style="display: inline-block; padding: 10px 18px; background: #0d6efd; color: #ffffff; text-decoration: none; border-radius: 6px;">Restablecer contraseña</a>
                  </p>
                  <p>El enlace vence en %d minutos y solo puede usarse una vez.</p>
                  <p>Si el botón no funciona, copie este enlace en su navegador:<br><span style="word-break: break-all;">%s</span></p>
                  <p>Si usted no solicitó este cambio, ignore este mensaje; su contraseña actual seguirá funcionando.</p>
                  <p style="font-size: 12px; color: #6c757d;">Este es un mensaje automático; por favor no responda.</p>
                </body>
                </html>
                """.formatted(nombre, enlace, correo.minutosValidez(), enlace);
    }
}
