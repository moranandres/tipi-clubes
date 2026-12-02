package ec.edu.ups.tipi.reportes;

public record SeccionReporte(String titulo, TablaReporte tabla) {

    public SeccionReporte {
        if (titulo == null || titulo.isBlank()) {
            throw new IllegalArgumentException("La sección necesita un título.");
        }
        if (tabla == null) {
            throw new IllegalArgumentException("La sección necesita una tabla.");
        }
    }
}
