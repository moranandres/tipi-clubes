package ec.edu.ups.tipi.cursos;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

@Entity
@Immutable
@Table(name = "curso_cambios_estado")
@Getter
public class CursoCambioEstado {

    @Id
    private Long id;

    @Column(name = "curso_id", nullable = false)
    private Long cursoId;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado_anterior", nullable = false, length = 15)
    private EstadoCurso estadoAnterior;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado_nuevo", nullable = false, length = 15)
    private EstadoCurso estadoNuevo;

    @Column(length = 255)
    private String motivo;

    @Column(name = "registrado_por")
    private Long registradoPor;

    @Column(name = "fecha_registro", nullable = false)
    private Instant fechaRegistro;
}
