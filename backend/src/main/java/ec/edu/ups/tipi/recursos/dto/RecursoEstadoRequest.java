package ec.edu.ups.tipi.recursos.dto;

import ec.edu.ups.tipi.recursos.EstadoRecurso;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RecursoEstadoRequest(
        @NotNull(message = "El estado es obligatorio")
        EstadoRecurso estado,

        @Size(max = 255, message = "Máximo 255 caracteres")
        String novedad) {
}
