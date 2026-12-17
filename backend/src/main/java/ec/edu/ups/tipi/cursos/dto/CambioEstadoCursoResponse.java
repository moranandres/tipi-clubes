package ec.edu.ups.tipi.cursos.dto;

import ec.edu.ups.tipi.cursos.EstadoCurso;

import java.time.Instant;

public record CambioEstadoCursoResponse(
        Long id, EstadoCurso estadoAnterior, EstadoCurso estadoNuevo, String motivo, String registradoPorNombre,
        Instant fecha) implements CambioEstadoCursoVista {
}
