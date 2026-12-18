import java.security.SecureRandom;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

public class ClavesFicticias {

    private static final String LETRAS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
    private static final String[] CUENTAS = {"CARGA", "COORD", "CONSULTA", "RESP01", "RESP02", "DOC01", "DOC02"};

    public static void main(String[] argumentos) {
        SecureRandom azar = new SecureRandom();
        BCryptPasswordEncoder codificador = new BCryptPasswordEncoder(12, azar);
        for (String cuenta : CUENTAS) {
            String clave = generar(azar);
            System.out.print("CLAVE_" + cuenta + "='" + clave + "'\n");
            System.out.print("HASH_" + cuenta + "='" + codificador.encode(clave) + "'\n");
        }
    }

    private static String generar(SecureRandom azar) {
        while (true) {
            StringBuilder clave = new StringBuilder();
            for (int i = 0; i < 16; i++) {
                clave.append(LETRAS.charAt(azar.nextInt(LETRAS.length())));
            }
            String texto = clave.toString();
            if (texto.chars().anyMatch(Character::isLowerCase) && texto.chars().anyMatch(Character::isUpperCase)
                    && texto.chars().anyMatch(Character::isDigit)) {
                return texto;
            }
        }
    }
}
