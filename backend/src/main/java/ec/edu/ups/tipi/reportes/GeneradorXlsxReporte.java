package ec.edu.ups.tipi.reportes;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Component
public class GeneradorXlsxReporte {

    public static final int LARGO_MAXIMO_HOJA = 31;
    private static final int ANCHO_MINIMO = 8;
    private static final int ANCHO_MAXIMO = 50;
    private static final String CARACTERES_PROHIBIDOS = "[:\\\\/?*\\[\\]]";

    public byte[] generar(DocumentoReporte documento) {
        try (XSSFWorkbook libro = new XSSFWorkbook(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            Estilos estilos = new Estilos(libro);
            Set<String> usados = new HashSet<>();
            for (SeccionReporte seccion : documento.secciones()) {
                Sheet hoja = libro.createSheet(nombreHoja(seccion.titulo(), usados));
                escribir(hoja, documento, seccion, estilos);
            }
            libro.getProperties().getCoreProperties().setTitle(documento.titulo());
            libro.getProperties().getCoreProperties().setCreator("Sistema de gestión de clubes TIPI 3.0");
            libro.write(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo generar la hoja de cálculo del reporte", e);
        }
    }

    public static String nombreHoja(String titulo, Set<String> usados) {
        String base = titulo == null ? "" : titulo.replaceAll(CARACTERES_PROHIBIDOS, "-").replaceAll("\\s+", " ")
                .trim();
        while (base.startsWith("'")) {
            base = base.substring(1).trim();
        }
        while (base.endsWith("'")) {
            base = base.substring(0, base.length() - 1).trim();
        }
        if (base.isEmpty()) {
            base = "Hoja";
        }
        base = cortar(base, LARGO_MAXIMO_HOJA);
        String nombre = base;
        int intento = 2;
        while (usados.contains(nombre.toLowerCase(Locale.ROOT))) {
            String sufijo = " (" + intento++ + ")";
            nombre = cortar(base, LARGO_MAXIMO_HOJA - sufijo.length()).trim() + sufijo;
        }
        usados.add(nombre.toLowerCase(Locale.ROOT));
        return nombre;
    }

    private static String cortar(String valor, int maximo) {
        return valor.length() <= maximo ? valor : valor.substring(0, maximo);
    }

    private void escribir(Sheet hoja, DocumentoReporte documento, SeccionReporte seccion, Estilos estilos) {
        int fila = 0;
        texto(hoja.createRow(fila++).createCell(0), documento.titulo(), estilos.titulo);
        for (String linea : documento.encabezado()) {
            texto(hoja.createRow(fila++).createCell(0), linea, estilos.encabezado);
        }
        fila++;
        texto(hoja.createRow(fila++).createCell(0), seccion.titulo(), estilos.seccion);

        TablaReporte tabla = seccion.tabla();
        int columnas = tabla.columnas().size();
        int filaTitulos = fila++;
        Row titulos = hoja.createRow(filaTitulos);
        int[] anchos = new int[columnas];
        for (int c = 0; c < columnas; c++) {
            String titulo = tabla.columnas().get(c).titulo();
            texto(titulos.createCell(c), titulo, estilos.cabecera);
            anchos[c] = titulo.length();
        }
        for (List<Object> valores : tabla.filas()) {
            Row row = hoja.createRow(fila++);
            for (int c = 0; c < columnas; c++) {
                Object valor = valores.get(c);
                celda(row.createCell(c), valor, tabla.columnas().get(c), estilos);
                if (valor != null) {
                    anchos[c] = Math.max(anchos[c], FormatoValores.texto(valor).length());
                }
            }
        }
        hoja.setAutoFilter(new CellRangeAddress(filaTitulos, Math.max(filaTitulos, fila - 1), 0, columnas - 1));
        hoja.createFreezePane(0, filaTitulos + 1);
        for (int c = 0; c < columnas; c++) {
            int ancho = Math.min(ANCHO_MAXIMO, Math.max(ANCHO_MINIMO, anchos[c] + 2));
            hoja.setColumnWidth(c, ancho * 256);
        }
    }

    private void celda(Cell celda, Object valor, ColumnaReporte columna, Estilos estilos) {
        if (valor == null) {
            celda.setBlank();
            celda.setCellStyle(estilos.texto(columna));
            return;
        }
        if (valor instanceof String s) {
            texto(celda, s, s.isEmpty() || !peligroso(s) ? estilos.texto(columna) : estilos.protegido);
        } else if (valor instanceof LocalDate fecha) {
            celda.setCellValue(fecha);
            celda.setCellStyle(estilos.fecha);
        } else if (valor instanceof Porcentaje p) {
            celda.setCellValue(p.fraccion());
            celda.setCellStyle(estilos.porcentaje);
        } else if (valor instanceof Double d) {
            celda.setCellValue(d);
            celda.setCellStyle(estilos.decimal);
        } else if (valor instanceof Number n) {
            celda.setCellValue(n.doubleValue());
            celda.setCellStyle(estilos.entero);
        } else {
            texto(celda, String.valueOf(valor), estilos.texto(columna));
        }
    }

    private void texto(Cell celda, String valor, CellStyle estilo) {
        celda.setCellValue(valor);
        celda.setCellStyle(estilo);
    }

    private boolean peligroso(String valor) {
        char primero = valor.charAt(0);
        return primero == '=' || primero == '+' || primero == '-' || primero == '@' || primero == '\t'
                || primero == '\r';
    }

    private static final class Estilos {

        private final CellStyle titulo;
        private final CellStyle encabezado;
        private final CellStyle seccion;
        private final CellStyle cabecera;
        private final CellStyle izquierda;
        private final CellStyle centro;
        private final CellStyle derecha;
        private final CellStyle protegido;
        private final CellStyle entero;
        private final CellStyle decimal;
        private final CellStyle fecha;
        private final CellStyle porcentaje;

        private Estilos(XSSFWorkbook libro) {
            DataFormat formatos = libro.createDataFormat();

            Font fuenteTitulo = libro.createFont();
            fuenteTitulo.setBold(true);
            fuenteTitulo.setFontHeightInPoints((short) 14);
            titulo = libro.createCellStyle();
            titulo.setFont(fuenteTitulo);

            encabezado = libro.createCellStyle();

            Font fuenteSeccion = libro.createFont();
            fuenteSeccion.setBold(true);
            fuenteSeccion.setFontHeightInPoints((short) 12);
            seccion = libro.createCellStyle();
            seccion.setFont(fuenteSeccion);

            Font fuenteCabecera = libro.createFont();
            fuenteCabecera.setBold(true);
            cabecera = libro.createCellStyle();
            cabecera.setFont(fuenteCabecera);
            cabecera.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            cabecera.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            cabecera.setBorderBottom(BorderStyle.THIN);
            cabecera.setVerticalAlignment(VerticalAlignment.CENTER);
            cabecera.setWrapText(true);

            izquierda = alineado(libro, HorizontalAlignment.LEFT);
            centro = alineado(libro, HorizontalAlignment.CENTER);
            derecha = alineado(libro, HorizontalAlignment.RIGHT);

            protegido = libro.createCellStyle();
            protegido.setQuotePrefixed(true);
            protegido.setVerticalAlignment(VerticalAlignment.TOP);

            entero = numerico(libro, formatos.getFormat("0"));
            decimal = numerico(libro, formatos.getFormat("0.0"));
            porcentaje = numerico(libro, formatos.getFormat("0.0%"));
            fecha = libro.createCellStyle();
            fecha.setDataFormat(formatos.getFormat("dd/mm/yyyy"));
            fecha.setAlignment(HorizontalAlignment.CENTER);
            fecha.setVerticalAlignment(VerticalAlignment.TOP);
        }

        private CellStyle texto(ColumnaReporte columna) {
            return switch (columna.alineacion()) {
                case IZQUIERDA -> izquierda;
                case CENTRO -> centro;
                case DERECHA -> derecha;
            };
        }

        private static CellStyle alineado(XSSFWorkbook libro, HorizontalAlignment alineacion) {
            CellStyle estilo = libro.createCellStyle();
            estilo.setAlignment(alineacion);
            estilo.setVerticalAlignment(VerticalAlignment.TOP);
            return estilo;
        }

        private static CellStyle numerico(XSSFWorkbook libro, short formato) {
            CellStyle estilo = libro.createCellStyle();
            estilo.setDataFormat(formato);
            estilo.setAlignment(HorizontalAlignment.RIGHT);
            estilo.setVerticalAlignment(VerticalAlignment.TOP);
            return estilo;
        }
    }
}
