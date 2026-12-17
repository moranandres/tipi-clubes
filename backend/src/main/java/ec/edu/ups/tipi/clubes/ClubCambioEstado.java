package ec.edu.ups.tipi.clubes;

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
@Table(name = "club_cambios_estado")
@Getter
public class ClubCambioEstado {

    @Id
    private Long id;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado_anterior", nullable = false, length = 20)
    private EstadoClub estadoAnterior;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado_nuevo", nullable = false, length = 20)
    private EstadoClub estadoNuevo;

    @Column(length = 255)
    private String motivo;

    @Column(name = "registrado_por")
    private Long registradoPor;

    @Column(name = "fecha_registro", nullable = false)
    private Instant fechaRegistro;
}
