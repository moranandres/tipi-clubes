package ec.edu.ups.tipi.correo;

import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

final class CorreoDePrueba {

    static final String REMITENTE = "TIPI 3.0 <no-responder@uni.edu.ec>";

    private CorreoDePrueba() {
    }

    static JavaMailSender remitenteSimulado() {
        JavaMailSender remitente = mock(JavaMailSender.class);
        when(remitente.createMimeMessage()).thenAnswer(invocacion -> new MimeMessage(Session.getInstance(new Properties())));
        return remitente;
    }

    static ConfiguracionCorreo configuracion() {
        return new ConfiguracionCorreo("smtp.uni.edu.ec", 587, true, false, true, 10000,
                new CorreoPropiedades(REMITENTE, List.of(), "0 0 8 * * *"));
    }

    static String texto(MimeMessage mensaje) throws Exception {
        return parte(mensaje, "text/plain");
    }

    static String html(MimeMessage mensaje) throws Exception {
        return parte(mensaje, "text/html");
    }

    private static String parte(Part parte, String tipo) throws Exception {
        if (parte instanceof MimeMessage mime) {
            mime.saveChanges();
        }
        List<Part> pendientes = new ArrayList<>(List.of(parte));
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
        throw new AssertionError("El mensaje no tiene la parte " + tipo);
    }
}
