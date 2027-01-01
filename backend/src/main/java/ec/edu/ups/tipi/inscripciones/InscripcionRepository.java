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

    @Query(value = """
            select i.institucion_id,
                   i.club_id,
                   e.curso,
                   count(*),
                   count(distinct i.estudiante_id)
            from inscripciones i
            join clubes c on c.id = i.club_id
            join estudiantes e on e.id = i.estudiante_id
            where i.club_id in (:clubIds)
              and c.estado <> 'PLANIFICADO'
              and (:institucionId = 0 or i.institucion_id = :institucionId)
              and (:docenteId = 0 or c.docente_id = :docenteId)
              and (:estado = '' or i.estado = :estado)
            group by grouping sets ((), (e.curso), (i.institucion_id), (i.institucion_id, e.curso), (i.club_id),
                (i.club_id, e.curso))
            """, nativeQuery = true)
    List<Object[]> contarParticipantes(@Param("clubIds") Collection<Long> clubIds,
                                       @Param("institucionId") long institucionId,
                                       @Param("docenteId") long docenteId, @Param("estado") String estado);
}
