package ec.edu.ups.tipi.respaldos;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CifradoRespaldoTest {

    private static final SecureRandom AZAR = new SecureRandom();
    private static final int SEGMENTO = 4096;
    private static final int CIFRADO_POR_SEGMENTO = SEGMENTO + FormatoRespaldo.LONGITUD_ETIQUETA;
    private static final int ENCABEZADO = FormatoRespaldo.LONGITUD_ENCABEZADO;

    private final byte[] clave = aleatorio(32);

    @Test
    void idaYVueltaConVariosSegmentos() throws IOException {
        byte[] claro = aleatorio(SEGMENTO * 3 + SEGMENTO / 2);

        byte[] cifrado = cifrar(claro, clave, SEGMENTO);

        assertThat(cifrado).hasSize(ENCABEZADO + 3 * CIFRADO_POR_SEGMENTO + SEGMENTO / 2
                + FormatoRespaldo.LONGITUD_ETIQUETA);
        assertThat(descifrar(cifrado, clave)).isEqualTo(claro);
    }

    @Test
    void idaYVueltaConUnMultiploExactoDelSegmentoYEscrituraByteAByte() throws IOException {
        byte[] claro = aleatorio(SEGMENTO * 2);
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try (CifradoRespaldo cifrador = new CifradoRespaldo(salida, clave, SEGMENTO)) {
            for (byte valor : claro) {
                cifrador.write(valor);
            }
        }

        byte[] cifrado = salida.toByteArray();

        assertThat(cifrado).hasSize(ENCABEZADO + 2 * CIFRADO_POR_SEGMENTO);
        assertThat(descifrar(cifrado, clave)).isEqualTo(claro);
        assertThatThrownBy(() -> descifrar(Arrays.copyOf(cifrado, ENCABEZADO + CIFRADO_POR_SEGMENTO), clave))
                .isInstanceOf(RespaldoInvalidoException.class)
                .hasMessageContaining("segmento 0");
    }

    @Test
    void idaYVueltaConElSegmentoPorDefectoDeUnMebibyte() throws IOException {
        byte[] claro = aleatorio((1 << 20) * 2 + 12345);
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try (CifradoRespaldo cifrador = new CifradoRespaldo(salida, clave)) {
            cifrador.write(claro);
        }

        assertThat(descifrar(salida.toByteArray(), clave)).isEqualTo(claro);
    }

    @Test
    void idaYVueltaConUnFlujoVacio() throws IOException {
        byte[] cifrado = cifrar(new byte[0], clave, SEGMENTO);

        assertThat(cifrado).hasSize(ENCABEZADO + FormatoRespaldo.LONGITUD_ETIQUETA);
        assertThat(descifrar(cifrado, clave)).isEmpty();
    }

    @Test
    void unaClaveEquivocadaSeRechazaPorSuHuellaAntesDeDescifrar() throws IOException {
        byte[] cifrado = cifrar(aleatorio(100), clave, SEGMENTO);

        assertThatThrownBy(() -> descifrar(cifrado, aleatorio(32)))
                .isInstanceOf(RespaldoInvalidoException.class)
                .hasMessageContaining("La clave no corresponde a este respaldo")
                .hasMessageContaining("huella")
                .hasMessageContaining(ClaveRespaldo.huellaHex(clave));
    }

    @Test
    void unByteAlteradoSeDetecta() throws IOException {
        byte[] cifrado = cifrar(aleatorio(SEGMENTO * 2 + 10), clave, SEGMENTO);
        cifrado[ENCABEZADO + CIFRADO_POR_SEGMENTO + 10] ^= 0x01;

        assertThatThrownBy(() -> descifrar(cifrado, clave))
                .isInstanceOf(RespaldoInvalidoException.class)
                .hasMessageContaining("segmento 1");
    }

    @Test
    void unEncabezadoAlteradoSeDetecta() throws IOException {
        byte[] cifrado = cifrar(aleatorio(50), clave, SEGMENTO);
        cifrado[FormatoRespaldo.MARCA.length + 1 + Integer.BYTES] ^= 0x01;

        assertThatThrownBy(() -> descifrar(cifrado, clave))
                .isInstanceOf(RespaldoInvalidoException.class)
                .hasMessageContaining("integridad");
    }

    @Test
    void elUltimoSegmentoTruncadoSeDetecta() throws IOException {
        byte[] cifrado = cifrar(aleatorio(SEGMENTO * 2 + 100), clave, SEGMENTO);

        assertThatThrownBy(() -> descifrar(Arrays.copyOf(cifrado, cifrado.length - 5), clave))
                .isInstanceOf(RespaldoInvalidoException.class);
        assertThatThrownBy(() -> descifrar(Arrays.copyOf(cifrado, ENCABEZADO + 2 * CIFRADO_POR_SEGMENTO), clave))
                .isInstanceOf(RespaldoInvalidoException.class)
                .hasMessageContaining("segmento 1");
        assertThatThrownBy(() -> descifrar(Arrays.copyOf(cifrado, ENCABEZADO), clave))
                .isInstanceOf(RespaldoInvalidoException.class)
                .hasMessageContaining("incompleto");
    }

    @Test
    void dosSegmentosIntercambiadosSeDetectan() throws IOException {
        byte[] cifrado = cifrar(aleatorio(SEGMENTO * 3), clave, SEGMENTO);
        byte[] alterado = cifrado.clone();
        System.arraycopy(cifrado, ENCABEZADO, alterado, ENCABEZADO + CIFRADO_POR_SEGMENTO, CIFRADO_POR_SEGMENTO);
        System.arraycopy(cifrado, ENCABEZADO + CIFRADO_POR_SEGMENTO, alterado, ENCABEZADO, CIFRADO_POR_SEGMENTO);

        assertThatThrownBy(() -> descifrar(alterado, clave))
                .isInstanceOf(RespaldoInvalidoException.class)
                .hasMessageContaining("segmento 0");
    }

    @Test
    void elEncabezadoNoContieneLaClave() throws IOException {
        byte[] claro = "contenido de prueba".getBytes(StandardCharsets.UTF_8);
        byte[] cifrado = cifrar(claro, clave, SEGMENTO);
        byte[] encabezado = Arrays.copyOf(cifrado, ENCABEZADO);

        assertThat(Arrays.copyOf(encabezado, 8)).isEqualTo("TIPIRESP".getBytes(StandardCharsets.US_ASCII));
        assertThat(encabezado[8]).isEqualTo((byte) 1);
        assertThat(Arrays.copyOfRange(encabezado, ENCABEZADO - 8, ENCABEZADO)).isEqualTo(ClaveRespaldo.huella(clave));
        assertThat(contiene(cifrado, clave)).isFalse();
        assertThat(contiene(cifrado, Base64.getEncoder().encode(clave))).isFalse();
        assertThat(contiene(cifrado, claro)).isFalse();
    }

    @Test
    void unArchivoAjenoSeRechazaPorSuMarca() {
        assertThatThrownBy(() -> descifrar(aleatorio(200), clave))
                .isInstanceOf(RespaldoInvalidoException.class)
                .hasMessageContaining("TIPIRESP");
    }

    static byte[] aleatorio(int longitud) {
        byte[] datos = new byte[longitud];
        AZAR.nextBytes(datos);
        return datos;
    }

    static boolean contiene(byte[] datos, byte[] buscado) {
        outer:
        for (int i = 0; i <= datos.length - buscado.length; i++) {
            for (int j = 0; j < buscado.length; j++) {
                if (datos[i + j] != buscado[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    private static byte[] cifrar(byte[] claro, byte[] clave, int segmento) throws IOException {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try (CifradoRespaldo cifrador = new CifradoRespaldo(salida, clave, segmento)) {
            cifrador.write(claro);
        }
        return salida.toByteArray();
    }

    private static byte[] descifrar(byte[] cifrado, byte[] clave) throws IOException {
        try (InputStream claro = LectorRespaldo.descifrar(new ByteArrayInputStream(cifrado), clave)) {
            return claro.readAllBytes();
        }
    }
}
