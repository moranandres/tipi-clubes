package ec.edu.ups.tipi.correo.dto;

import ec.edu.ups.tipi.correo.EstadoAviso;
import ec.edu.ups.tipi.correo.ModoSeguridad;

import java.time.Instant;

public record PruebaCorreoResponse(Long avisoId,
                                   String destinatario,
                                   EstadoAviso estado,
                                   String servidor,
                                   ModoSeguridad seguridad,
                                   Instant fecha) {
}
