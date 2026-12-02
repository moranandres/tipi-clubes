package ec.edu.ups.tipi.reportes;

public record ColumnaReporte(String titulo, float ancho, Alineacion alineacion) {

    public enum Alineacion {
        IZQUIERDA, CENTRO, DERECHA
    }

    public ColumnaReporte {
        if (titulo == null || titulo.isBlank()) {
            throw new IllegalArgumentException("La columna necesita un título.");
        }
        if (ancho <= 0) {
            throw new IllegalArgumentException("El ancho relativo de la columna debe ser positivo.");
        }
        if (alineacion == null) {
            alineacion = Alineacion.IZQUIERDA;
        }
    }

    public static ColumnaReporte texto(String titulo, float ancho) {
        return new ColumnaReporte(titulo, ancho, Alineacion.IZQUIERDA);
    }

    public static ColumnaReporte centrada(String titulo, float ancho) {
        return new ColumnaReporte(titulo, ancho, Alineacion.CENTRO);
    }

    public static ColumnaReporte numerica(String titulo, float ancho) {
        return new ColumnaReporte(titulo, ancho, Alineacion.DERECHA);
    }
}
