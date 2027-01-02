package ec.edu.ups.tipi.recursos;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AsignacionRecursoRepository
        extends JpaRepository<AsignacionRecurso, Long>, JpaSpecificationExecutor<AsignacionRecurso> {

    long countByRecursoIdAndFechaDevolucionIsNull(Long recursoId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AsignacionRecurso a where a.id = :id")
    Optional<AsignacionRecurso> bloquear(@Param("id") Long id);

    @Query(value = """
            select recurso_id, sum(cantidad)
            from asignaciones_recursos
            where fecha_devolucion is null and recurso_id in (:ids)
            group by recurso_id
            """, nativeQuery = true)
    List<Object[]> sumarAsignadas(@Param("ids") Collection<Long> ids);
}
