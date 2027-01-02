package ec.edu.ups.tipi.recursos;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "asignaciones_recursos")
@Getter @Setter
public class AsignacionRecurso {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "recurso_id", nullable = false, updatable = false)
    private Long recursoId;

    @Column(name = "institucion_id", nullable = false, updatable = false)
    private Long institucionId;

    @Column(name = "club_id", updatable = false)
    private Long clubId;

    @Column(nullable = false, updatable = false)
    private Integer cantidad;

    @Column(name = "fecha_entrega", nullable = false, updatable = false)
    private LocalDate fechaEntrega;

    @Column(name = "registrado_por", nullable = false, updatable = false)
    private Long registradoPor;

    @Column(name = "fecha_registro", nullable = false, updatable = false)
    private Instant fechaRegistro = Instant.now();

    @Column(name = "fecha_devolucion")
    private LocalDate fechaDevolucion;

    @Column(name = "novedad_devolucion", length = 255)
    private String novedadDevolucion;

    @Column(name = "devolucion_registrada_por")
    private Long devolucionRegistradaPor;
}
