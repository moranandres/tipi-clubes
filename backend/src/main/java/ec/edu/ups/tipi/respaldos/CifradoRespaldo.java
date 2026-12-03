package ec.edu.ups.tipi.respaldos;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.OutputStream;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Objects;

public class CifradoRespaldo extends OutputStream {

    private static final SecureRandom AZAR = new SecureRandom();

    private final OutputStream destino;
    private final SecretKeySpec clave;
    private final Cipher cifrador;
    private final byte[] encabezado;
    private final byte[] prefijo;
    private final byte[] bufer;
    private int ocupado;
    private long segmento;
    private boolean cerrado;

    public CifradoRespaldo(OutputStream destino, byte[] clave) throws IOException {
        this(destino, clave, FormatoRespaldo.TAMANO_SEGMENTO);
    }

    CifradoRespaldo(OutputStream destino, byte[] clave, int tamanoSegmento) throws IOException {
        if (clave == null || clave.length != ClaveRespaldo.LONGITUD) {
            throw new IllegalArgumentException("La clave de respaldo debe tener " + ClaveRespaldo.LONGITUD + " bytes.");
        }
        if (tamanoSegmento < FormatoRespaldo.TAMANO_SEGMENTO_MINIMO
                || tamanoSegmento > FormatoRespaldo.TAMANO_SEGMENTO_MAXIMO) {
            throw new IllegalArgumentException("Tamaño de segmento no válido: " + tamanoSegmento);
        }
        this.destino = Objects.requireNonNull(destino);
        this.clave = new SecretKeySpec(clave, "AES");
        try {
            this.cifrador = Cipher.getInstance(FormatoRespaldo.ALGORITMO);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM no está disponible en esta JVM", e);
        }
        this.prefijo = new byte[FormatoRespaldo.LONGITUD_PREFIJO];
        AZAR.nextBytes(prefijo);
        this.encabezado = FormatoRespaldo.encabezado(tamanoSegmento, prefijo, ClaveRespaldo.huella(clave));
        this.bufer = new byte[tamanoSegmento];
        destino.write(encabezado);
    }

    @Override
    public void write(int valor) throws IOException {
        asegurarAbierto();
        if (ocupado == bufer.length) {
            emitir(false);
        }
        bufer[ocupado++] = (byte) valor;
    }

    @Override
    public void write(byte[] datos, int desde, int longitud) throws IOException {
        Objects.checkFromIndexSize(desde, longitud, datos.length);
        asegurarAbierto();
        while (longitud > 0) {
            if (ocupado == bufer.length) {
                emitir(false);
            }
            int copiar = Math.min(longitud, bufer.length - ocupado);
            System.arraycopy(datos, desde, bufer, ocupado, copiar);
            ocupado += copiar;
            desde += copiar;
            longitud -= copiar;
        }
    }

    @Override
    public void flush() throws IOException {
        destino.flush();
    }

    @Override
    public void close() throws IOException {
        if (cerrado) {
            return;
        }
        cerrado = true;
        try {
            emitir(true);
            destino.flush();
        } finally {
            destino.close();
        }
    }

    private void emitir(boolean ultimo) throws IOException {
        if (segmento > FormatoRespaldo.MAXIMO_SEGMENTOS) {
            throw new IOException("El respaldo supera la cantidad máxima de segmentos del formato.");
        }
        byte[] cifrado;
        try {
            cifrador.init(Cipher.ENCRYPT_MODE, clave,
                    new GCMParameterSpec(FormatoRespaldo.BITS_ETIQUETA, FormatoRespaldo.nonce(prefijo, segmento)));
            cifrador.updateAAD(FormatoRespaldo.datosAsociados(encabezado, segmento, ultimo));
            cifrado = cifrador.doFinal(bufer, 0, ocupado);
        } catch (GeneralSecurityException e) {
            throw new IOException("No se pudo cifrar el segmento " + segmento + " del respaldo.", e);
        }
        destino.write(cifrado);
        segmento++;
        ocupado = 0;
    }

    private void asegurarAbierto() throws IOException {
        if (cerrado) {
            throw new IOException("El flujo cifrado del respaldo ya está cerrado.");
        }
    }
}
