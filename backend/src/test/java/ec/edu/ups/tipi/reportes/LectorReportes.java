package ec.edu.ups.tipi.reportes;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class LectorReportes {

    private LectorReportes() {
    }

    record Hoja(List<String> encabezado, List<String> columnas, List<List<String>> filas) {

        Map<String, String> indicadores() {
            Map<String, String> valores = new LinkedHashMap<>();
            filas.forEach(f -> valores.put(f.get(0), f.get(1)));
            return valores;
        }

        List<String> fila(String primera) {
            return filas.stream().filter(f -> f.get(0).equals(primera)).findFirst()
                    .orElseThrow(() -> new AssertionError("No hay una fila para " + primera));
        }

        String valor(String primera, String columna) {
            int indice = columnas.indexOf(columna);
            if (indice < 0) {
                throw new AssertionError("No existe la columna " + columna + " en " + columnas);
            }
            return fila(primera).get(indice);
        }

        List<String> columna(String columna) {
            int indice = columnas.indexOf(columna);
            return filas.stream().map(f -> f.get(indice)).toList();
        }
    }

    static Map<String, Hoja> hojas(ArchivoReporte xlsx) {
        try (XSSFWorkbook libro = new XSSFWorkbook(new ByteArrayInputStream(xlsx.contenido()))) {
            Map<String, Hoja> hojas = new LinkedHashMap<>();
            for (Sheet hoja : libro) {
                hojas.put(hoja.getSheetName(), leer(hoja));
            }
            return hojas;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String textoXlsx(ArchivoReporte xlsx) {
        StringBuilder texto = new StringBuilder();
        hojas(xlsx).forEach((nombre, hoja) -> {
            texto.append(nombre).append('\n').append(hoja.encabezado()).append('\n').append(hoja.columnas())
                    .append('\n');
            hoja.filas().forEach(f -> texto.append(f).append('\n'));
        });
        return texto.toString();
    }

    static String textoPdf(ArchivoReporte pdf) {
        try (PDDocument documento = Loader.loadPDF(pdf.contenido())) {
            return new PDFTextStripper().getText(documento);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Hoja leer(Sheet hoja) {
        int titulos = hoja.getPaneInformation().getHorizontalSplitPosition() - 1;
        List<String> encabezado = new ArrayList<>();
        List<String> columnas = List.of();
        List<List<String>> filas = new ArrayList<>();
        for (Row fila : hoja) {
            List<String> valores = new ArrayList<>();
            fila.forEach(c -> valores.add(texto(c)));
            if (fila.getRowNum() < titulos) {
                encabezado.addAll(valores);
            } else if (fila.getRowNum() == titulos) {
                columnas = valores;
            } else {
                filas.add(valores);
            }
        }
        return new Hoja(encabezado, columnas, filas);
    }

    private static String texto(Cell celda) {
        if (celda.getCellType() == CellType.STRING) {
            return celda.getStringCellValue();
        }
        if (celda.getCellType() == CellType.BLANK) {
            return FormatoValores.NULO;
        }
        if (DateUtil.isCellDateFormatted(celda)) {
            return celda.getLocalDateTimeCellValue().toLocalDate().format(FormatoValores.FECHA);
        }
        if (celda.getCellStyle().getDataFormatString().endsWith("%")) {
            return BigDecimal.valueOf(celda.getNumericCellValue()).movePointRight(2).setScale(1, RoundingMode.HALF_UP)
                    + " %";
        }
        return BigDecimal.valueOf(celda.getNumericCellValue()).stripTrailingZeros().toPlainString();
    }
}
