package ec.edu.ups.tipi.recursos.dto;

import ec.edu.ups.tipi.recursos.TipoRecurso;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RecursoRequest(
        @NotBlank(message = "El código es obligatorio")
        @Size(max = 30, message = "Máximo 30 caracteres")
        String codigo,

        @NotNull(message = "El tipo es obligatorio")
        TipoRecurso tipo,

        @NotBlank(message = "El nombre es obligatorio")
        @Size(max = 150, message = "Máximo 150 caracteres")
        String nombre,

        @Size(max = 255, message = "Máximo 255 caracteres")
        String descripcion,

        @NotNull(message = "La cantidad total es obligatoria")
        @Min(value = 1, message = "La cantidad total debe ser al menos 1")
        @Max(value = 9999, message = "La cantidad total no puede superar 9999")
        Integer cantidadTotal,

        @NotBlank(message = "La ubicación es obligatoria")
        @Size(max = 150, message = "Máximo 150 caracteres")
        String ubicacion) {
}
