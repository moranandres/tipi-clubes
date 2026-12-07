package ec.edu.ups.tipi.correo;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Getter
@Component
public class ConfiguracionCorreo {

    public static final String MENSAJE_SSL_Y_STARTTLS = "MAIL_SSL y MAIL_STARTTLS no pueden estar los dos en true: "
            + "use MAIL_SSL=true con el puerto 465 o MAIL_STARTTLS=true con el puerto 587.";

    private final String servidor;
    private final int puerto;
    private final boolean autenticacion;
    private final boolean ssl;
    private final boolean starttls;
    private final int tiempoEsperaMs;
    private final String remitente;

    public ConfiguracionCorreo(@Value("${spring.mail.host:}") String servidor,
                               @Value("${spring.mail.port:25}") int puerto,
                               @Value("${spring.mail.properties.mail.smtp.auth:false}") boolean autenticacion,
                               @Value("${spring.mail.properties.mail.smtp.ssl.enable:false}") boolean ssl,
                               @Value("${spring.mail.properties.mail.smtp.starttls.enable:false}") boolean starttls,
                               @Value("${spring.mail.properties.mail.smtp.timeout:5000}") int tiempoEsperaMs,
                               CorreoPropiedades propiedades) {
        if (ssl && starttls) {
            throw new IllegalStateException(MENSAJE_SSL_Y_STARTTLS);
        }
        this.servidor = servidor == null ? "" : servidor.trim();
        this.puerto = puerto;
        this.autenticacion = autenticacion;
        this.ssl = ssl;
        this.starttls = starttls;
        this.tiempoEsperaMs = tiempoEsperaMs;
        this.remitente = propiedades.remitente();
    }

    public ModoSeguridad seguridad() {
        if (ssl) {
            return ModoSeguridad.TLS;
        }
        return starttls ? ModoSeguridad.STARTTLS : ModoSeguridad.NINGUNO;
    }

    public String servidorYPuerto() {
        return servidor + ":" + puerto;
    }
}
