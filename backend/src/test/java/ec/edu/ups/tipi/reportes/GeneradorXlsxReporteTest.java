package ec.edu.ups.tipi.reportes;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class GeneradorXlsxReporteTest {

    private final GeneradorXlsxReporte generador = new GeneradorXlsxReporte();

    @Test
    void escribeUnaHojaPorSeccionConTitulosFiltroYValoresTipados() throws Exception {
        DocumentoReporte documento = new DocumentoReporte("Reporte de prueba",
                List.of("Período: 2026-2027", "Institución: Todas las instituciones"),
                List.of(new SeccionReporte("Por club", tabla(List.of(
                                Arrays.asList("=HYPERLINK(\"http://malicioso\")", LocalDate.of(2026, 9, 5),
                                        new Porcentaje(75.0), 12L, null),
                                Arrays.asList("+SUMA(A1)", null, null, 3, 2.5)))),
                        new SeccionReporte("Totales: período [actual] / ¿resumen? *", tabla(List.of()))),
                LocalDateTime.of(2026, 12, 2, 11, 30));

        byte[] contenido = generador.generar(documento);

        try (XSSFWorkbook libro = new XSSFWorkbook(new ByteArrayInputStream(contenido))) {
            assertThat(libro.getNumberOfSheets()).isEqualTo(2);
            assertThat(libro.getSheetName(0)).isEqualTo("Por club");
            String segunda = libro.getSheetName(1);
            assertThat(segunda).hasSizeLessThanOrEqualTo(31).doesNotContainPattern("[:\\\\/?*\\[\\]]");

            XSSFSheet hoja = libro.getSheetAt(0);
            assertThat(hoja.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Reporte de prueba");
            assertThat(hoja.getRow(1).getCell(0).getStringCellValue()).isEqualTo("Período: 2026-2027");
            assertThat(hoja.getRow(4).getCell(0).getStringCellValue()).isEqualTo("Por club");

            Row titulos = hoja.getRow(5);
            assertThat(titulos.getCell(0).getStringCellValue()).isEqualTo("Nombre");
            assertThat(titulos.getCell(2).getStringCellValue()).isEqualTo("% Ejecución");
            assertThat(libro.getFontAt(titulos.getCell(0).getCellStyle().getFontIndex()).getBold()).isTrue();
            assertThat(hoja.getCTWorksheet().getAutoFilter().getRef()).isEqualTo("A6:E8");
            assertThat(hoja.getPaneInformation().isFreezePane()).isTrue();
            assertThat(hoja.getPaneInformation().getHorizontalSplitPosition()).isEqualTo((short) 6);

            Row primera = hoja.getRow(6);
            Cell formula = primera.getCell(0);
            assertThat(formula.getCellType()).isEqualTo(CellType.STRING);
            assertThat(formula.getStringCellValue()).isEqualTo("=HYPERLINK(\"http://malicioso\")");
            assertThat(formula.getCellStyle().getQuotePrefixed()).isTrue();

            Cell fecha = primera.getCell(1);
            assertThat(fecha.getCellType()).isEqualTo(CellType.NUMERIC);
            assertThat(DateUtil.isCellDateFormatted(fecha)).isTrue();
            assertThat(fecha.getLocalDateTimeCellValue().toLocalDate()).isEqualTo(LocalDate.of(2026, 9, 5));
            assertThat(fecha.getCellStyle().getDataFormatString()).isEqualTo("dd/mm/yyyy");

            Cell porcentaje = primera.getCell(2);
            assertThat(porcentaje.getNumericCellValue()).isEqualTo(0.75);
            assertThat(porcentaje.getCellStyle().getDataFormatString()).isEqualTo("0.0%");
            assertThat(primera.getCell(3).getNumericCellValue()).isEqualTo(12d);
            assertThat(primera.getCell(4).getCellType()).isEqualTo(CellType.BLANK);

            Row segundaFila = hoja.getRow(7);
            assertThat(segundaFila.getCell(0).getCellType()).isEqualTo(CellType.STRING);
            assertThat(segundaFila.getCell(1).getCellType()).isEqualTo(CellType.BLANK);
            assertThat(segundaFila.getCell(4).getNumericCellValue()).isEqualTo(2.5);

            for (Sheet cada : libro) {
                for (Row fila : cada) {
                    for (Cell celda : fila) {
                        assertThat(celda.getCellType()).isNotEqualTo(CellType.FORMULA);
                    }
                }
            }
        }
    }

    @Test
    void losNombresDeHojaSonValidosYUnicos() {
        Set<String> usados = new HashSet<>();
        String largo = GeneradorXlsxReporte.nombreHoja("Seguimiento por institución: período 2026/2027 [Sierra]",
                usados);
        String repetido = GeneradorXlsxReporte.nombreHoja("Seguimiento por institución: período 2026/2027 [Sierra]",
                usados);
        String vacio = GeneradorXlsxReporte.nombreHoja("'?*'", usados);

        assertThat(largo).hasSize(31).doesNotContainPattern("[:\\\\/?*\\[\\]]");
        assertThat(repetido).hasSizeLessThanOrEqualTo(31).endsWith(" (2)").isNotEqualTo(largo);
        assertThat(vacio).isNotBlank().doesNotStartWith("'");
    }

    private TablaReporte tabla(List<List<Object>> filas) {
        return new TablaReporte(List.of(
                ColumnaReporte.texto("Nombre", 3f),
                ColumnaReporte.centrada("Fecha", 1f),
                ColumnaReporte.numerica("% Ejecución", 1f),
                ColumnaReporte.numerica("Planificadas", 1f),
                ColumnaReporte.numerica("Horas", 1f)), filas);
    }
}
