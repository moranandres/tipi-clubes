package ec.edu.ups.tipi.respaldos;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;

final class FormatoRespaldo {

    static final byte[] MARCA = "TIPIRESP".getBytes(StandardCharsets.US_ASCII);
    static final byte VERSION = 1;
    static final int TAMANO_SEGMENTO = 1 << 20;
    static final int TAMANO_SEGMENTO_MINIMO = 1 << 10;
    static final int TAMANO_SEGMENTO_MAXIMO = 1 << 26;
    static final int LONGITUD_PREFIJO = 8;
    static final int LONGITUD_NONCE = 12;
    static final int LONGITUD_ETIQUETA = 16;
    static final int BITS_ETIQUETA = LONGITUD_ETIQUETA * 8;
    static final int LONGITUD_ENCABEZADO = MARCA.length + 1 + Integer.BYTES + LONGITUD_PREFIJO
            + ClaveRespaldo.LONGITUD_HUELLA;
    static final long MAXIMO_SEGMENTOS = 0xFFFFFFFFL;
    static final String ALGORITMO = "AES/GCM/NoPadding";

    private FormatoRespaldo() {
    }

    record Encabezado(byte[] bytes, int tamanoSegmento, byte[] prefijo, byte[] huella) {
    }

    static byte[] encabezado(int tamanoSegmento, byte[] prefijo, byte[] huella) {
        return ByteBuffer.allocate(LONGITUD_ENCABEZADO)
                .put(MARCA)
                .put(VERSION)
                .putInt(tamanoSegmento)
                .put(prefijo)
                .put(huella)
                .array();
    }

    static Encabezado leerEncabezado(InputStream origen, byte[] clave) throws IOException {
        byte[] bytes = origen.readNBytes(LONGITUD_ENCABEZADO);
        if (bytes.length < LONGITUD_ENCABEZADO
                || !Arrays.equals(Arrays.copyOf(bytes, MARCA.length), MARCA)) {
            throw new RespaldoInvalidoException("El archivo no es un respaldo de TIPI 3.0: falta la marca TIPIRESP.");
        }
        ByteBuffer lector = ByteBuffer.wrap(bytes, MARCA.length, bytes.length - MARCA.length);
        byte version = lector.get();
        if (version != VERSION) {
            throw new RespaldoInvalidoException("La versión de formato " + version
                    + " del respaldo no está soportada; esta aplicación lee la versión " + VERSION + ".");
        }
        int tamanoSegmento = lector.getInt();
        if (tamanoSegmento < TAMANO_SEGMENTO_MINIMO || tamanoSegmento > TAMANO_SEGMENTO_MAXIMO) {
            throw new RespaldoInvalidoException("El encabezado del respaldo declara un tamaño de segmento no válido.");
        }
        byte[] prefijo = new byte[LONGITUD_PREFIJO];
        lector.get(prefijo);
        byte[] huella = new byte[ClaveRespaldo.LONGITUD_HUELLA];
        lector.get(huella);
        byte[] esperada = ClaveRespaldo.huella(clave);
        if (!MessageDigest.isEqual(huella, esperada)) {
            throw new RespaldoInvalidoException("La clave no corresponde a este respaldo: su huella es "
                    + HexFormat.of().formatHex(esperada) + " y el respaldo se cifró con la clave de huella "
                    + HexFormat.of().formatHex(huella) + ".");
        }
        return new Encabezado(bytes, tamanoSegmento, prefijo, huella);
    }

    static byte[] nonce(byte[] prefijo, long segmento) {
        return ByteBuffer.allocate(LONGITUD_NONCE)
                .put(prefijo)
                .putInt((int) segmento)
                .array();
    }

    static byte[] datosAsociados(byte[] encabezado, long segmento, boolean ultimo) {
        return ByteBuffer.allocate(encabezado.length + Long.BYTES + 1)
                .put(encabezado)
                .putLong(segmento)
                .put((byte) (ultimo ? 1 : 0))
                .array();
    }
}
