package ec.edu.ups.tipi.instituciones.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

public record DocumentoAdhesionRequest(
        @NotBlank(message = "Indique el tipo: CONVENIO, CARTA_COMPROMISO, ACTA, OFICIO u OTRO")
        @Pattern(regexp = "CONVENIO|CARTA_COMPROMISO|ACTA|OFICIO|OTRO",
                message = "El tipo debe ser CONVENIO, CARTA_COMPROMISO, ACTA, OFICIO u OTRO")
        String tipo,

        @NotBlank(message = "Indique la referencia del documento")
        @Size(max = 150, message = "Máximo 150 caracteres")
        String referencia,

        @NotNull(message = "Indique la fecha del documento")
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        LocalDate fechaDocumento) {
}
