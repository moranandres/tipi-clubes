package ec.edu.ups.tipi.instituciones;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DocumentoAdhesionRepository extends JpaRepository<DocumentoAdhesion, Long> {

    @Query("""
            select d from DocumentoAdhesion d
            where d.institucionId = :institucionId
            order by case when d.fechaRetiro is null then 0 else 1 end, d.fechaDocumento desc, d.id desc
            """)
    List<DocumentoAdhesion> deInstitucion(@Param("institucionId") Long institucionId);

    Optional<DocumentoAdhesion> findByIdAndInstitucionId(Long id, Long institucionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from DocumentoAdhesion d where d.id = :id and d.institucionId = :institucionId")
    Optional<DocumentoAdhesion> bloquear(@Param("id") Long id, @Param("institucionId") Long institucionId);

    Optional<DocumentoAdhesion> findFirstByInstitucionIdAndArchivoHashAndFechaRetiroIsNull(Long institucionId,
                                                                                           String archivoHash);
}
