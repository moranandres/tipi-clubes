package ec.edu.ups.tipi.cursos.dto;

import ec.edu.ups.tipi.cursos.EstadoCurso;

import java.time.Instant;

public record CambioEstadoCursoMinimaResponse(
        Long id, EstadoCurso estadoAnterior, EstadoCurso estadoNuevo, Instant fecha)
        implements CambioEstadoCursoVista {
}
