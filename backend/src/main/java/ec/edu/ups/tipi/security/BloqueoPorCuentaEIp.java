package ec.edu.ups.tipi.security;

import ec.edu.ups.tipi.common.DemasiadasSolicitudesException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

public final class BloqueoPorCuentaEIp {

    private static final String IP_DESCONOCIDA = "desconocida";
    private static final String PREFIJO_USUARIO = "u:";
    private static final String PREFIJO_IDENTIFICADOR = "i:";

    private final String motivo;
    private final int maximo;
    private final Duration bloqueo;
    private final int umbralDeAlerta;
    private final Duration ventanaDeAlerta;
    private final Clock reloj;
    private final ConcurrentHashMap<String, Pareja> parejas = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Alerta> cuentas = new ConcurrentHashMap<>();
    private final AtomicReference<Instant> ultimaLimpieza;

    public BloqueoPorCuentaEIp(String motivo, int maximo, Duration bloqueo, int umbralDeAlerta,
                               Duration ventanaDeAlerta, Clock reloj) {
        if (maximo < 0 || umbralDeAlerta < 0) {
            throw new IllegalArgumentException("Los límites de intentos por cuenta no pueden ser negativos.");
        }
        if (maximo > 0 && !positiva(bloqueo)) {
            throw new IllegalArgumentException("La duración del bloqueo por cuenta y conexión debe ser mayor que cero.");
        }
        if (umbralDeAlerta > 0 && !positiva(ventanaDeAlerta)) {
            throw new IllegalArgumentException("La ventana de la alerta por cuenta debe ser mayor que cero.");
        }
        this.motivo = motivo;
        this.maximo = maximo;
        this.bloqueo = bloqueo;
        this.umbralDeAlerta = umbralDeAlerta;
        this.ventanaDeAlerta = ventanaDeAlerta;
        this.reloj = reloj;
        this.ultimaLimpieza = new AtomicReference<>(reloj.instant());
    }

    public static String cuentaDe(Long usuarioId, String identificador) {
        if (usuarioId != null) {
            return PREFIJO_USUARIO + usuarioId;
        }
        String normalizado = identificador == null ? "" : identificador.trim().toLowerCase(Locale.ROOT);
        return PREFIJO_IDENTIFICADOR + normalizado;
    }

    public int maximo() {
        return maximo;
    }

    public Duration duracionDelBloqueo() {
        return bloqueo;
    }

    public int umbralDeAlerta() {
        return umbralDeAlerta;
    }

    public Duration ventanaDeAlerta() {
        return ventanaDeAlerta;
    }

    public void comprobar(String cuenta, String ip) {
        if (maximo <= 0) {
            return;
        }
        Instant ahora = reloj.instant();
        limpiarSiCorresponde(ahora);
        Duration[] espera = new Duration[1];
        parejas.computeIfPresent(clave(cuenta, ip), (clave, pareja) -> {
            if (pareja.bloqueadaHasta != null && ahora.isBefore(pareja.bloqueadaHasta)) {
                espera[0] = Duration.between(ahora, pareja.bloqueadaHasta);
                return pareja;
            }
            pareja.bloqueadaHasta = null;
            pareja.descartarVencidos(ahora.minus(bloqueo));
            return pareja.vacia() ? null : pareja;
        });
        if (espera[0] != null) {
            throw new DemasiadasSolicitudesException(motivo, espera[0]);
        }
    }

    public Fallo registrarFallo(String cuenta, String ip, boolean cuentaExistente) {
        Instant ahora = reloj.instant();
        limpiarSiCorresponde(ahora);
        boolean bloqueoNuevo = maximo > 0 && anotarEnPareja(clave(cuenta, ip), ahora);
        boolean alertaNueva = cuentaExistente && umbralDeAlerta > 0 && anotarEnCuenta(cuenta, ahora);
        return new Fallo(bloqueoNuevo, alertaNueva);
    }

    public DemasiadasSolicitudesException bloqueoRecienAplicado() {
        return new DemasiadasSolicitudesException(motivo, bloqueo);
    }

    public void limpiar(String cuenta, String ip) {
        parejas.remove(clave(cuenta, ip));
    }

    int parejasRegistradas() {
        return parejas.size();
    }

    int cuentasRegistradas() {
        return cuentas.size();
    }

    private boolean anotarEnPareja(String clave, Instant ahora) {
        boolean[] bloqueada = new boolean[1];
        parejas.compute(clave, (llave, previa) -> {
            Pareja pareja = previa == null ? new Pareja() : previa;
            if (pareja.bloqueadaHasta != null && ahora.isBefore(pareja.bloqueadaHasta)) {
                return pareja;
            }
            pareja.bloqueadaHasta = null;
            pareja.descartarVencidos(ahora.minus(bloqueo));
            pareja.fallos.addLast(ahora);
            if (pareja.fallos.size() >= maximo) {
                pareja.fallos.clear();
                pareja.bloqueadaHasta = ahora.plus(bloqueo);
                bloqueada[0] = true;
            }
            return pareja;
        });
        return bloqueada[0];
    }

    private boolean anotarEnCuenta(String cuenta, Instant ahora) {
        boolean[] alertada = new boolean[1];
        cuentas.compute(cuenta, (llave, previa) -> {
            Alerta alerta = previa == null ? new Alerta() : previa;
            alerta.descartarVencidas(ahora.minus(ventanaDeAlerta));
            alerta.marcas.addLast(ahora);
            while (alerta.marcas.size() > umbralDeAlerta) {
                alerta.marcas.removeFirst();
            }
            boolean silenciada = alerta.silenciadaHasta != null && ahora.isBefore(alerta.silenciadaHasta);
            if (alerta.marcas.size() >= umbralDeAlerta && !silenciada) {
                alerta.silenciadaHasta = ahora.plus(ventanaDeAlerta);
                alertada[0] = true;
            }
            return alerta;
        });
        return alertada[0];
    }

    private void limpiarSiCorresponde(Instant ahora) {
        Duration intervalo = intervaloDeLimpieza();
        Instant anterior = ultimaLimpieza.get();
        if (intervalo == null || ahora.isBefore(anterior.plus(intervalo))
                || !ultimaLimpieza.compareAndSet(anterior, ahora)) {
            return;
        }
        for (String clave : parejas.keySet()) {
            parejas.computeIfPresent(clave, (llave, pareja) -> {
                if (pareja.bloqueadaHasta != null && !ahora.isBefore(pareja.bloqueadaHasta)) {
                    pareja.bloqueadaHasta = null;
                }
                pareja.descartarVencidos(ahora.minus(bloqueo));
                return pareja.vacia() ? null : pareja;
            });
        }
        for (String cuenta : cuentas.keySet()) {
            cuentas.computeIfPresent(cuenta, (llave, alerta) -> {
                alerta.descartarVencidas(ahora.minus(ventanaDeAlerta));
                boolean silenciada = alerta.silenciadaHasta != null && ahora.isBefore(alerta.silenciadaHasta);
                return alerta.marcas.isEmpty() && !silenciada ? null : alerta;
            });
        }
    }

    private Duration intervaloDeLimpieza() {
        if (maximo > 0) {
            return bloqueo;
        }
        return umbralDeAlerta > 0 ? ventanaDeAlerta : null;
    }

    private static boolean positiva(Duration duracion) {
        return duracion != null && !duracion.isNegative() && !duracion.isZero();
    }

    private static String clave(String cuenta, String ip) {
        String conexion = ip == null || ip.isBlank() ? IP_DESCONOCIDA : ip;
        return cuenta + "|" + conexion;
    }

    public record Fallo(boolean bloqueoNuevo, boolean alertaNueva) {
    }

    private static final class Pareja {
        private final Deque<Instant> fallos = new ArrayDeque<>();
        private Instant bloqueadaHasta;

        private void descartarVencidos(Instant limite) {
            while (!fallos.isEmpty() && !fallos.peekFirst().isAfter(limite)) {
                fallos.removeFirst();
            }
        }

        private boolean vacia() {
            return fallos.isEmpty() && bloqueadaHasta == null;
        }
    }

    private static final class Alerta {
        private final Deque<Instant> marcas = new ArrayDeque<>();
        private Instant silenciadaHasta;

        private void descartarVencidas(Instant limite) {
            while (!marcas.isEmpty() && !marcas.peekFirst().isAfter(limite)) {
                marcas.removeFirst();
            }
        }
    }
}
