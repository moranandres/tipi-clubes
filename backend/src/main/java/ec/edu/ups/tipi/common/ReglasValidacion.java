package ec.edu.ups.tipi.common;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

public final class ReglasValidacion {

    private ReglasValidacion() {
    }

    public static final String USERNAME_REGEX = "^[A-Za-z0-9._-]{3,50}$";
    public static final String USERNAME_MSG =
            "El usuario debe tener entre 3 y 50 caracteres: letras, números, punto, guion o guion bajo";

    public static final int PASSWORD_MIN_CARACTERES = 10;
    public static final int PASSWORD_MAX_CARACTERES = 64;
    public static final int PASSWORD_MAX_BYTES = 72;
    public static final String PASSWORD_REGEX = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).{10,64}$";
    public static final String PASSWORD_MSG =
            "La contraseña debe tener entre 10 y 64 caracteres, con mayúscula, minúscula y número.";
    public static final String PASSWORD_BYTES_MSG =
            "La contraseña es demasiado larga. Quita algunas tildes o eñes, o acórtala.";

    public static final String NOMBRE_PERSONA_REGEX = "^\\p{L}[\\p{L}\\p{M}'’. -]*$";
    public static final String NOMBRE_PERSONA_MSG =
            "Solo se admiten letras, tildes, espacios, apóstrofo, punto y guion";

    private static final Pattern PATRON_DE_CLAVE = Pattern.compile(PASSWORD_REGEX);

    public static boolean cumpleFormatoDeClave(String clave) {
        return clave != null && PATRON_DE_CLAVE.matcher(clave).matches();
    }

    public static boolean cabeEnBcrypt(String clave) {
        return clave != null && clave.getBytes(StandardCharsets.UTF_8).length <= PASSWORD_MAX_BYTES;
    }

    public static String problemaDeClave(String clave) {
        if (!cumpleFormatoDeClave(clave)) {
            return PASSWORD_MSG;
        }
        if (!cabeEnBcrypt(clave)) {
            return PASSWORD_BYTES_MSG;
        }
        return null;
    }
}
