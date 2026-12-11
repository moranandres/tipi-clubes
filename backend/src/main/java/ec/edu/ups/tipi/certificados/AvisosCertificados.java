package ec.edu.ups.tipi.certificados;

import ec.edu.ups.tipi.correo.AvisoCorreo;
import ec.edu.ups.tipi.correo.AvisosCorreo;
import ec.edu.ups.tipi.correo.FormatoFechas;
import ec.edu.ups.tipi.correo.MensajeCorreo;
import ec.edu.ups.tipi.correo.PlantillaAviso;
import ec.edu.ups.tipi.correo.TipoAviso;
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
    static final String RUTA_AUDITORIA_SIN_ARCHIVO = "/portal/auditoria?entidad=CERTIFICADO"
            + "&accion=CERTIFICADO_ARCHIVO_NO_DISPONIBLE&registro=";
    static final String RECUPERAR_DESDE_RESPALDO = "Para recuperar el PDF original, restaure un respaldo verificado "
            + "en una base nueva y una carpeta vacía, sin tocar el sistema en uso, y copie desde allí solo este PDF.";
    static final String EMITIR_DE_NUEVO = "Si ningún respaldo tiene este PDF, por ejemplo porque se emitió después del "
            + "último, anule el certificado con un motivo y emita uno nuevo, que tendrá otro código de verificación y "
            + "la fecha de hoy.";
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

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMPLETION, fallbackExecution = true)
    public void alFaltarElArchivo(CertificadoSinArchivo evento) {
        try {
            avisar(evento);
        } catch (RuntimeException e) {
            log.error("No se pudo procesar el aviso por correo del PDF que falta del certificado {}: {}",
                    evento.certificadoId(), e.getMessage(), e);
        }
    }

    Optional<AvisoCorreo> avisar(CertificadoAlterado evento) {
        return certificado(evento.certificadoId(), "del certificado alterado").map(certificado ->
                avisos.avisarCertificado(TipoAviso.CERTIFICADO_ALTERADO, certificado.getId(),
                        mensaje(certificado, evento)));
    }

    Optional<AvisoCorreo> avisar(CertificadoSinArchivo evento) {
        return certificado(evento.certificadoId(), "del PDF que falta del certificado").map(certificado ->
                avisos.avisarCertificado(TipoAviso.CERTIFICADO_SIN_ARCHIVO, certificado.getId(),
                        mensaje(certificado, evento)));
    }

    MensajeCorreo mensaje(Certificado certificado, CertificadoAlterado evento) {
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
                "no entregue copias de este certificado y revise quién tuvo acceso al servidor de archivos. "
                        + RECUPERAR_DESDE_RESPALDO + " El detalle completo, con las dos huellas, está en la auditoría.",
                "Ver el intento en la auditoría",
                Map.of("codigo", certificado.getCodigoVerificacion(),
                        "institucion", institucion(certificado),
                        "momento", FormatoFechas.momento(evento.momento()),
                        "usuario", usuario(evento.identificadorUsuario()),
                        "tamanoRegistrado", bytes(evento.tamanoRegistrado()),
                        "tamanoLeido", bytes(evento.tamanoLeido()),
                        "enlace", frontendBaseUrl + RUTA_AUDITORIA + certificado.getId()));
    }

    MensajeCorreo mensaje(Certificado certificado, CertificadoSinArchivo evento) {
        return PlantillaAviso.crear(
                "TIPI 3.0: falta el PDF de un certificado",
                "Falta el PDF de un certificado",
                "El PDF guardado del certificado vigente {{codigo}} ya no está en el servidor de archivos, así que "
                        + "el sistema no pudo entregarlo.",
                List.of(new PlantillaAviso.Dato("Código de verificación", "{{codigo}}"),
                        new PlantillaAviso.Dato("Institución", "{{institucion}}"),
                        new PlantillaAviso.Dato("Intento de descarga", "{{momento}}"),
                        new PlantillaAviso.Dato("Usuario que intentó descargarlo", "{{usuario}}")),
                "revise quién tuvo acceso al servidor de archivos. " + RECUPERAR_DESDE_RESPALDO + " "
                        + EMITIR_DE_NUEVO + " El intento quedó registrado en la auditoría.",
                "Ver el intento en la auditoría",
                Map.of("codigo", certificado.getCodigoVerificacion(),
                        "institucion", institucion(certificado),
                        "momento", FormatoFechas.momento(evento.momento()),
                        "usuario", usuario(evento.identificadorUsuario()),
                        "enlace", frontendBaseUrl + RUTA_AUDITORIA_SIN_ARCHIVO + certificado.getId()));
    }

    private Optional<Certificado> certificado(Long id, String descripcion) {
        Optional<Certificado> certificado = certificados.findById(id);
        if (certificado.isEmpty()) {
            log.warn("No se envió el aviso {} {} porque ya no existe.", descripcion, id);
        }
        return certificado;
    }

    private String institucion(Certificado certificado) {
        return instituciones.findById(certificado.getInstitucionId())
                .map(Institucion::getNombre)
                .orElse("Institución n.º " + certificado.getInstitucionId());
    }

    private static String usuario(String identificador) {
        return identificador == null ? "Sin identificar" : identificador;
    }

    private static String bytes(long cantidad) {
        return NumberFormat.getIntegerInstance(ESPANOL).format(cantidad) + " bytes";
    }
}
