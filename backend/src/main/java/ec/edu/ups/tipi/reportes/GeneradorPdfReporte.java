package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.common.TextoPdf;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

@Component
public class GeneradorPdfReporte {

    private static final PDRectangle TAMANO = new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth());
    private static final float MARGEN = 36f;
    private static final float ANCHO_UTIL = TAMANO.getWidth() - 2 * MARGEN;
    private static final float LIMITE_INFERIOR = MARGEN;
    private static final float TAMANO_TITULO = 15f;
    private static final float TAMANO_ENCABEZADO = 9f;
    private static final float TAMANO_SECCION = 11f;
    private static final float TAMANO_CELDA = 7.5f;
    private static final float TAMANO_PIE = 7.5f;
    private static final float INTERLINEA_CELDA = 9.5f;
    private static final float RELLENO = 3f;
    private static final String SIN_DATOS = "Sin datos para los filtros seleccionados.";

    private static final Color AZUL = new Color(28, 64, 115);
    private static final Color GRIS = new Color(90, 90, 90);
    private static final Color NEGRO = new Color(25, 25, 25);
    private static final Color BLANCO = Color.WHITE;
    private static final Color FONDO_ALTERNO = new Color(242, 245, 250);
    private static final Color LINEA = new Color(205, 212, 222);

    private final PDFont normal = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private final PDFont negrita = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private final PDFont cursiva = new PDType1Font(Standard14Fonts.FontName.HELVETICA_OBLIQUE);

    public byte[] generar(DocumentoReporte documento) {
        try (PDDocument pdf = new PDDocument(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            Escritor escritor = new Escritor(pdf);
            escritor.nuevaPagina();
            escritor.parrafo(documento.titulo(), negrita, TAMANO_TITULO, AZUL, 19f);
            escritor.espacio(2f);
            for (String linea : documento.encabezado()) {
                escritor.parrafo(linea, normal, TAMANO_ENCABEZADO, NEGRO, 12f);
            }
            escritor.espacio(8f);
            for (SeccionReporte seccion : documento.secciones()) {
                escritor.seccion(seccion);
            }
            escritor.cerrar();
            pie(pdf, documento);

            PDDocumentInformation info = pdf.getDocumentInformation();
            info.setTitle(TextoPdf.seguro(documento.titulo(), normal));
            info.setAuthor("Sistema de gestión de clubes TIPI 3.0");
            info.setCreator("Sistema de gestión de clubes TIPI 3.0");
            info.setCreationDate(Calendar.getInstance());

            pdf.save(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo generar el PDF del reporte", e);
        }
    }

    private void pie(PDDocument pdf, DocumentoReporte documento) throws IOException {
        int total = pdf.getNumberOfPages();
        String izquierda = documento.titulo() + " · Generado el "
                + FormatoValores.fechaHora(documento.generadoEn());
        for (int i = 0; i < total; i++) {
            PDPage pagina = pdf.getPage(i);
            try (PDPageContentStream lienzo = new PDPageContentStream(pdf, pagina,
                    PDPageContentStream.AppendMode.APPEND, true, true)) {
                float y = MARGEN - 16f;
                lienzo.setStrokingColor(LINEA);
                lienzo.setLineWidth(0.5f);
                lienzo.moveTo(MARGEN, MARGEN - 6f);
                lienzo.lineTo(TAMANO.getWidth() - MARGEN, MARGEN - 6f);
                lienzo.stroke();
                String derecha = "Página " + (i + 1) + " de " + total;
                float anchoDerecha = TextoPdf.medir(TextoPdf.seguro(derecha, normal), normal, TAMANO_PIE);
                String recortado = recortar(izquierda, normal, TAMANO_PIE, ANCHO_UTIL - anchoDerecha - 24f);
                texto(lienzo, recortado, normal, TAMANO_PIE, GRIS, MARGEN, y);
                texto(lienzo, derecha, normal, TAMANO_PIE, GRIS, TAMANO.getWidth() - MARGEN - anchoDerecha, y);
            }
        }
    }

    private final class Escritor {

        private final PDDocument pdf;
        private PDPageContentStream lienzo;
        private float y;

        private Escritor(PDDocument pdf) {
            this.pdf = pdf;
        }

        private void nuevaPagina() throws IOException {
            cerrar();
            PDPage pagina = new PDPage(TAMANO);
            pdf.addPage(pagina);
            lienzo = new PDPageContentStream(pdf, pagina);
            y = TAMANO.getHeight() - MARGEN;
        }

        private void cerrar() throws IOException {
            if (lienzo != null) {
                lienzo.close();
                lienzo = null;
            }
        }

        private void espacio(float alto) {
            y -= alto;
        }

        private void parrafo(String valor, PDFont fuente, float tamano, Color color, float interlinea)
                throws IOException {
            for (String renglon : envolver(valor, fuente, tamano, ANCHO_UTIL)) {
                if (y - interlinea < LIMITE_INFERIOR) {
                    nuevaPagina();
                }
                y -= interlinea;
                texto(lienzo, renglon, fuente, tamano, color, MARGEN, y + interlinea * 0.25f);
            }
        }

        private void seccion(SeccionReporte seccion) throws IOException {
            TablaReporte tabla = seccion.tabla();
            float[] anchos = anchos(tabla.columnas());
            List<List<String>> cabecera = celdas(titulos(tabla), anchos, negrita);
            float altoCabecera = alto(cabecera);
            float altoPrimera = tabla.filas().isEmpty()
                    ? INTERLINEA_CELDA + 2 * RELLENO
                    : alto(celdas(textos(tabla.filas().get(0)), anchos, normal));
            float altoTitulo = TAMANO_SECCION + 8f;
            if (y - altoTitulo - altoCabecera - altoPrimera < LIMITE_INFERIOR) {
                nuevaPagina();
            }
            y -= altoTitulo;
            texto(lienzo, seccion.titulo(), negrita, TAMANO_SECCION, AZUL, MARGEN, y + 4f);
            cabecera(tabla, anchos, cabecera, altoCabecera);

            if (tabla.filas().isEmpty()) {
                y -= INTERLINEA_CELDA + 2 * RELLENO;
                texto(lienzo, SIN_DATOS, cursiva, TAMANO_CELDA, GRIS, MARGEN + RELLENO, y + RELLENO + 2f);
            }
            int indice = 0;
            for (List<Object> fila : tabla.filas()) {
                List<List<String>> renglones = celdas(textos(fila), anchos, normal);
                float altoFila = alto(renglones);
                if (y - altoFila < LIMITE_INFERIOR) {
                    nuevaPagina();
                    cabecera(tabla, anchos, cabecera, altoCabecera);
                }
                fila(tabla, anchos, renglones, altoFila, normal, NEGRO, indice % 2 == 1 ? FONDO_ALTERNO : null);
                indice++;
            }
            y -= 14f;
        }

        private void cabecera(TablaReporte tabla, float[] anchos, List<List<String>> renglones, float alto)
                throws IOException {
            fila(tabla, anchos, renglones, alto, negrita, BLANCO, AZUL);
        }

        private void fila(TablaReporte tabla, float[] anchos, List<List<String>> renglones, float alto,
                          PDFont fuente, Color color, Color fondo) throws IOException {
            float arriba = y;
            y -= alto;
            if (fondo != null) {
                lienzo.setNonStrokingColor(fondo);
                lienzo.addRect(MARGEN, y, ANCHO_UTIL, alto);
                lienzo.fill();
            }
            lienzo.setStrokingColor(LINEA);
            lienzo.setLineWidth(0.4f);
            lienzo.moveTo(MARGEN, y);
            lienzo.lineTo(MARGEN + ANCHO_UTIL, y);
            lienzo.stroke();

            float x = MARGEN;
            for (int c = 0; c < anchos.length; c++) {
                ColumnaReporte columna = tabla.columnas().get(c);
                float base = arriba - RELLENO - TAMANO_CELDA;
                for (String renglon : renglones.get(c)) {
                    float anchoTexto = TextoPdf.medir(renglon, fuente, TAMANO_CELDA);
                    float disponible = anchos[c] - 2 * RELLENO;
                    float desplazamiento = switch (columna.alineacion()) {
                        case IZQUIERDA -> 0f;
                        case CENTRO -> Math.max(0f, (disponible - anchoTexto) / 2);
                        case DERECHA -> Math.max(0f, disponible - anchoTexto);
                    };
                    texto(lienzo, renglon, fuente, TAMANO_CELDA, color, x + RELLENO + desplazamiento, base);
                    base -= INTERLINEA_CELDA;
                }
                x += anchos[c];
            }
        }
    }

    private float[] anchos(List<ColumnaReporte> columnas) throws IOException {
        int total = columnas.size();
        float[] minimos = new float[total];
        float sumaMinimos = 0f;
        for (int i = 0; i < total; i++) {
            float palabraMasLarga = 0f;
            for (String palabra : TextoPdf.seguro(columnas.get(i).titulo(), negrita).split(" ")) {
                palabraMasLarga = Math.max(palabraMasLarga, TextoPdf.medir(palabra, negrita, TAMANO_CELDA));
            }
            minimos[i] = palabraMasLarga + 2 * RELLENO + 1f;
            sumaMinimos += minimos[i];
        }
        float[] anchos = new float[total];
        if (sumaMinimos >= ANCHO_UTIL) {
            for (int i = 0; i < total; i++) {
                anchos[i] = minimos[i] / sumaMinimos * ANCHO_UTIL;
            }
            return anchos;
        }
        boolean[] fijas = new boolean[total];
        boolean cambio = true;
        while (cambio) {
            cambio = false;
            float restante = ANCHO_UTIL;
            float sumaRelativa = 0f;
            for (int i = 0; i < total; i++) {
                if (fijas[i]) {
                    restante -= minimos[i];
                } else {
                    sumaRelativa += columnas.get(i).ancho();
                }
            }
            for (int i = 0; i < total; i++) {
                anchos[i] = fijas[i] ? minimos[i] : columnas.get(i).ancho() / sumaRelativa * restante;
            }
            for (int i = 0; i < total; i++) {
                if (!fijas[i] && anchos[i] < minimos[i]) {
                    fijas[i] = true;
                    cambio = true;
                }
            }
        }
        return anchos;
    }

    private List<String> titulos(TablaReporte tabla) {
        return tabla.columnas().stream().map(ColumnaReporte::titulo).toList();
    }

    private List<String> textos(List<Object> fila) {
        return fila.stream().map(FormatoValores::texto).toList();
    }

    private List<List<String>> celdas(List<String> valores, float[] anchos, PDFont fuente) throws IOException {
        List<List<String>> celdas = new ArrayList<>(valores.size());
        for (int i = 0; i < valores.size(); i++) {
            List<String> renglones = envolver(valores.get(i), fuente, TAMANO_CELDA, anchos[i] - 2 * RELLENO);
            celdas.add(renglones.isEmpty() ? List.of("") : renglones);
        }
        return celdas;
    }

    private float alto(List<List<String>> celdas) {
        int maximo = 1;
        for (List<String> renglones : celdas) {
            maximo = Math.max(maximo, renglones.size());
        }
        return maximo * INTERLINEA_CELDA + 2 * RELLENO;
    }

    private List<String> envolver(String valor, PDFont fuente, float tamano, float maximo) throws IOException {
        List<String> renglones = new ArrayList<>();
        StringBuilder actual = new StringBuilder();
        for (String palabra : TextoPdf.seguro(valor, fuente).split(" ")) {
            if (palabra.isEmpty()) {
                continue;
            }
            for (String pedazo : partir(palabra, fuente, tamano, maximo)) {
                String prueba = actual.isEmpty() ? pedazo : actual + " " + pedazo;
                if (TextoPdf.medir(prueba, fuente, tamano) <= maximo || actual.isEmpty()) {
                    actual = new StringBuilder(prueba);
                } else {
                    renglones.add(actual.toString());
                    actual = new StringBuilder(pedazo);
                }
            }
        }
        if (!actual.isEmpty()) {
            renglones.add(actual.toString());
        }
        return renglones;
    }

    private List<String> partir(String palabra, PDFont fuente, float tamano, float maximo) throws IOException {
        if (TextoPdf.medir(palabra, fuente, tamano) <= maximo) {
            return List.of(palabra);
        }
        List<String> pedazos = new ArrayList<>();
        StringBuilder actual = new StringBuilder();
        for (int i = 0; i < palabra.length(); ) {
            int cp = palabra.codePointAt(i);
            String caracter = new String(Character.toChars(cp));
            if (!actual.isEmpty() && TextoPdf.medir(actual + caracter, fuente, tamano) > maximo) {
                pedazos.add(actual.toString());
                actual = new StringBuilder();
            }
            actual.append(caracter);
            i += Character.charCount(cp);
        }
        if (!actual.isEmpty()) {
            pedazos.add(actual.toString());
        }
        return pedazos;
    }

    private String recortar(String valor, PDFont fuente, float tamano, float maximo) throws IOException {
        String limpio = TextoPdf.seguro(valor, fuente);
        if (TextoPdf.medir(limpio, fuente, tamano) <= maximo) {
            return limpio;
        }
        while (limpio.length() > 1 && TextoPdf.medir(limpio + "...", fuente, tamano) > maximo) {
            limpio = limpio.substring(0, limpio.length() - 1);
        }
        return limpio + "...";
    }

    private void texto(PDPageContentStream lienzo, String valor, PDFont fuente, float tamano, Color color,
                       float x, float y) throws IOException {
        lienzo.beginText();
        lienzo.setFont(fuente, tamano);
        lienzo.setNonStrokingColor(color);
        lienzo.newLineAtOffset(x, y);
        lienzo.showText(TextoPdf.seguro(valor, fuente));
        lienzo.endText();
    }
}
