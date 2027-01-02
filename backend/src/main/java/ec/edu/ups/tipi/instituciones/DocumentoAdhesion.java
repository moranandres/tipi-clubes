package ec.edu.ups.tipi.instituciones;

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
import java.time.LocalDate;

@Entity
@Table(name = "institucion_documentos_adhesion")
@Getter @Setter
public class DocumentoAdhesion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "institucion_id", nullable = false, updatable = false)
    private Long institucionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private TipoDocumentoAdhesion tipo;

    @Column(nullable = false, length = 150, updatable = false)
    private String referencia;

    @Column(name = "fecha_documento", nullable = false, updatable = false)
    private LocalDate fechaDocumento;

    @Column(name = "archivo_ruta", length = 500)
    private String archivoRuta;

    @Column(name = "archivo_nombre", nullable = false, length = 150, updatable = false)
    private String archivoNombre;

    @Column(name = "archivo_tipo", nullable = false, length = 50, updatable = false)
    private String archivoTipo;

    @Column(name = "archivo_tamano", nullable = false, updatable = false)
    private Long archivoTamano;

    @Column(name = "archivo_hash", nullable = false, length = 64, updatable = false)
    private String archivoHash;

    @Column(name = "registrado_por", nullable = false, updatable = false)
    private Long registradoPor;

    @Column(name = "fecha_registro", nullable = false, updatable = false)
    private Instant fechaRegistro = Instant.now();

    @Column(name = "motivo_retiro", length = 500)
    private String motivoRetiro;

    @Column(name = "retirado_por")
    private Long retiradoPor;

    @Column(name = "fecha_retiro")
    private Instant fechaRetiro;
}
