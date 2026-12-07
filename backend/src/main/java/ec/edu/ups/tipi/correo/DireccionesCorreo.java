package ec.edu.ups.tipi.correo;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;

import java.util.List;
import java.util.Locale;

public final class DireccionesCorreo {

    public static final List<String> DOMINIOS_DE_EJEMPLO = List.of("tipi.local", "ejemplo.ec", "example.com");
    private static final String DOMINIO_DESCONOCIDO = "un dominio desconocido";

    private DireccionesCorreo() {
    }

    public static String direccion(String valor) {
        if (valor == null || valor.isBlank()) {
            throw new IllegalArgumentException("la dirección está vacía");
        }
        try {
            InternetAddress interpretada = new InternetAddress(valor.trim(), true);
            interpretada.validate();
            String direccion = interpretada.getAddress();
            String dominio = direccion.substring(direccion.lastIndexOf('@') + 1);
            if (!dominio.contains(".") || dominio.startsWith(".") || dominio.endsWith(".")) {
                throw new IllegalArgumentException("el dominio «" + dominio + "» no es válido");
            }
            return direccion;
        } catch (AddressException e) {
            throw new IllegalArgumentException("no es una dirección de correo válida");
        }
    }

    public static boolean esValida(String valor) {
        try {
            direccion(valor);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public static String dominioDe(String direccion) {
        if (direccion == null) {
            return DOMINIO_DESCONOCIDO;
        }
        String limpia = direccion.trim();
        int arroba = limpia.lastIndexOf('@');
        if (arroba < 0 || arroba == limpia.length() - 1) {
            return DOMINIO_DESCONOCIDO;
        }
        return limpia.substring(arroba + 1).replace(">", "").toLowerCase(Locale.ROOT);
    }

    public static boolean esDeEjemplo(String direccion) {
        String dominio = dominioDe(direccion);
        return DOMINIOS_DE_EJEMPLO.stream().anyMatch(ejemplo -> dominio.equals(ejemplo) || dominio.endsWith("." + ejemplo));
    }
}
