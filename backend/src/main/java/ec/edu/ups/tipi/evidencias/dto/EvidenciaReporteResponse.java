package ec.edu.ups.tipi.evidencias.dto;

import ec.edu.ups.tipi.evidencias.EstadoEvidencia;
import ec.edu.ups.tipi.evidencias.TipoEvidencia;

import java.time.LocalDate;

public record EvidenciaReporteResponse(Long id, Long clubId, String actividadTema, LocalDate fechaEvidencia,
                                       TipoEvidencia tipo, EstadoEvidencia estado, String titulo, String descripcion,
                                       String responsableNombre, String url, String archivoNombre,
                                       boolean archivoEliminado) {

    public EvidenciaReporteResponse sinTextosReservados() {
        return new EvidenciaReporteResponse(id, clubId, actividadTema, fechaEvidencia, tipo, estado, titulo, null,
                responsableNombre, url, null, archivoEliminado);
    }
}
