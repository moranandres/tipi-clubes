package ec.edu.ups.tipi.recursos.dto;

import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record DevolucionRecursoRequest(
        LocalDate fechaDevolucion,

        @Size(max = 255, message = "Máximo 255 caracteres")
        String novedad) {
}
