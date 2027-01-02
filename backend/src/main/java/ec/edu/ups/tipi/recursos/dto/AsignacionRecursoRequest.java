package ec.edu.ups.tipi.recursos.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record AsignacionRecursoRequest(
        @NotNull(message = "El recurso es obligatorio")
        Long recursoId,

        @NotNull(message = "La institución es obligatoria")
        Long institucionId,

        Long clubId,

        @NotNull(message = "La cantidad es obligatoria")
        @Min(value = 1, message = "La cantidad debe ser al menos 1")
        Integer cantidad,

        LocalDate fechaEntrega) {
}
