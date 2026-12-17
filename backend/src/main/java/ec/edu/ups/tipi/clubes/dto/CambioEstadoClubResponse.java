package ec.edu.ups.tipi.clubes.dto;

import ec.edu.ups.tipi.clubes.EstadoClub;

import java.time.Instant;

public record CambioEstadoClubResponse(
        Long id, EstadoClub estadoAnterior, EstadoClub estadoNuevo, String motivo, String registradoPorNombre,
        Instant fecha) implements CambioEstadoClubVista {
}
