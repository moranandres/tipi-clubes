package ec.edu.ups.tipi.correo;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;

public interface AvisoCorreoRepository extends JpaRepository<AvisoCorreo, Long> {

    boolean existsByTipoAndRespaldoIdAndEstado(TipoAviso tipo, Long respaldoId, EstadoAviso estado);

    boolean existsByTipoAndCertificadoIdAndEstado(TipoAviso tipo, Long certificadoId, EstadoAviso estado);

    boolean existsByTipoAndEstadoAndFechaGreaterThanEqual(TipoAviso tipo, EstadoAviso estado, Instant desde);

    long countByTipoAndEstadoAndFechaAfter(TipoAviso tipo, EstadoAviso estado, Instant desde);

    long countByTipoAndSolicitadoPorAndFechaAfter(TipoAviso tipo, Long solicitadoPor, Instant desde);

    Optional<AvisoCorreo> findFirstByTipoOrderByFechaDescIdDesc(TipoAviso tipo);

    Optional<AvisoCorreo> findFirstByTipoNotOrderByFechaDescIdDesc(TipoAviso tipo);
}
