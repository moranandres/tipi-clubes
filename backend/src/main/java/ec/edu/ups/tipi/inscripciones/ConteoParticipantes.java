package ec.edu.ups.tipi.inscripciones;

import ec.edu.ups.tipi.estudiantes.CursoEducativo;

public record ConteoParticipantes(Long institucionId, Long clubId, CursoEducativo curso, long inscripciones,
                                  long estudiantes) {
}
