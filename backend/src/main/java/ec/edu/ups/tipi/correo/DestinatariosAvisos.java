package ec.edu.ups.tipi.correo;

import ec.edu.ups.tipi.usuarios.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class DestinatariosAvisos {

    static final String ROL_AVISADO = "ADMIN";

    private final UsuarioRepository usuarios;
    private final CorreoPropiedades propiedades;

    public List<String> resolver() {
        Map<String, String> unicas = new LinkedHashMap<>();
        usuarios.correosActivosDeRol(ROL_AVISADO).forEach(correo -> agregar(unicas, correo));
        propiedades.avisos().forEach(correo -> agregar(unicas, correo));
        return List.copyOf(unicas.values());
    }

    public Resumen resumen() {
        List<String> administradores = usuarios.correosActivosDeRol(ROL_AVISADO).stream()
                .filter(correo -> correo != null && !correo.isBlank())
                .toList();
        List<String> todas = resolver();
        int deEjemplo = (int) todas.stream().filter(DireccionesCorreo::esDeEjemplo).count();
        return new Resumen(todas.size(), administradores.size(), propiedades.avisos().size(), deEjemplo);
    }

    private static void agregar(Map<String, String> unicas, String correo) {
        if (correo == null || correo.isBlank()) {
            return;
        }
        String limpio = correo.trim();
        unicas.putIfAbsent(limpio.toLowerCase(Locale.ROOT), limpio);
    }

    public record Resumen(int total, int administradores, int adicionales, int deEjemplo) {
    }
}
