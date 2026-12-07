package ec.edu.ups.tipi.correo;

import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import javax.net.ssl.SSLException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.security.cert.CertificateException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

@Slf4j
@Service
public class ServicioCorreo {

    static final int MAXIMO_ERROR = 300;
    private static final Pattern MARCADOR = Pattern.compile("\\{\\{([A-Za-z][A-Za-z0-9]*)}}");
    private static final Pattern CODIGO_SMTP = Pattern.compile("^\\s*([2-5]\\d\\d)\\b");
    private static final Pattern SALTOS = Pattern.compile("[\\r\\n\\t]+");

    private final JavaMailSender mailSender;
    private final ConfiguracionCorreo configuracion;
    private final List<String> secretos;

    public ServicioCorreo(JavaMailSender mailSender, ConfiguracionCorreo configuracion,
                          @Value("${spring.mail.username:}") String usuario,
                          @Value("${spring.mail.password:}") String contrasena) {
        this.mailSender = mailSender;
        this.configuracion = configuracion;
        this.secretos = Stream.of(contrasena, usuario)
                .filter(valor -> valor != null && valor.length() >= 3)
                .toList();
    }

    public ResultadoEnvio enviar(String destinatario, MensajeCorreo mensaje) {
        return enviar(List.of(destinatario), mensaje);
    }

    public ResultadoEnvio enviar(Collection<String> destinatarios, MensajeCorreo mensaje) {
        List<String> lista = new ArrayList<>(destinatarios);
        if (lista.isEmpty()) {
            return new ResultadoEnvio(0, 0, null);
        }
        String asunto;
        String texto;
        String html;
        try {
            asunto = SALTOS.matcher(rellenar(mensaje.asunto(), mensaje.valores(), UnaryOperator.identity()))
                    .replaceAll(" ").strip();
            texto = rellenar(mensaje.textoPlano(), mensaje.valores(), UnaryOperator.identity());
            html = rellenar(mensaje.html(), mensaje.valores(), HtmlUtils::htmlEscape);
        } catch (IllegalArgumentException e) {
            log.error("No se pudo preparar el correo «{}»: {}", mensaje.asunto(), e.getMessage());
            return new ResultadoEnvio(lista.size(), 0, "No se pudo preparar el mensaje.");
        }
        int enviados = 0;
        String error = null;
        for (int indice = 0; indice < lista.size(); indice++) {
            String destinatario = lista.get(indice);
            String dominio = DireccionesCorreo.dominioDe(destinatario);
            try {
                MimeMessage mime = mailSender.createMimeMessage();
                MimeMessageHelper ayudante = new MimeMessageHelper(mime, true, "UTF-8");
                ayudante.setFrom(configuracion.getRemitente());
                ayudante.setTo(destinatario);
                ayudante.setSubject(asunto);
                ayudante.setText(texto, html);
                mailSender.send(mime);
                enviados++;
                log.info("Correo «{}» enviado a una dirección de {}.", asunto, dominio);
            } catch (MessagingException | RuntimeException e) {
                Fallo fallo = describir(e);
                error = fallo.mensaje();
                log.warn("No se pudo enviar el correo «{}» a una dirección de {}: {}", asunto, dominio, error);
                if (fallo.delServidor() && indice < lista.size() - 1) {
                    log.warn("Se omiten {} envíos más de «{}» porque el servidor SMTP no está disponible.",
                            lista.size() - indice - 1, asunto);
                    break;
                }
            }
        }
        return new ResultadoEnvio(lista.size(), enviados, error);
    }

    static String rellenar(String plantilla, Map<String, String> valores, UnaryOperator<String> escapar) {
        Matcher marcador = MARCADOR.matcher(plantilla);
        StringBuilder resultado = new StringBuilder();
        while (marcador.find()) {
            String clave = marcador.group(1);
            if (!valores.containsKey(clave)) {
                throw new IllegalArgumentException("falta el valor de «" + clave + "»");
            }
            marcador.appendReplacement(resultado, Matcher.quoteReplacement(escapar.apply(valores.get(clave))));
        }
        marcador.appendTail(resultado);
        return resultado.toString();
    }

    Fallo describir(Throwable error) {
        List<Throwable> cadena = cadena(error);
        String codigo = cadena.stream()
                .map(Throwable::getMessage)
                .filter(mensaje -> mensaje != null)
                .map(CODIGO_SMTP::matcher)
                .filter(Matcher::find)
                .map(coincidencia -> coincidencia.group(1))
                .findFirst()
                .orElse(null);
        String sufijo = codigo == null ? "" : " (código SMTP " + codigo + ")";
        Fallo fallo;
        if (hay(cadena, AuthenticationFailedException.class) || hay(cadena, MailAuthenticationException.class)
                || "535".equals(codigo) || "534".equals(codigo)) {
            fallo = new Fallo("El servidor SMTP rechazó el usuario o la contraseña; revise MAIL_USERNAME y MAIL_PASSWORD"
                    + sufijo + ".", true);
        } else if (hay(cadena, SocketTimeoutException.class) || contiene(cadena, "timed out")) {
            fallo = new Fallo("El servidor SMTP " + configuracion.servidorYPuerto() + " no respondió en "
                    + Math.max(1, configuracion.getTiempoEsperaMs() / 1000) + " segundos.", true);
        } else if (hay(cadena, SSLException.class) || hay(cadena, CertificateException.class)
                || contiene(cadena, "starttls")) {
            fallo = new Fallo("No se pudo establecer la conexión cifrada con " + configuracion.servidorYPuerto()
                    + ": revise el puerto, MAIL_SSL y MAIL_STARTTLS, y que el certificado corresponda al servidor"
                    + sufijo + ".", true);
        } else if (hay(cadena, UnknownHostException.class)) {
            fallo = new Fallo("No se encontró el servidor SMTP «" + configuracion.getServidor() + "».", true);
        } else if (hay(cadena, ConnectException.class) || contiene(cadena, "couldn't connect")) {
            fallo = new Fallo("No se pudo conectar con el servidor SMTP " + configuracion.servidorYPuerto() + ".", true);
        } else if (hay(cadena, SendFailedException.class) || hay(cadena, AddressException.class)) {
            fallo = new Fallo("El servidor SMTP rechazó la dirección del remitente o del destinatario" + sufijo + ".",
                    false);
        } else if (codigo != null) {
            fallo = new Fallo("El servidor SMTP rechazó el envío" + sufijo + ".", codigo.startsWith("4")
                    || "530".equals(codigo));
        } else {
            fallo = new Fallo("No se pudo enviar el correo (" + error.getClass().getSimpleName() + ").", false);
        }
        return new Fallo(ocultarSecretos(fallo.mensaje()), fallo.delServidor());
    }

    private String ocultarSecretos(String texto) {
        String resultado = texto;
        for (String secreto : secretos) {
            resultado = resultado.replace(secreto, "***");
        }
        return resultado.length() > MAXIMO_ERROR ? resultado.substring(0, MAXIMO_ERROR - 1) + "…" : resultado;
    }

    private static List<Throwable> cadena(Throwable origen) {
        Set<Throwable> vistos = Collections.newSetFromMap(new IdentityHashMap<>());
        List<Throwable> resultado = new ArrayList<>();
        Deque<Throwable> pendientes = new ArrayDeque<>();
        pendientes.add(origen);
        while (!pendientes.isEmpty() && resultado.size() < 30) {
            Throwable actual = pendientes.poll();
            if (actual == null || !vistos.add(actual)) {
                continue;
            }
            resultado.add(actual);
            if (actual.getCause() != null) {
                pendientes.add(actual.getCause());
            }
            if (actual instanceof MessagingException mensajeria && mensajeria.getNextException() != null) {
                pendientes.add(mensajeria.getNextException());
            }
            if (actual instanceof MailSendException envio) {
                pendientes.addAll(List.of(envio.getMessageExceptions()));
            }
        }
        return resultado;
    }

    private static boolean hay(List<Throwable> cadena, Class<? extends Throwable> tipo) {
        return cadena.stream().anyMatch(tipo::isInstance);
    }

    private static boolean contiene(List<Throwable> cadena, String texto) {
        return cadena.stream()
                .map(Throwable::getMessage)
                .anyMatch(mensaje -> mensaje != null && mensaje.toLowerCase(Locale.ROOT).contains(texto));
    }

    record Fallo(String mensaje, boolean delServidor) {
    }
}
