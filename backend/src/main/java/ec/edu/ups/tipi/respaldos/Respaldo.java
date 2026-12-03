package ec.edu.ups.tipi.respaldos;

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

import java.time.Instant;

@Entity
@Table(name = "respaldos")
@Getter @Setter
public class Respaldo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "nombre_archivo", nullable = false, unique = true, length = 60, updatable = false)
    private String nombreArchivo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12, updatable = false)
    private OrigenRespaldo origen;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private EstadoRespaldo estado;

    @Column(name = "usuario_id", updatable = false)
    private Long usuarioId;

    @Column(nullable = false, updatable = false)
    private Instant inicio;

    private Instant fin;

    @Column(name = "tamano_bytes")
    private Long tamanoBytes;

    @Column(length = 64)
    private String sha256;

    @Column(name = "version_esquema", length = 50)
    private String versionEsquema;

    @Column(name = "cantidad_archivos")
    private Integer cantidadArchivos;

    @Column(name = "huella_clave", nullable = false, length = 16, updatable = false)
    private String huellaClave;

    @Column(name = "mensaje_error", length = 300)
    private String mensajeError;

    @Column(name = "verificado_en")
    private Instant verificadoEn;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private ResultadoVerificacion verificacion;

    @Column(name = "verificacion_mensaje", length = 300)
    private String verificacionMensaje;
}
