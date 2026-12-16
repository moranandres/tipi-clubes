package ec.edu.ups.tipi.common;

import lombok.Getter;

import java.time.Duration;

@Getter
public class DemasiadasSolicitudesException extends RuntimeException {

    private static final long SEGUNDOS_POR_MINUTO = 60;

    private final long segundosDeEspera;

    public DemasiadasSolicitudesException(String motivo, Duration espera) {
        super(mensaje(motivo, segundosRedondeados(espera)));
        this.segundosDeEspera = segundosRedondeados(espera);
    }

    public long minutosDeEspera() {
        return minutos(segundosDeEspera);
    }

    private static long segundosRedondeados(Duration espera) {
        long segundos = espera.getSeconds() + (espera.getNano() > 0 ? 1 : 0);
        return Math.max(1, segundos);
    }

    private static long minutos(long segundos) {
        return (segundos + SEGUNDOS_POR_MINUTO - 1) / SEGUNDOS_POR_MINUTO;
    }

    private static String mensaje(String motivo, long segundos) {
        long minutos = minutos(segundos);
        return motivo + ". Espera " + minutos + (minutos == 1 ? " minuto." : " minutos.");
    }
}
