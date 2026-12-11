package ec.edu.ups.tipi.inscripciones;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface InscripcionRepository
        extends JpaRepository<Inscripcion, Long>, JpaSpecificationExecutor<Inscripcion> {

    Optional<Inscripcion> findByEstudianteIdAndClubId(Long estudianteId, Long clubId);

    long countByClubIdAndEstado(Long clubId, EstadoInscripcion estado);

    @Query("""
            select new ec.edu.ups.tipi.inscripciones.ConteoInscripciones(i.clubId, i.estado, count(i))
            from Inscripcion i
            where i.clubId in :clubIds
              and (:institucionId is null or i.institucionId = :institucionId)
              and (:docenteId is null or i.clubId in (
                    select c.id from Club c where c.docenteId = :docenteId))
            group by i.clubId, i.estado
            """)
    List<ConteoInscripciones> contarPorClubYEstado(@Param("clubIds") Collection<Long> clubIds,
                                                   @Param("institucionId") Long institucionId,
                                                   @Param("docenteId") Long docenteId);
}
