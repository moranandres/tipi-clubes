package ec.edu.ups.tipi.recursos.dto;

import ec.edu.ups.tipi.clubes.Club;
import ec.edu.ups.tipi.clubes.EstadoClub;
import ec.edu.ups.tipi.recursos.AsignacionRecurso;
import ec.edu.ups.tipi.recursos.EstadoRecurso;
import ec.edu.ups.tipi.recursos.Recurso;
import ec.edu.ups.tipi.recursos.TipoRecurso;

import java.time.LocalDate;

public record AsignacionRecursoResponse(Long id, Long recursoId, String recursoCodigo, String recursoNombre,
                                        TipoRecurso recursoTipo, EstadoRecurso recursoEstado, Long institucionId,
                                        String institucionNombre, Long clubId, String clubNombre,
                                        EstadoClub clubEstado, int cantidad, LocalDate fechaEntrega,
                                        LocalDate fechaDevolucion, String novedadDevolucion) {

    public static AsignacionRecursoResponse de(AsignacionRecurso a, Recurso recurso, String institucionNombre,
                                               Club club) {
        return new AsignacionRecursoResponse(a.getId(), recurso.getId(), recurso.getCodigo(), recurso.getNombre(),
                recurso.getTipo(), recurso.getEstado(), a.getInstitucionId(), institucionNombre, a.getClubId(),
                club == null ? null : club.getNombre(), club == null ? null : club.getEstado(), a.getCantidad(),
                a.getFechaEntrega(), a.getFechaDevolucion(), a.getNovedadDevolucion());
    }
}
