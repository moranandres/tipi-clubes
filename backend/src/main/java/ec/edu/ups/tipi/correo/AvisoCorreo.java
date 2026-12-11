package ec.edu.ups.tipi.correo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

@Entity
@Immutable
@Table(name = "avisos_correo")
@Getter @Setter
public class AvisoCorreo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 25, updatable = false)
    private TipoAviso tipo;

    @Column(name = "respaldo_id", updatable = false)
    private Long respaldoId;

    @Column(name = "certificado_id", updatable = false)
    private Long certificadoId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private EstadoAviso estado;

    @Column(nullable = false, updatable = false)
    private int destinatarios;

    @Column(nullable = false, updatable = false)
    private int enviados;

    @Column(name = "mensaje_error", length = 300, updatable = false)
    private String mensajeError;

    @Column(name = "solicitado_por", updatable = false)
    private Long solicitadoPor;

    @Column(nullable = false, updatable = false)
    private Instant fecha;

    public static AvisoCorreo nuevo(TipoAviso tipo, Long respaldoId, EstadoAviso estado, int destinatarios,
                                    int enviados, String mensajeError, Long solicitadoPor, Instant fecha) {
        return nuevo(tipo, respaldoId, null, estado, destinatarios, enviados, mensajeError, solicitadoPor, fecha);
    }

    public static AvisoCorreo nuevo(TipoAviso tipo, Long respaldoId, Long certificadoId, EstadoAviso estado,
                                    int destinatarios, int enviados, String mensajeError, Long solicitadoPor,
                                    Instant fecha) {
        AvisoCorreo aviso = new AvisoCorreo();
        aviso.setTipo(tipo);
        aviso.setRespaldoId(respaldoId);
        aviso.setCertificadoId(certificadoId);
        aviso.setEstado(estado);
        aviso.setDestinatarios(destinatarios);
        aviso.setEnviados(enviados);
        aviso.setMensajeError(mensajeError);
        aviso.setSolicitadoPor(solicitadoPor);
        aviso.setFecha(fecha);
        return aviso;
    }
}
