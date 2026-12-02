package ec.edu.ups.tipi.common;

import org.apache.pdfbox.pdmodel.font.PDFont;

import java.io.IOException;
import java.text.Normalizer;
import java.util.Map;

public final class TextoPdf {

    private static final Map<Integer, String> EQUIVALENTES = Map.of(0x2212, "-", 0x2010, "-", 0x2011, "-");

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
            if (codificable(caracter, fuente)) {
                limpio.append(caracter);
            } else {
                String equivalente = EQUIVALENTES.get(cp);
                limpio.append(equivalente != null && codificable(equivalente, fuente) ? equivalente : "?");
            }
        });
        return limpio.toString();
    }

    private static boolean codificable(String caracter, PDFont fuente) {
        try {
            fuente.encode(caracter);
            return true;
        } catch (IOException | IllegalArgumentException e) {
            return false;
        }
    }

    public static float medir(String valor, PDFont fuente, float tamano) throws IOException {
        return fuente.getStringWidth(valor) / 1000f * tamano;
    }
}
