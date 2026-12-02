package ec.edu.ups.tipi.reportes;

import org.springframework.http.MediaType;

public enum FormatoReporte {

    PDF(MediaType.APPLICATION_PDF, "pdf"),
    XLSX(MediaType.parseMediaType(FormatoReporte.TIPO_XLSX), "xlsx");

    public static final String TIPO_XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final MediaType tipo;
    private final String extension;

    FormatoReporte(MediaType tipo, String extension) {
        this.tipo = tipo;
        this.extension = extension;
    }

    public MediaType tipo() {
        return tipo;
    }

    public String extension() {
        return extension;
    }
}
