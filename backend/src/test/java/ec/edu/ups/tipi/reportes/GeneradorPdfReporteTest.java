package ec.edu.ups.tipi.reportes;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GeneradorPdfReporteTest {

    private final GeneradorPdfReporte generador = new GeneradorPdfReporte();

    @Test
    void paginaLasTablasLargasYConservaTildesYPie() throws Exception {
        List<List<Object>> filas = new ArrayList<>();
        for (int i = 1; i <= 120; i++) {
            filas.add(Arrays.asList("Club de robótica número " + i + " con un nombre bastante largo para envolver",
                    LocalDate.of(2026, 9, 1).plusDays(i % 30), new Porcentaje(i % 101), (long) i, null));
        }
        DocumentoReporte documento = new DocumentoReporte("TIPI 3.0 · Reporte de seguimiento de actividades",
                List.of("Período: 2026-2027 Sierra", "Institución: Todas las instituciones", "Emoji fuera de la fuente: 🤖"),
                List.of(new SeccionReporte("Por club", new TablaReporte(List.of(
                                ColumnaReporte.texto("Club", 4f),
                                ColumnaReporte.centrada("Última ejecución", 1.2f),
                                ColumnaReporte.numerica("% Ejecución", 1f),
                                ColumnaReporte.numerica("Planificadas", 1f),
                                ColumnaReporte.numerica("% registro oportuno", 1.2f)), filas)),
                        new SeccionReporte("Sin filas", new TablaReporte(List.of(
                                ColumnaReporte.texto("Mes", 1f)), List.of()))),
                LocalDateTime.of(2026, 12, 2, 11, 30));

        byte[] contenido = generador.generar(documento);

        try (PDDocument pdf = Loader.loadPDF(contenido)) {
            assertThat(pdf.getNumberOfPages()).isGreaterThan(1);
            String texto = new PDFTextStripper().getText(pdf);
            int paginas = pdf.getNumberOfPages();
            assertThat(texto)
                    .contains("Reporte de seguimiento de actividades")
                    .contains("Ejecución")
                    .contains("Última ejecución")
                    .contains("Página 1 de " + paginas)
                    .contains("Página " + paginas + " de " + paginas)
                    .contains("Generado el 02/12/2026 11:30")
                    .contains("75,0 %")
                    .contains("05/09/2026")
                    .contains("—")
                    .contains("Sin datos para los filtros seleccionados.");

            PDFTextStripper segunda = new PDFTextStripper();
            segunda.setStartPage(2);
            segunda.setEndPage(2);
            assertThat(segunda.getText(pdf)).contains("% Ejecución").contains("Planificadas");
        }
    }
}
