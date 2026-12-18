package ec.edu.ups.tipi.auth.dto;

import ec.edu.ups.tipi.common.ClaveSegura;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CambiarPasswordRequest(
        @NotBlank(message = "La contraseña actual es obligatoria")
        @Size(max = 128, message = "Máximo 128 caracteres")
        String passwordActual,

        @NotBlank(message = "La contraseña nueva es obligatoria")
        @ClaveSegura
        String passwordNueva) {
}
