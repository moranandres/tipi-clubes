package ec.edu.ups.tipi.usuarios.dto;

import ec.edu.ups.tipi.common.ClaveSegura;
import jakarta.validation.constraints.NotBlank;

public record PasswordTemporalRequest(
        @NotBlank(message = "La contraseña temporal es obligatoria")
        @ClaveSegura
        String passwordTemporal) {
}
