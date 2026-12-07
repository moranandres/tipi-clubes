package ec.edu.ups.tipi.recuperacion;

import ec.edu.ups.tipi.correo.MensajeCorreo;
import ec.edu.ups.tipi.correo.ResultadoEnvio;
import ec.edu.ups.tipi.correo.ServicioCorreo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class NotificadorCorreo {

    static final String ASUNTO = "TIPI 3.0 - Recuperación de contraseña";

    private static final String TEXTO_PLANO = """
            Hola, {{nombre}}:

            Recibimos una solicitud para restablecer la contraseña de su cuenta en el sistema de gestión de clubes de robótica y programación TIPI 3.0.

            Para elegir una nueva contraseña, abra este enlace:
            {{enlace}}

            El enlace vence en {{minutos}} minutos y solo puede usarse una vez.

            Si usted no solicitó este cambio, ignore este mensaje; su contraseña actual seguirá funcionando.

            Este es un mensaje automático; por favor no responda.
            """;

    private static final String HTML = """
            <!DOCTYPE html>
            <html lang="es">
            <body style="font-family: Arial, sans-serif; color: #212529; line-height: 1.5;">
              <h2 style="color: #0d6efd; margin-bottom: 16px;">TIPI 3.0</h2>
              <p>Hola, {{nombre}}:</p>
              <p>Recibimos una solicitud para restablecer la contraseña de su cuenta en el sistema de gestión de clubes de robótica y programación TIPI 3.0.</p>
              <p>
                <a href="{{enlace}}" style="display: inline-block; padding: 10px 18px; background: #0d6efd; color: #ffffff; text-decoration: none; border-radius: 6px;">Restablecer contraseña</a>
              </p>
              <p>El enlace vence en {{minutos}} minutos y solo puede usarse una vez.</p>
              <p>Si el botón no funciona, copie este enlace en su navegador:<br><span style="word-break: break-all;">{{enlace}}</span></p>
              <p>Si usted no solicitó este cambio, ignore este mensaje; su contraseña actual seguirá funcionando.</p>
              <p style="font-size: 12px; color: #6c757d;">Este es un mensaje automático; por favor no responda.</p>
            </body>
            </html>
            """;

    private final ServicioCorreo servicio;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void enviarRecuperacion(CorreoRecuperacion correo) {
        ResultadoEnvio resultado = servicio.enviar(correo.destinatario(), mensaje(correo));
        if (resultado.todosEnviados()) {
            log.info("Correo de recuperación de contraseña enviado.");
        } else {
            log.warn("No se pudo enviar el correo de recuperación de contraseña: {}", resultado.error());
        }
    }

    static MensajeCorreo mensaje(CorreoRecuperacion correo) {
        return new MensajeCorreo(ASUNTO, TEXTO_PLANO, HTML, Map.of(
                "nombre", correo.nombre(),
                "enlace", correo.enlace(),
                "minutos", String.valueOf(correo.minutosValidez())));
    }
}
