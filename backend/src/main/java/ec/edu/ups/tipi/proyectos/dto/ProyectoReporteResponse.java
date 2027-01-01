package ec.edu.ups.tipi.proyectos.dto;

import ec.edu.ups.tipi.proyectos.EstadoProyecto;
import ec.edu.ups.tipi.proyectos.TipoProyecto;

import java.time.LocalDate;

public record ProyectoReporteResponse(Long id, Long clubId, String titulo, TipoProyecto tipo, EstadoProyecto estado,
                                      String docenteNombre, LocalDate fechaInicio, LocalDate fechaFinPrevista,
                                      LocalDate fechaFinalizacion) {
}
