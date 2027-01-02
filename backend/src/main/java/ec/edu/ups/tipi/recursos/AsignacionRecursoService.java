package ec.edu.ups.tipi.recursos;

import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.clubes.Club;
import ec.edu.ups.tipi.clubes.ClubRepository;
import ec.edu.ups.tipi.clubes.ClubService;
import ec.edu.ups.tipi.clubes.EstadoClub;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.common.PaginaResponse;
import ec.edu.ups.tipi.docentes.Docente;
import ec.edu.ups.tipi.docentes.DocenteRepository;
import ec.edu.ups.tipi.instituciones.EstadoAdhesion;
import ec.edu.ups.tipi.instituciones.Institucion;
import ec.edu.ups.tipi.instituciones.InstitucionRepository;
import ec.edu.ups.tipi.recursos.dto.AsignacionRecursoRequest;
import ec.edu.ups.tipi.recursos.dto.AsignacionRecursoResponse;
import ec.edu.ups.tipi.recursos.dto.DevolucionRecursoRequest;
import ec.edu.ups.tipi.security.AlcanceInstitucional;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AsignacionRecursoService {

    private static final ZoneId ZONA = ZoneId.of("America/Guayaquil");
    private static final String ENTIDAD = "ASIGNACION_RECURSO";
    private static final Sort ORDEN = Sort.by(Sort.Direction.DESC, "fechaEntrega", "id");

    private final AsignacionRecursoRepository repository;
    private final RecursoRepository recursoRepository;
    private final InstitucionRepository institucionRepository;
    private final ClubRepository clubRepository;
    private final DocenteRepository docenteRepository;
    private final ClubService clubService;
    private final AlcanceInstitucional alcance;
    private final AuditoriaService auditoria;

    @Transactional(readOnly = true)
    public PaginaResponse<AsignacionRecursoResponse> listar(Long recursoId, Long institucionId, Long clubId,
                                                            TipoRecurso tipo, Boolean vigentes, int pagina,
                                                            int tamano, UsuarioPrincipal usuario) {
        Specification<AsignacionRecurso> spec = alcanceDe(institucionId, clubId, usuario).and(delRecurso(tipo, null));
        if (recursoId != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("recursoId"), recursoId));
        }
        if (vigentes != null) {
            spec = spec.and((root, cq, cb) -> vigentes ? cb.isNull(root.get("fechaDevolucion"))
                    : cb.isNotNull(root.get("fechaDevolucion")));
        }
        Pageable pageable = PageRequest.of(Math.max(pagina, 0), Math.min(Math.max(tamano, 1), 100), ORDEN);
        Page<AsignacionRecurso> resultado = repository.findAll(spec, pageable);
        return PaginaResponse.de(new PageImpl<>(armar(resultado.getContent()), pageable,
                resultado.getTotalElements()));
    }

    @Transactional(readOnly = true)
    public List<AsignacionRecursoResponse> todas(Long institucionId, Long clubId, TipoRecurso tipo,
                                                 EstadoRecurso estado, UsuarioPrincipal usuario) {
        return armar(repository.findAll(alcanceDe(institucionId, clubId, usuario).and(delRecurso(tipo, estado)),
                ORDEN));
    }

    @Transactional
    public AsignacionRecursoResponse asignar(AsignacionRecursoRequest request, UsuarioPrincipal usuario) {
        LocalDate hoy = LocalDate.now(ZONA);
        LocalDate entrega = request.fechaEntrega() == null ? hoy : request.fechaEntrega();
        if (entrega.isAfter(hoy)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "La fecha de entrega no puede ser futura.");
        }
        Recurso recurso = recursoRepository.bloquear(request.recursoId()).orElseThrow(() ->
                new ApiException(HttpStatus.BAD_REQUEST, "El recurso indicado no existe."));
        Institucion institucion = institucionRepository.findById(request.institucionId()).orElseThrow(() ->
                new ApiException(HttpStatus.BAD_REQUEST, "La institución indicada no existe."));
        Club club = request.clubId() == null ? null : clubDe(request.clubId(), institucion.getId());
        if (recurso.getEstado() != EstadoRecurso.OPERATIVO) {
            throw new ApiException(HttpStatus.CONFLICT, "Solo se asignan recursos en estado operativo.");
        }
        if (institucion.getEstadoAdhesion() != EstadoAdhesion.ADHERIDA) {
            throw new ApiException(HttpStatus.CONFLICT, "Solo se asignan recursos a instituciones adheridas.");
        }
        if (club != null && club.getEstado() == EstadoClub.CERRADO) {
            throw new ApiException(HttpStatus.CONFLICT, "No se asignan recursos a un club cerrado.");
        }
        verificarDisponibles(recurso, request.cantidad());

        AsignacionRecurso asignacion = new AsignacionRecurso();
        asignacion.setRecursoId(recurso.getId());
        asignacion.setInstitucionId(institucion.getId());
        asignacion.setClubId(request.clubId());
        asignacion.setCantidad(request.cantidad());
        asignacion.setFechaEntrega(entrega);
        asignacion.setRegistradoPor(usuario.getId());
        asignacion = repository.saveAndFlush(asignacion);
        auditoria.registrar("RECURSO_ASIGNADO", ENTIDAD, asignacion.getId(),
                "recurso=" + recurso.getCodigo() + ", institucionId=" + institucion.getId()
                        + (club == null ? "" : ", clubId=" + club.getId())
                        + ", cantidad=" + asignacion.getCantidad() + ", fechaEntrega=" + entrega);
        return AsignacionRecursoResponse.de(asignacion, recurso, institucion.getNombre(), club);
    }

    @Transactional
    public AsignacionRecursoResponse devolver(Long id, DevolucionRecursoRequest request, UsuarioPrincipal usuario) {
        AsignacionRecurso asignacion = repository.bloquear(id).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "Asignación no encontrada."));
        if (asignacion.getFechaDevolucion() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "La devolución de esta asignación ya fue registrada.");
        }
        LocalDate hoy = LocalDate.now(ZONA);
        LocalDate devolucion = request.fechaDevolucion() == null ? hoy : request.fechaDevolucion();
        if (devolucion.isAfter(hoy)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "La fecha de devolución no puede ser futura.");
        }
        if (devolucion.isBefore(asignacion.getFechaEntrega())) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "La fecha de devolución no puede ser anterior a la fecha de entrega.");
        }
        asignacion.setFechaDevolucion(devolucion);
        asignacion.setNovedadDevolucion(StringUtils.hasText(request.novedad()) ? request.novedad().trim() : null);
        asignacion.setDevolucionRegistradaPor(usuario.getId());
        asignacion = repository.saveAndFlush(asignacion);
        AsignacionRecursoResponse respuesta = armar(List.of(asignacion)).get(0);
        auditoria.registrar("RECURSO_DEVUELTO", ENTIDAD, id, "recurso=" + respuesta.recursoCodigo()
                + ", cantidad=" + asignacion.getCantidad() + ", fechaDevolucion=" + devolucion
                + (asignacion.getNovedadDevolucion() == null ? "" : ", novedad registrada"));
        return respuesta;
    }

    private Club clubDe(Long clubId, Long institucionId) {
        Club club = clubRepository.bloquear(clubId).orElseThrow(() ->
                new ApiException(HttpStatus.BAD_REQUEST, "El club indicado no existe."));
        if (!club.getInstitucionId().equals(institucionId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "El club no pertenece a la institución indicada.");
        }
        return club;
    }

    private void verificarDisponibles(Recurso recurso, int cantidad) {
        long asignadas = repository.sumarAsignadas(List.of(recurso.getId())).stream()
                .mapToLong(fila -> ((Number) fila[1]).longValue()).sum();
        long disponibles = recurso.getCantidadTotal() - asignadas;
        if (cantidad > disponibles) {
            throw new ApiException(HttpStatus.CONFLICT, disponibles == 0
                    ? "No quedan unidades disponibles de este recurso."
                    : "La cantidad supera las unidades disponibles de este recurso: "
                            + (disponibles == 1 ? "queda 1." : "quedan " + disponibles + "."));
        }
    }

    private Specification<AsignacionRecurso> alcanceDe(Long institucionId, Long clubId, UsuarioPrincipal usuario) {
        if (institucionId != null) {
            alcance.verificar(usuario, institucionId);
        }
        if (clubId != null) {
            Long delClub = clubService.obtener(clubId, usuario).institucionId();
            if (institucionId != null && !institucionId.equals(delClub)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "El club no pertenece a la institución indicada.");
            }
        }
        Specification<AsignacionRecurso> spec = (root, cq, cb) -> cb.conjunction();
        if (institucionId != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("institucionId"), institucionId));
        }
        if (clubId != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("clubId"), clubId));
        }
        if (alcance.esGlobal(usuario)) {
            return spec;
        }
        if (!"DOCENTE".equals(usuario.getRolCodigo())) {
            Long propia = alcance.institucionPropia(usuario);
            return spec.and((root, cq, cb) -> cb.equal(root.get("institucionId"), propia));
        }
        Long docenteId = docenteRepository.findByUsuarioId(usuario.getId()).map(Docente::getId).orElseThrow(() ->
                new ApiException(HttpStatus.FORBIDDEN, "Su usuario no está vinculado a un registro de docente."));
        return spec.and((root, cq, cb) -> {
            Subquery<Long> clubes = cq.subquery(Long.class);
            Root<Club> club = clubes.from(Club.class);
            return root.get("clubId").in(clubes.select(club.get("id")).where(cb.equal(club.get("docenteId"), docenteId)));
        });
    }

    private static Specification<AsignacionRecurso> delRecurso(TipoRecurso tipo, EstadoRecurso estado) {
        return (root, cq, cb) -> {
            if (tipo == null && estado == null) {
                return cb.conjunction();
            }
            Subquery<Long> recursos = cq.subquery(Long.class);
            Root<Recurso> recurso = recursos.from(Recurso.class);
            return root.get("recursoId").in(recursos.select(recurso.get("id")).where(
                    tipo == null ? cb.conjunction() : cb.equal(recurso.get("tipo"), tipo),
                    estado == null ? cb.conjunction() : cb.equal(recurso.get("estado"), estado)));
        };
    }

    private List<AsignacionRecursoResponse> armar(List<AsignacionRecurso> asignaciones) {
        if (asignaciones.isEmpty()) {
            return List.of();
        }
        Map<Long, Recurso> recursos = recursoRepository.findAllById(ids(asignaciones, AsignacionRecurso::getRecursoId))
                .stream().collect(Collectors.toMap(Recurso::getId, Function.identity()));
        Map<Long, String> instituciones = institucionRepository
                .findAllById(ids(asignaciones, AsignacionRecurso::getInstitucionId)).stream()
                .collect(Collectors.toMap(Institucion::getId, Institucion::getNombre));
        Map<Long, Club> clubes = clubRepository.findAllById(ids(asignaciones, AsignacionRecurso::getClubId)).stream()
                .collect(Collectors.toMap(Club::getId, Function.identity()));
        return asignaciones.stream()
                .map(a -> AsignacionRecursoResponse.de(a, recursos.get(a.getRecursoId()),
                        instituciones.get(a.getInstitucionId()),
                        a.getClubId() == null ? null : clubes.get(a.getClubId())))
                .toList();
    }

    private static Set<Long> ids(List<AsignacionRecurso> asignaciones, Function<AsignacionRecurso, Long> campo) {
        return asignaciones.stream().map(campo).filter(Objects::nonNull).collect(Collectors.toSet());
    }
}
