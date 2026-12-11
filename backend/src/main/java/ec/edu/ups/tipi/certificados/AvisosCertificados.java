package ec.edu.ups.tipi.certificados;

import ec.edu.ups.tipi.correo.AvisoCorreo;
import ec.edu.ups.tipi.correo.AvisosCorreo;
import ec.edu.ups.tipi.correo.FormatoFechas;
import ec.edu.ups.tipi.correo.MensajeCorreo;
import ec.edu.ups.tipi.correo.PlantillaAviso;
import ec.edu.ups.tipi.instituciones.Institucion;
import ec.edu.ups.tipi.instituciones.InstitucionRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Component
public class AvisosCertificados {

    static final String RUTA_AUDITORIA = "/portal/auditoria?entidad=CERTIFICADO&accion=CERTIFICADO_HUELLA_ALTERADA"
            + "&registro=";
    private static final Locale ESPANOL = Locale.forLanguageTag("es-EC");

    private final AvisosCorreo avisos;
    private final CertificadoRepository certificados;
    private final InstitucionRepository instituciones;
    private final String frontendBaseUrl;

    public AvisosCertificados(AvisosCorreo avisos, CertificadoRepository certificados,
                              InstitucionRepository instituciones,
                              @Value("${tipi.frontend.base-url}") String frontendBaseUrl) {
        this.avisos = avisos;
        this.certificados = certificados;
        this.instituciones = instituciones;
        this.frontendBaseUrl = frontendBaseUrl.endsWith("/")
                ? frontendBaseUrl.substring(0, frontendBaseUrl.length() - 1) : frontendBaseUrl;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMPLETION, fallbackExecution = true)
    public void alDetectarAlteracion(CertificadoAlterado evento) {
        try {
            avisar(evento);
        } catch (RuntimeException e) {
            log.error("No se pudo procesar el aviso por correo del certificado alterado {}: {}",
                    evento.certificadoId(), e.getMessage(), e);
        }
    }

    Optional<AvisoCorreo> avisar(CertificadoAlterado evento) {
        Optional<Certificado> certificado = certificados.findById(evento.certificadoId());
        if (certificado.isEmpty()) {
            log.warn("No se envió el aviso del certificado alterado {} porque ya no existe.", evento.certificadoId());
            return Optional.empty();
        }
        return Optional.of(avisos.avisarCertificadoAlterado(evento.certificadoId(),
                mensaje(certificado.get(), evento)));
    }

    MensajeCorreo mensaje(Certificado certificado, CertificadoAlterado evento) {
        String institucion = instituciones.findById(certificado.getInstitucionId())
                .map(Institucion::getNombre)
                .orElse("Institución n.º " + certificado.getInstitucionId());
        return PlantillaAviso.crear(
                "TIPI 3.0: se detectó un certificado alterado",
                "Se detectó un certificado alterado",
                "El PDF guardado del certificado {{codigo}} ya no coincide con la huella SHA-256 registrada al "
                        + "emitirlo, así que el sistema no lo entregó.",
                List.of(new PlantillaAviso.Dato("Código de verificación", "{{codigo}}"),
                        new PlantillaAviso.Dato("Institución", "{{institucion}}"),
                        new PlantillaAviso.Dato("Intento de descarga", "{{momento}}"),
                        new PlantillaAviso.Dato("Usuario que intentó descargarlo", "{{usuario}}"),
                        new PlantillaAviso.Dato("Tamaño registrado", "{{tamanoRegistrado}}"),
                        new PlantillaAviso.Dato("Tamaño leído", "{{tamanoLeido}}")),
                "no entregue copias de este certificado y revise quién tuvo acceso al servidor de archivos. Para "
                        + "recuperar el PDF original, restaure un respaldo verificado en una base nueva y una "
                        + "carpeta vacía, sin tocar el sistema en uso, y copie desde allí solo este PDF. El detalle "
                        + "completo, con las dos huellas, está en la auditoría.",
                "Ver el intento en la auditoría",
                Map.of("codigo", certificado.getCodigoVerificacion(),
                        "institucion", institucion,
                        "momento", FormatoFechas.momento(evento.momento()),
                        "usuario", evento.identificadorUsuario() == null ? "Sin identificar"
                                : evento.identificadorUsuario(),
                        "tamanoRegistrado", bytes(evento.tamanoRegistrado()),
                        "tamanoLeido", bytes(evento.tamanoLeido()),
                        "enlace", frontendBaseUrl + RUTA_AUDITORIA + certificado.getId()));
    }

    private static String bytes(long cantidad) {
        return NumberFormat.getIntegerInstance(ESPANOL).format(cantidad) + " bytes";
    }
}
