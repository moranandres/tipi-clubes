package ec.edu.ups.tipi.recursos.dto;

import ec.edu.ups.tipi.recursos.EstadoRecurso;
import ec.edu.ups.tipi.recursos.Recurso;
import ec.edu.ups.tipi.recursos.TipoRecurso;

public record RecursoResponse(Long id, String codigo, TipoRecurso tipo, String nombre, String descripcion,
                              int cantidadTotal, long asignadas, long disponibles, long noDisponibles,
                              String ubicacion, EstadoRecurso estado, String novedad) {

    public static RecursoResponse de(Recurso r, long asignadas) {
        long libres = r.getCantidadTotal() - asignadas;
        boolean operativo = r.getEstado() == EstadoRecurso.OPERATIVO;
        return new RecursoResponse(r.getId(), r.getCodigo(), r.getTipo(), r.getNombre(), r.getDescripcion(),
                r.getCantidadTotal(), asignadas, operativo ? libres : 0, operativo ? 0 : libres,
                r.getUbicacion(), r.getEstado(), r.getNovedad());
    }
}
