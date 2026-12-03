package ec.edu.ups.tipi.respaldos;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RespaldoRepository extends JpaRepository<Respaldo, Long> {

    List<Respaldo> findByEstadoOrderByInicioDescIdDesc(EstadoRespaldo estado);

    Optional<Respaldo> findFirstByEstadoOrderByInicioDescIdDesc(EstadoRespaldo estado);

    boolean existsByEstado(EstadoRespaldo estado);
}
