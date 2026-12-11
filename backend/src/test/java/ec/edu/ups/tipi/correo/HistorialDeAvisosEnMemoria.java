package ec.edu.ups.tipi.correo;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public final class HistorialDeAvisosEnMemoria {

    private final List<AvisoCorreo> filas = new ArrayList<>();
    private final AtomicLong secuencia = new AtomicLong();
    private final AvisoCorreoRepository repositorio = mock(AvisoCorreoRepository.class);

    public HistorialDeAvisosEnMemoria() {
        when(repositorio.saveAndFlush(any(AvisoCorreo.class))).thenAnswer(invocacion -> {
            AvisoCorreo aviso = invocacion.getArgument(0);
            aviso.setId(secuencia.incrementAndGet());
            filas.add(aviso);
            return aviso;
        });
        when(repositorio.existsByTipoAndRespaldoIdAndEstado(any(), any(), any())).thenAnswer(invocacion ->
                filas.stream().anyMatch(fila -> fila.getTipo() == invocacion.getArgument(0)
                        && Objects.equals(fila.getRespaldoId(), invocacion.getArgument(1))
                        && fila.getEstado() == invocacion.getArgument(2)));
        when(repositorio.existsByTipoAndCertificadoIdAndEstado(any(), any(), any())).thenAnswer(invocacion ->
                filas.stream().anyMatch(fila -> fila.getTipo() == invocacion.getArgument(0)
                        && Objects.equals(fila.getCertificadoId(), invocacion.getArgument(1))
                        && fila.getEstado() == invocacion.getArgument(2)));
        when(repositorio.existsByTipoAndEstadoAndFechaGreaterThanEqual(any(), any(), any())).thenAnswer(invocacion ->
                filas.stream().anyMatch(fila -> fila.getTipo() == invocacion.getArgument(0)
                        && fila.getEstado() == invocacion.getArgument(1)
                        && !fila.getFecha().isBefore(invocacion.getArgument(2))));
        when(repositorio.countByTipoAndEstadoAndFechaAfter(any(), any(), any())).thenAnswer(invocacion ->
                filas.stream().filter(fila -> fila.getTipo() == invocacion.getArgument(0)
                        && fila.getEstado() == invocacion.getArgument(1)
                        && fila.getFecha().isAfter(invocacion.getArgument(2))).count());
        when(repositorio.countByTipoAndSolicitadoPorAndFechaAfter(any(), any(), any())).thenAnswer(invocacion ->
                filas.stream().filter(fila -> fila.getTipo() == invocacion.getArgument(0)
                        && Objects.equals(fila.getSolicitadoPor(), invocacion.getArgument(1))
                        && fila.getFecha().isAfter(invocacion.getArgument(2))).count());
        when(repositorio.findFirstByTipoOrderByFechaDescIdDesc(any())).thenAnswer(invocacion ->
                ultima(filas.stream().filter(fila -> fila.getTipo() == invocacion.getArgument(0)).toList()));
        when(repositorio.findFirstByTipoNotOrderByFechaDescIdDesc(any())).thenAnswer(invocacion ->
                ultima(filas.stream().filter(fila -> fila.getTipo() != invocacion.getArgument(0)).toList()));
    }

    public AvisoCorreoRepository repositorio() {
        return repositorio;
    }

    public List<AvisoCorreo> filas() {
        return filas;
    }

    public void agregar(TipoAviso tipo, Long respaldoId, EstadoAviso estado, Instant fecha) {
        agregar(tipo, respaldoId, null, estado, fecha);
    }

    public void agregarDeCertificado(Long certificadoId, EstadoAviso estado, Instant fecha) {
        agregarDeCertificado(TipoAviso.CERTIFICADO_ALTERADO, certificadoId, estado, fecha);
    }

    public void agregarDeCertificado(TipoAviso tipo, Long certificadoId, EstadoAviso estado, Instant fecha) {
        agregar(tipo, null, certificadoId, estado, fecha);
    }

    private void agregar(TipoAviso tipo, Long respaldoId, Long certificadoId, EstadoAviso estado, Instant fecha) {
        AvisoCorreo aviso = AvisoCorreo.nuevo(tipo, respaldoId, certificadoId, estado, 1,
                estado == EstadoAviso.ENVIADO ? 1 : 0, estado == EstadoAviso.FALLIDO ? "Fallo anterior." : null, null,
                fecha);
        aviso.setId(secuencia.incrementAndGet());
        filas.add(aviso);
    }

    private static Optional<AvisoCorreo> ultima(List<AvisoCorreo> candidatas) {
        return candidatas.stream().max(Comparator.comparing(AvisoCorreo::getFecha).thenComparing(AvisoCorreo::getId));
    }
}
