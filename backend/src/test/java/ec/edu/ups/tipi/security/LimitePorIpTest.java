package ec.edu.ups.tipi.security;

import ec.edu.ups.tipi.common.DemasiadasSolicitudesException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LimitePorIpTest {

    private static final String IP_A = "203.0.113.10";
    private static final String IP_B = "203.0.113.20";
    private static final Duration VENTANA = Duration.ofMinutes(15);

    private final RelojMovible reloj = new RelojMovible(Instant.parse("2026-12-16T15:00:00Z"));

    @Test
    void bloqueaLaIpAlLlegarAlLimiteDeFallidos() {
        LimitePorIp limite = limite(3);
        for (int intento = 0; intento < 3; intento++) {
            assertThatCode(() -> limite.comprobar(IP_A)).doesNotThrowAnyException();
            limite.registrar(IP_A);
        }

        assertThatThrownBy(() -> limite.comprobar(IP_A))
                .isInstanceOf(DemasiadasSolicitudesException.class)
                .hasMessage("Demasiados intentos de prueba. Espera 15 minutos.");
    }

    @Test
    void calculaLaEsperaDesdeElIntentoMasAntiguoDeLaVentana() {
        LimitePorIp limite = limite(3);
        limite.registrar(IP_A);
        reloj.avanzar(Duration.ofMinutes(1));
        limite.registrar(IP_A);
        reloj.avanzar(Duration.ofMinutes(1));
        limite.registrar(IP_A);
        reloj.avanzar(Duration.ofMinutes(1).plusSeconds(30));

        assertThatThrownBy(() -> limite.comprobar(IP_A))
                .isInstanceOfSatisfying(DemasiadasSolicitudesException.class, error -> {
                    assertThat(error.getSegundosDeEspera()).isEqualTo(Duration.ofMinutes(11).plusSeconds(30).toSeconds());
                    assertThat(error.minutosDeEspera()).isEqualTo(12);
                });
    }

    @Test
    void seLiberaCuandoPasaLaVentana() {
        LimitePorIp limite = limite(2);
        limite.registrar(IP_A);
        limite.registrar(IP_A);
        assertThatThrownBy(() -> limite.comprobar(IP_A)).isInstanceOf(DemasiadasSolicitudesException.class);

        reloj.avanzar(VENTANA.minusSeconds(1));
        assertThatThrownBy(() -> limite.comprobar(IP_A)).isInstanceOf(DemasiadasSolicitudesException.class);

        reloj.avanzar(Duration.ofSeconds(1));
        assertThatCode(() -> limite.comprobar(IP_A)).doesNotThrowAnyException();
    }

    @Test
    void dosIpsDistintasNoSeAfectan() {
        LimitePorIp limite = limite(2);
        limite.registrar(IP_A);
        limite.registrar(IP_A);

        assertThatThrownBy(() -> limite.comprobar(IP_A)).isInstanceOf(DemasiadasSolicitudesException.class);
        assertThatCode(() -> limite.comprobar(IP_B)).doesNotThrowAnyException();
    }

    @Test
    void consumirCuentaCadaConsultaYRechazaLaQueExcede() {
        LimitePorIp limite = limite(3);
        for (int consulta = 0; consulta < 3; consulta++) {
            assertThatCode(() -> limite.consumir(IP_A)).doesNotThrowAnyException();
        }

        assertThatThrownBy(() -> limite.consumir(IP_A)).isInstanceOf(DemasiadasSolicitudesException.class);
        assertThatCode(() -> limite.consumir(IP_B)).doesNotThrowAnyException();
    }

    @Test
    void conCeroQuedaApagado() {
        LimitePorIp limite = limite(0);
        for (int intento = 0; intento < 1000; intento++) {
            limite.registrar(IP_A);
            limite.consumir(IP_A);
        }

        assertThat(limite.activo()).isFalse();
        assertThatCode(() -> limite.comprobar(IP_A)).doesNotThrowAnyException();
        assertThat(limite.ipsRegistradas()).isZero();
    }

    @Test
    void limpiaLasIpsSinIntentosVigentesParaQueLaMemoriaNoCrezca() {
        LimitePorIp limite = limite(5);
        for (int ip = 0; ip < 500; ip++) {
            limite.registrar("198.51.100." + (ip % 250) + "-" + ip);
        }
        assertThat(limite.ipsRegistradas()).isEqualTo(500);

        reloj.avanzar(VENTANA.plusSeconds(1));
        limite.registrar(IP_A);

        assertThat(limite.ipsRegistradas()).isEqualTo(1);
    }

    @Test
    void guardaComoMaximoElLimiteDeMarcasPorIp() {
        LimitePorIp limite = limite(3);
        for (int intento = 0; intento < 50; intento++) {
            limite.registrar(IP_A);
            reloj.avanzar(Duration.ofSeconds(1));
        }

        assertThatThrownBy(() -> limite.comprobar(IP_A))
                .isInstanceOfSatisfying(DemasiadasSolicitudesException.class, error ->
                        assertThat(error.getSegundosDeEspera()).isEqualTo(VENTANA.toSeconds() - 3));
    }

    @Test
    void rechazaValoresInvalidos() {
        assertThatThrownBy(() -> new LimitePorIp("x", -1, VENTANA, reloj)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LimitePorIp("x", 3, Duration.ZERO, reloj)).isInstanceOf(IllegalArgumentException.class);
    }

    private LimitePorIp limite(int maximo) {
        return new LimitePorIp("Demasiados intentos de prueba", maximo, VENTANA, reloj);
    }

    private static final class RelojMovible extends Clock {

        private Instant ahora;

        private RelojMovible(Instant inicio) {
            this.ahora = inicio;
        }

        void avanzar(Duration tiempo) {
            ahora = ahora.plus(tiempo);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zona) {
            return this;
        }

        @Override
        public Instant instant() {
            return ahora;
        }
    }
}
