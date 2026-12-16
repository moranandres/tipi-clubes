package ec.edu.ups.tipi.security;

import ec.edu.ups.tipi.common.DemasiadasSolicitudesException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

public final class LimitePorIp {

    private static final String IP_DESCONOCIDA = "desconocida";

    private final String motivo;
    private final int maximo;
    private final Duration ventana;
    private final Clock reloj;
    private final ConcurrentHashMap<String, Deque<Instant>> marcasPorIp = new ConcurrentHashMap<>();
    private final AtomicReference<Instant> ultimaLimpieza;

    public LimitePorIp(String motivo, int maximo, Duration ventana, Clock reloj) {
        if (maximo < 0) {
            throw new IllegalArgumentException("El máximo de solicitudes por IP no puede ser negativo.");
        }
        if (maximo > 0 && (ventana == null || ventana.isNegative() || ventana.isZero())) {
            throw new IllegalArgumentException("La ventana del límite por IP debe ser mayor que cero.");
        }
        this.motivo = motivo;
        this.maximo = maximo;
        this.ventana = ventana;
        this.reloj = reloj;
        this.ultimaLimpieza = new AtomicReference<>(reloj.instant());
    }

    public boolean activo() {
        return maximo > 0;
    }

    public void comprobar(String ip) {
        if (!activo()) {
            return;
        }
        Instant ahora = reloj.instant();
        limpiarSiCorresponde(ahora);
        Duration[] espera = new Duration[1];
        marcasPorIp.computeIfPresent(clave(ip), (clave, marcas) -> {
            descartarVencidas(marcas, ahora);
            if (marcas.size() >= maximo) {
                espera[0] = esperaDesde(marcas.peekFirst(), ahora);
            }
            return marcas.isEmpty() ? null : marcas;
        });
        if (espera[0] != null) {
            throw new DemasiadasSolicitudesException(motivo, espera[0]);
        }
    }

    public void registrar(String ip) {
        anotar(ip, false);
    }

    public void consumir(String ip) {
        anotar(ip, true);
    }

    int ipsRegistradas() {
        return marcasPorIp.size();
    }

    private void anotar(String ip, boolean comprobarAntes) {
        if (!activo()) {
            return;
        }
        Instant ahora = reloj.instant();
        limpiarSiCorresponde(ahora);
        Duration[] espera = new Duration[1];
        marcasPorIp.compute(clave(ip), (clave, previas) -> {
            Deque<Instant> marcas = previas == null ? new ArrayDeque<>() : previas;
            descartarVencidas(marcas, ahora);
            if (comprobarAntes && marcas.size() >= maximo) {
                espera[0] = esperaDesde(marcas.peekFirst(), ahora);
                return marcas;
            }
            marcas.addLast(ahora);
            while (marcas.size() > maximo) {
                marcas.removeFirst();
            }
            return marcas;
        });
        if (espera[0] != null) {
            throw new DemasiadasSolicitudesException(motivo, espera[0]);
        }
    }

    private void limpiarSiCorresponde(Instant ahora) {
        Instant anterior = ultimaLimpieza.get();
        if (ahora.isBefore(anterior.plus(ventana)) || !ultimaLimpieza.compareAndSet(anterior, ahora)) {
            return;
        }
        for (String ip : marcasPorIp.keySet()) {
            marcasPorIp.computeIfPresent(ip, (clave, marcas) -> {
                descartarVencidas(marcas, ahora);
                return marcas.isEmpty() ? null : marcas;
            });
        }
    }

    private void descartarVencidas(Deque<Instant> marcas, Instant ahora) {
        Instant limite = ahora.minus(ventana);
        while (!marcas.isEmpty() && !marcas.peekFirst().isAfter(limite)) {
            marcas.removeFirst();
        }
    }

    private Duration esperaDesde(Instant masAntigua, Instant ahora) {
        Duration espera = Duration.between(ahora, masAntigua.plus(ventana));
        return espera.isNegative() || espera.isZero() ? Duration.ofSeconds(1) : espera;
    }

    private static String clave(String ip) {
        return ip == null || ip.isBlank() ? IP_DESCONOCIDA : ip;
    }
}
