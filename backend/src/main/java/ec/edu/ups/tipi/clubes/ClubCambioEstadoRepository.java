package ec.edu.ups.tipi.clubes;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ClubCambioEstadoRepository extends JpaRepository<ClubCambioEstado, Long> {

    List<ClubCambioEstado> findByClubIdOrderByFechaRegistroAscIdAsc(Long clubId);

    @Query(value = """
            select set_config('tipi.motivo_cambio_estado', :motivo, true)
                   || '|' || set_config('tipi.usuario_id', :usuarioId, true)
            """, nativeQuery = true)
    String prepararContexto(@Param("motivo") String motivo, @Param("usuarioId") String usuarioId);
}
