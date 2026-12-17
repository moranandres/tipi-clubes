package ec.edu.ups.tipi.clubes.dto;

import ec.edu.ups.tipi.clubes.EstadoClub;

import java.time.Instant;

public record CambioEstadoClubMinimaResponse(
        Long id, EstadoClub estadoAnterior, EstadoClub estadoNuevo, Instant fecha)
        implements CambioEstadoClubVista {
}
