package ec.edu.ups.tipi.reportes;

import java.time.LocalDateTime;
import java.util.List;

public record DocumentoReporte(String titulo, List<String> encabezado, List<SeccionReporte> secciones,
                               LocalDateTime generadoEn) {

    public DocumentoReporte {
        if (titulo == null || titulo.isBlank()) {
            throw new IllegalArgumentException("El documento necesita un título.");
        }
        if (secciones == null || secciones.isEmpty()) {
            throw new IllegalArgumentException("El documento necesita al menos una sección.");
        }
        if (generadoEn == null) {
            throw new IllegalArgumentException("Indique la fecha de generación del documento.");
        }
        encabezado = encabezado == null ? List.of() : List.copyOf(encabezado);
        secciones = List.copyOf(secciones);
    }
}
