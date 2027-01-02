package ec.edu.ups.tipi.recursos;

import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.common.PaginaResponse;
import ec.edu.ups.tipi.recursos.dto.RecursoEstadoRequest;
import ec.edu.ups.tipi.recursos.dto.RecursoRequest;
import ec.edu.ups.tipi.recursos.dto.RecursoResponse;
import ec.edu.ups.tipi.security.AlcanceInstitucional;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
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

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static ec.edu.ups.tipi.common.CambiosAuditoria.diferencias;
import static ec.edu.ups.tipi.common.CambiosAuditoria.texto;

@Service
@RequiredArgsConstructor
public class RecursoService {

    private static final String ENTIDAD = "RECURSO";
    private static final String INDICE_CODIGO = "ux_recursos_codigo";
    private static final String CODIGO_REPETIDO = "Ya existe un recurso con ese código.";
    private static final Sort ORDEN = Sort.by("codigo");

    private final RecursoRepository repository;
    private final AsignacionRecursoRepository asignacionRepository;
    private final AlcanceInstitucional alcance;
    private final AuditoriaService auditoria;

    @Transactional(readOnly = true)
    public PaginaResponse<RecursoResponse> listar(String q, TipoRecurso tipo, EstadoRecurso estado, int pagina,
                                                  int tamano) {
        Pageable pageable = PageRequest.of(Math.max(pagina, 0), Math.min(Math.max(tamano, 1), 100), ORDEN);
        Page<Recurso> resultado = repository.findAll(filtro(q, tipo, estado), pageable);
        return PaginaResponse.de(new PageImpl<>(armar(resultado.getContent()), pageable,
                resultado.getTotalElements()));
    }

    @Transactional(readOnly = true)
    public List<RecursoResponse> inventario(TipoRecurso tipo, EstadoRecurso estado, UsuarioPrincipal usuario) {
        if (!alcance.esGlobal(usuario)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "No tiene permisos sobre el inventario de recursos.");
        }
        return armar(repository.findAll(filtro(null, tipo, estado), ORDEN));
    }

    @Transactional(readOnly = true)
    public RecursoResponse obtener(Long id) {
        return armar(List.of(repository.findById(id).orElseThrow(RecursoService::noEncontrado))).get(0);
    }

    @Transactional
    public RecursoResponse crear(RecursoRequest request, UsuarioPrincipal usuario) {
        String codigo = codigo(request);
        if (repository.existsByCodigo(codigo)) {
            throw new ApiException(HttpStatus.CONFLICT, CODIGO_REPETIDO);
        }
        Recurso recurso = new Recurso();
        recurso.setRegistradoPor(usuario.getId());
        recurso = guardar(recurso, codigo, request);
        auditoria.registrar("RECURSO_CREADO", ENTIDAD, recurso.getId(),
                "codigo=" + recurso.getCodigo() + ", tipo=" + recurso.getTipo() + ", nombre=" + recurso.getNombre()
                        + ", cantidadTotal=" + recurso.getCantidadTotal());
        return RecursoResponse.de(recurso, 0);
    }

    @Transactional
    public RecursoResponse actualizar(Long id, RecursoRequest request) {
        Recurso recurso = bloquear(id);
        String codigo = codigo(request);
        if (repository.existsByCodigoAndIdNot(codigo, id)) {
            throw new ApiException(HttpStatus.CONFLICT, CODIGO_REPETIDO);
        }
        long asignadas = asignadas(List.of(id)).getOrDefault(id, 0L);
        if (request.cantidadTotal() < asignadas) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "La cantidad total no puede ser menor que las unidades asignadas (" + asignadas + ").");
        }
        Map<String, String> antes = instantanea(recurso);
        recurso = guardar(recurso, codigo, request);
        auditoria.registrar("RECURSO_ACTUALIZADO", ENTIDAD, id, diferencias(antes, instantanea(recurso)));
        return RecursoResponse.de(recurso, asignadas);
    }

    @Transactional
    public RecursoResponse cambiarEstado(Long id, RecursoEstadoRequest request) {
        Recurso recurso = bloquear(id);
        EstadoRecurso actual = recurso.getEstado();
        EstadoRecurso nuevo = request.estado();
        if (actual == nuevo) {
            throw new ApiException(HttpStatus.CONFLICT, "El recurso ya se encuentra en el estado indicado.");
        }
        String novedad = limpiar(request.novedad());
        if (nuevo != EstadoRecurso.OPERATIVO && novedad == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Debe indicar la novedad al pasar el recurso a mantenimiento o darlo de baja.");
        }
        if (nuevo == EstadoRecurso.DE_BAJA) {
            long vigentes = asignacionRepository.countByRecursoIdAndFechaDevolucionIsNull(id);
            if (vigentes > 0) {
                throw new ApiException(HttpStatus.CONFLICT, "El recurso tiene " + vigentes
                        + (vigentes == 1 ? " asignación vigente" : " asignaciones vigentes")
                        + "; registre la devolución antes de darlo de baja.");
            }
        }
        recurso.setEstado(nuevo);
        recurso.setNovedad(novedad);
        recurso = repository.saveAndFlush(recurso);
        auditoria.registrar("RECURSO_ESTADO_CAMBIADO", ENTIDAD, id,
                "codigo=" + recurso.getCodigo() + ", estado: '" + actual + "' -> '" + nuevo + "'"
                        + (novedad == null ? "" : ", novedad registrada"));
        return armar(List.of(recurso)).get(0);
    }

    private Recurso guardar(Recurso recurso, String codigo, RecursoRequest request) {
        recurso.setCodigo(codigo);
        recurso.setTipo(request.tipo());
        recurso.setNombre(normalizar(request.nombre()));
        recurso.setDescripcion(limpiar(request.descripcion()));
        recurso.setCantidadTotal(request.cantidadTotal());
        recurso.setUbicacion(normalizar(request.ubicacion()));
        try {
            return repository.saveAndFlush(recurso);
        } catch (DataIntegrityViolationException ex) {
            String detalle = ex.getMostSpecificCause().getMessage();
            if (detalle != null && detalle.contains(INDICE_CODIGO)) {
                throw new ApiException(HttpStatus.CONFLICT, CODIGO_REPETIDO);
            }
            throw ex;
        }
    }

    private Recurso bloquear(Long id) {
        return repository.bloquear(id).orElseThrow(RecursoService::noEncontrado);
    }

    private static ApiException noEncontrado() {
        return new ApiException(HttpStatus.NOT_FOUND, "Recurso no encontrado.");
    }

    private static Specification<Recurso> filtro(String q, TipoRecurso tipo, EstadoRecurso estado) {
        Specification<Recurso> spec = (root, cq, cb) -> cb.conjunction();
        if (StringUtils.hasText(q)) {
            String patron = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
            spec = spec.and((root, cq, cb) -> cb.or(cb.like(cb.lower(root.get("codigo")), patron),
                    cb.like(cb.lower(root.get("nombre")), patron)));
        }
        if (tipo != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("tipo"), tipo));
        }
        if (estado != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("estado"), estado));
        }
        return spec;
    }

    private List<RecursoResponse> armar(List<Recurso> recursos) {
        Map<Long, Long> asignadas = asignadas(recursos.stream().map(Recurso::getId).toList());
        return recursos.stream()
                .map(r -> RecursoResponse.de(r, asignadas.getOrDefault(r.getId(), 0L)))
                .toList();
    }

    private Map<Long, Long> asignadas(Collection<Long> ids) {
        Map<Long, Long> suma = new HashMap<>();
        if (ids.isEmpty()) {
            return suma;
        }
        for (Object[] fila : asignacionRepository.sumarAsignadas(ids)) {
            suma.put(((Number) fila[0]).longValue(), ((Number) fila[1]).longValue());
        }
        return suma;
    }

    private static Map<String, String> instantanea(Recurso r) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("codigo", texto(r.getCodigo()));
        m.put("tipo", texto(r.getTipo()));
        m.put("nombre", texto(r.getNombre()));
        m.put("descripcion", texto(r.getDescripcion()));
        m.put("cantidadTotal", texto(r.getCantidadTotal()));
        m.put("ubicacion", texto(r.getUbicacion()));
        return m;
    }

    private static String codigo(RecursoRequest request) {
        return normalizar(request.codigo()).toUpperCase(Locale.ROOT);
    }

    private static String normalizar(String valor) {
        return valor.trim().replaceAll("\\s+", " ");
    }

    private static String limpiar(String valor) {
        return StringUtils.hasText(valor) ? valor.trim() : null;
    }
}
