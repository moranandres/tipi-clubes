package ec.edu.ups.tipi.respaldos;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class ClaveRespaldo {

    public static final int LONGITUD = 32;
    public static final int LONGITUD_HUELLA = 8;
    private static final int MINIMO_BYTES_DISTINTOS = 16;
    private static final List<String> MARCAS_DE_EJEMPLO =
            List.of("desarrollo", "cambiala", "changeme", "secret", "ejemplo", "example");

    private ClaveRespaldo() {
    }

    public static byte[] decodificar(String base64) {
        if (base64 == null || base64.isBlank()) {
            throw new IllegalArgumentException("RESPALDO_CLAVE no está definida.");
        }
        byte[] clave;
        try {
            clave = Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("RESPALDO_CLAVE no es un texto Base64 válido.");
        }
        if (clave.length != LONGITUD) {
            int longitud = clave.length;
            Arrays.fill(clave, (byte) 0);
            throw new IllegalArgumentException("RESPALDO_CLAVE debe decodificarse a exactamente " + LONGITUD
                    + " bytes y se obtuvieron " + longitud + ".");
        }
        return clave;
    }

    public static boolean pareceDeEjemplo(String base64, byte[] clave) {
        String texto = base64 == null ? "" : base64.toLowerCase(Locale.ROOT);
        if (MARCAS_DE_EJEMPLO.stream().anyMatch(texto::contains)) {
            return true;
        }
        Set<Byte> distintos = new HashSet<>();
        boolean todoImprimible = true;
        for (byte valor : clave) {
            distintos.add(valor);
            if (valor < 0x20 || valor > 0x7e) {
                todoImprimible = false;
            }
        }
        return todoImprimible || distintos.size() < MINIMO_BYTES_DISTINTOS;
    }

    public static byte[] huella(byte[] clave) {
        try {
            return Arrays.copyOf(MessageDigest.getInstance("SHA-256").digest(clave), LONGITUD_HUELLA);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("El algoritmo SHA-256 no está disponible", e);
        }
    }

    public static String huellaHex(byte[] clave) {
        return HexFormat.of().formatHex(huella(clave));
    }
}
