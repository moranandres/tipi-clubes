package ec.edu.ups.tipi.respaldos;

import java.io.BufferedInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;

public record LecturaRespaldo(VerificacionRespaldo verificacion, long tamanoBytes, String sha256) {

    public static LecturaRespaldo verificar(Path archivo, byte[] clave) throws IOException {
        return leer(archivo, clave, (nombre, contenido) -> {
        });
    }

    public static LecturaRespaldo leer(Path archivo, byte[] clave, LectorRespaldo.ConsumidorEntrada consumidor)
            throws IOException {
        try (InputStream entrada = new BufferedInputStream(Files.newInputStream(archivo), 1 << 16);
             EntradaResumida resumida = new EntradaResumida(entrada)) {
            VerificacionRespaldo verificacion = LectorRespaldo.leer(resumida, clave, consumidor);
            resumida.transferTo(OutputStream.nullOutputStream());
            return new LecturaRespaldo(verificacion, resumida.bytes, HexFormat.of().formatHex(resumida.resumen.digest()));
        }
    }

    private static final class EntradaResumida extends FilterInputStream {

        private final MessageDigest resumen = SalidaMedida.sha256();
        private long bytes;

        EntradaResumida(InputStream origen) {
            super(origen);
        }

        @Override
        public int read() throws IOException {
            int valor = in.read();
            if (valor >= 0) {
                resumen.update((byte) valor);
                bytes++;
            }
            return valor;
        }

        @Override
        public int read(byte[] destino, int desde, int longitud) throws IOException {
            int leidos = in.read(destino, desde, longitud);
            if (leidos > 0) {
                resumen.update(destino, desde, leidos);
                bytes += leidos;
            }
            return leidos;
        }

        @Override
        public long skip(long cantidad) throws IOException {
            long saltados = 0;
            byte[] temporal = new byte[8192];
            while (saltados < cantidad) {
                int leidos = read(temporal, 0, (int) Math.min(temporal.length, cantidad - saltados));
                if (leidos < 0) {
                    break;
                }
                saltados += leidos;
            }
            return saltados;
        }

        @Override
        public boolean markSupported() {
            return false;
        }
    }
}
