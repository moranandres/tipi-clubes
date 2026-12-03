package ec.edu.ups.tipi.respaldos;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

final class SalidaMedida extends FilterOutputStream {

    private final MessageDigest resumen;
    private long bytes;

    SalidaMedida(OutputStream destino) {
        super(destino);
        this.resumen = sha256();
    }

    @Override
    public void write(int valor) throws IOException {
        out.write(valor);
        resumen.update((byte) valor);
        bytes++;
    }

    @Override
    public void write(byte[] datos, int desde, int longitud) throws IOException {
        out.write(datos, desde, longitud);
        resumen.update(datos, desde, longitud);
        bytes += longitud;
    }

    @Override
    public void close() throws IOException {
        out.flush();
    }

    EntradaManifiesto entrada(String ruta) {
        return new EntradaManifiesto(ruta, bytes, HexFormat.of().formatHex(resumen.digest()));
    }

    static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("El algoritmo SHA-256 no está disponible", e);
        }
    }
}
