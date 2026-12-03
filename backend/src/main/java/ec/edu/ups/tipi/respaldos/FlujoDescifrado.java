package ec.edu.ups.tipi.respaldos;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.InputStream;
import java.security.GeneralSecurityException;
import java.util.Objects;

final class FlujoDescifrado extends InputStream {

    private static final int SIN_PENDIENTE = -1;

    private final InputStream origen;
    private final FormatoRespaldo.Encabezado encabezado;
    private final SecretKeySpec clave;
    private final Cipher descifrador;
    private final byte[] bloque;
    private byte[] claro = new byte[0];
    private int posicion;
    private long segmento;
    private int pendiente = SIN_PENDIENTE;
    private boolean terminado;

    FlujoDescifrado(InputStream origen, byte[] clave) throws IOException {
        if (clave == null || clave.length != ClaveRespaldo.LONGITUD) {
            throw new IllegalArgumentException("La clave de respaldo debe tener " + ClaveRespaldo.LONGITUD + " bytes.");
        }
        this.origen = Objects.requireNonNull(origen);
        this.encabezado = FormatoRespaldo.leerEncabezado(origen, clave);
        this.clave = new SecretKeySpec(clave, "AES");
        try {
            this.descifrador = Cipher.getInstance(FormatoRespaldo.ALGORITMO);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM no está disponible en esta JVM", e);
        }
        this.bloque = new byte[encabezado.tamanoSegmento() + FormatoRespaldo.LONGITUD_ETIQUETA];
    }

    @Override
    public int read() throws IOException {
        while (posicion == claro.length) {
            if (!cargar()) {
                return -1;
            }
        }
        return claro[posicion++] & 0xff;
    }

    @Override
    public int read(byte[] destino, int desde, int longitud) throws IOException {
        Objects.checkFromIndexSize(desde, longitud, destino.length);
        if (longitud == 0) {
            return 0;
        }
        while (posicion == claro.length) {
            if (!cargar()) {
                return -1;
            }
        }
        int copiar = Math.min(longitud, claro.length - posicion);
        System.arraycopy(claro, posicion, destino, desde, copiar);
        posicion += copiar;
        return copiar;
    }

    @Override
    public void close() throws IOException {
        origen.close();
    }

    private boolean cargar() throws IOException {
        if (terminado) {
            return false;
        }
        int leidos = 0;
        if (pendiente != SIN_PENDIENTE) {
            bloque[0] = (byte) pendiente;
            leidos = 1;
            pendiente = SIN_PENDIENTE;
        }
        leidos += origen.readNBytes(bloque, leidos, bloque.length - leidos);
        boolean ultimo;
        if (leidos < bloque.length) {
            ultimo = true;
        } else {
            int siguiente = origen.read();
            ultimo = siguiente < 0;
            pendiente = ultimo ? SIN_PENDIENTE : siguiente;
        }
        if (leidos < FormatoRespaldo.LONGITUD_ETIQUETA) {
            throw new RespaldoInvalidoException("El respaldo está incompleto: termina antes del segmento final.");
        }
        if (segmento > FormatoRespaldo.MAXIMO_SEGMENTOS) {
            throw new RespaldoInvalidoException("El respaldo supera la cantidad máxima de segmentos del formato.");
        }
        try {
            descifrador.init(Cipher.DECRYPT_MODE, clave, new GCMParameterSpec(FormatoRespaldo.BITS_ETIQUETA,
                    FormatoRespaldo.nonce(encabezado.prefijo(), segmento)));
            descifrador.updateAAD(FormatoRespaldo.datosAsociados(encabezado.bytes(), segmento, ultimo));
            claro = descifrador.doFinal(bloque, 0, leidos);
        } catch (AEADBadTagException e) {
            throw new RespaldoInvalidoException("El segmento " + segmento
                    + " no supera la verificación de integridad: el respaldo está alterado, truncado o desordenado.", e);
        } catch (GeneralSecurityException e) {
            throw new RespaldoInvalidoException("No se pudo descifrar el segmento " + segmento + " del respaldo.", e);
        }
        posicion = 0;
        segmento++;
        terminado = ultimo;
        return true;
    }
}
