package ec.edu.ups.tipi.correo;

import org.springframework.web.util.HtmlUtils;

import java.util.List;
import java.util.Map;

public final class PlantillaAviso {

    public static final String MARCADOR_ENLACE = "{{enlace}}";
    private static final String PIE = "Este es un mensaje automático de TIPI 3.0; por favor no responda.";

    private PlantillaAviso() {
    }

    public static MensajeCorreo crear(String asunto, String titulo, String introduccion, List<Dato> datos,
                                      String queHacer, String textoEnlace, Map<String, String> valores) {
        return new MensajeCorreo(asunto, texto(titulo, introduccion, datos, queHacer, textoEnlace),
                html(titulo, introduccion, datos, queHacer, textoEnlace), valores);
    }

    private static String texto(String titulo, String introduccion, List<Dato> datos, String queHacer,
                                String textoEnlace) {
        StringBuilder texto = new StringBuilder();
        texto.append(titulo).append("\n\n").append(introduccion).append("\n\n");
        for (Dato dato : datos) {
            texto.append(dato.etiqueta()).append(": ").append(dato.valor()).append('\n');
        }
        texto.append("\nQué hacer: ").append(queHacer).append("\n\n")
                .append(textoEnlace).append(": ").append(MARCADOR_ENLACE).append("\n\n")
                .append(PIE).append('\n');
        return texto.toString();
    }

    private static String html(String titulo, String introduccion, List<Dato> datos, String queHacer,
                               String textoEnlace) {
        StringBuilder filas = new StringBuilder();
        for (Dato dato : datos) {
            filas.append("""
                        <tr>
                          <th scope="row" style="text-align: left; vertical-align: top; padding: 6px 16px 6px 0; color: #495057; font-weight: normal; white-space: nowrap;">%s</th>
                          <td style="padding: 6px 0; word-break: break-word;">%s</td>
                        </tr>
                    """.formatted(seguro(dato.etiqueta()), seguro(dato.valor())));
        }
        return """
                <!DOCTYPE html>
                <html lang="es">
                <body style="font-family: Arial, sans-serif; color: #212529; line-height: 1.5;">
                  <h2 style="color: #0d6efd; margin-bottom: 16px;">TIPI 3.0</h2>
                  <p style="font-size: 18px; font-weight: bold; margin: 0 0 8px;">%s</p>
                  <p>%s</p>
                  <table role="presentation" style="border-collapse: collapse; margin: 12px 0 16px;">
                %s  </table>
                  <p><strong>Qué hacer:</strong> %s</p>
                  <p>
                    <a href="%s" style="display: inline-block; padding: 10px 18px; background: #0d6efd; color: #ffffff; text-decoration: none; border-radius: 6px;">%s</a>
                  </p>
                  <p>Si el botón no funciona, copie este enlace en su navegador:<br><span style="word-break: break-all;">%s</span></p>
                  <p style="font-size: 12px; color: #6c757d;">%s</p>
                </body>
                </html>
                """.formatted(seguro(titulo), seguro(introduccion), filas, seguro(queHacer), MARCADOR_ENLACE,
                seguro(textoEnlace), MARCADOR_ENLACE, seguro(PIE));
    }

    private static String seguro(String texto) {
        return HtmlUtils.htmlEscape(texto, "UTF-8");
    }

    public record Dato(String etiqueta, String valor) {
    }
}
