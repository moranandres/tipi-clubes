package ec.edu.ups.tipi.common;

import org.apache.pdfbox.pdmodel.font.PDFont;

import java.io.IOException;
import java.text.Normalizer;

public final class TextoPdf {

    private TextoPdf() {
    }

    public static String seguro(String valor, PDFont fuente) {
        if (valor == null) {
            return "";
        }
        String normalizado = Normalizer.normalize(valor, Normalizer.Form.NFC).replaceAll("\\s+", " ").trim();
        StringBuilder limpio = new StringBuilder(normalizado.length());
        normalizado.codePoints().forEach(cp -> {
            String caracter = new String(Character.toChars(cp));
            try {
                fuente.encode(caracter);
                limpio.append(caracter);
            } catch (IOException | IllegalArgumentException e) {
                limpio.append('?');
            }
        });
        return limpio.toString();
    }

    public static float medir(String valor, PDFont fuente, float tamano) throws IOException {
        return fuente.getStringWidth(valor) / 1000f * tamano;
    }
}
