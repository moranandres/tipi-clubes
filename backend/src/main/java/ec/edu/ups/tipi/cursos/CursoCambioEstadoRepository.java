package ec.edu.ups.tipi.cursos;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CursoCambioEstadoRepository extends JpaRepository<CursoCambioEstado, Long> {

    List<CursoCambioEstado> findByCursoIdOrderByFechaRegistroAscIdAsc(Long cursoId);

    @Query(value = """
            select set_config('tipi.motivo_cambio_estado', :motivo, true)
                   || '|' || set_config('tipi.usuario_id', :usuarioId, true)
            """, nativeQuery = true)
    String prepararContexto(@Param("motivo") String motivo, @Param("usuarioId") String usuarioId);
}
