package ec.edu.ups.tipi.auditoria;

import ec.edu.ups.tipi.common.PaginaResponse;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class AuditoriaService {

    private static final ZoneId ZONA = ZoneId.of("America/Guayaquil");
    private static final String ROL_CON_DETALLE_COMPLETO = "ADMIN";
    private static final Set<String> ACCIONES_CON_MOTIVO_RESERVADO = Set.of("EVIDENCIA_RETIRADA",
            "ASISTENCIA_CORREGIDA", "ACTIVIDAD_CANCELADA", "ACTIVIDAD_REPROGRAMADA", "PROYECTO_CANCELADO",
            "AVANCE_ANULADO", "CLUB_ESTADO_CAMBIADO", "CURSO_ESTADO_CAMBIADO", "ESTUDIANTE_ANONIMIZADO");
    private static final List<String> CLAVES_MOTIVO = List.of("motivo de la reprogramación=", "motivo=");
    private static final Pattern MOTIVO_DE_ANONIMIZACION =
            Pattern.compile("motivo: '.*'(; autorizaciones depuradas=)", Pattern.DOTALL);
    private static final String MOTIVO_RESERVADO = "(reservado)";

    private final AuditoriaRepository repository;

    @Transactional
    public void registrar(String accion, String entidad, Long entidadId, String detalle) {
        guardarDelUsuarioActual(accion, entidad, entidadId, detalle);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void registrarAunqueFalle(String accion, String entidad, Long entidadId, String detalle) {
        guardarDelUsuarioActual(accion, entidad, entidadId, detalle);
    }

    @Transactional
    public void registrarComo(Long usuarioId, String identificador, String accion,
                              String entidad, Long entidadId, String detalle) {
        guardar(usuarioId, identificador, accion, entidad, entidadId, detalle);
    }

    @Transactional(readOnly = true)
    public PaginaResponse<AuditoriaResponse> listar(String usuario, String accion, String entidad,
                                                    Long entidadId, LocalDate desde, LocalDate hasta,
                                                    int pagina, int tamano, UsuarioPrincipal cuenta) {
        Specification<Auditoria> spec = (root, cq, cb) -> cb.conjunction();

        if (StringUtils.hasText(usuario)) {
            String patron = "%" + usuario.trim().toLowerCase() + "%";
            spec = spec.and((root, cq, cb) -> cb.like(cb.lower(root.get("identificador")), patron));
        }
        if (StringUtils.hasText(accion)) {
            String valor = accion.trim().toUpperCase();
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("accion"), valor));
        }
        if (StringUtils.hasText(entidad)) {
            String valor = entidad.trim().toUpperCase();
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("entidad"), valor));
        }
        if (entidadId != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("entidadId"), entidadId));
        }
        if (desde != null) {
            Instant inicio = desde.atStartOfDay(ZONA).toInstant();
            spec = spec.and((root, cq, cb) -> cb.greaterThanOrEqualTo(root.<Instant>get("fecha"), inicio));
        }
        if (hasta != null) {
            Instant fin = hasta.plusDays(1).atStartOfDay(ZONA).toInstant();
            spec = spec.and((root, cq, cb) -> cb.lessThan(root.<Instant>get("fecha"), fin));
        }

        Pageable pageable = PageRequest.of(Math.max(pagina, 0),
                Math.min(Math.max(tamano, 1), 100), Sort.by(Sort.Direction.DESC, "fecha"));
        boolean detalleCompleto = cuenta != null && ROL_CON_DETALLE_COMPLETO.equals(cuenta.getRolCodigo());
        return PaginaResponse.de(repository.findAll(spec, pageable).map(a -> visibleSegunRol(a, detalleCompleto)));
    }

    private static String conMotivoReservado(String detalle) {
        if (detalle == null) {
            return null;
        }
        String resultado = MOTIVO_DE_ANONIMIZACION.matcher(detalle)
                .replaceFirst(Matcher.quoteReplacement("motivo: " + MOTIVO_RESERVADO) + "$1");
        for (String clave : CLAVES_MOTIVO) {
            int inicio = inicioDelMotivo(resultado, clave);
            if (inicio >= 0) {
                return resultado.substring(0, inicio + clave.length()) + MOTIVO_RESERVADO;
            }
        }
        return resultado;
    }

    private AuditoriaResponse visibleSegunRol(Auditoria registro, boolean detalleCompleto) {
        AuditoriaResponse respuesta = AuditoriaResponse.de(registro);
        if (detalleCompleto || !ACCIONES_CON_MOTIVO_RESERVADO.contains(registro.getAccion())) {
            return respuesta;
        }
        return new AuditoriaResponse(respuesta.id(), respuesta.fecha(), respuesta.usuarioId(),
                respuesta.identificador(), respuesta.accion(), respuesta.entidad(), respuesta.entidadId(),
                conMotivoReservado(respuesta.detalle()), respuesta.ip());
    }

    private static int inicioDelMotivo(String detalle, String clave) {
        int desde = 0;
        while (true) {
            int posicion = detalle.indexOf(clave, desde);
            if (posicion < 0) {
                return -1;
            }
            if (empiezaUnPar(detalle, posicion)) {
                return posicion;
            }
            desde = posicion + 1;
        }
    }

    private static boolean empiezaUnPar(String detalle, int posicion) {
        int anterior = posicion - 1;
        while (anterior >= 0 && Character.isWhitespace(detalle.charAt(anterior))) {
            anterior--;
        }
        return anterior < 0 || detalle.charAt(anterior) == ';' || detalle.charAt(anterior) == ',';
    }

    private void guardarDelUsuarioActual(String accion, String entidad, Long entidadId, String detalle) {
        Long usuarioId = null;
        String identificador = null;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UsuarioPrincipal p) {
            usuarioId = p.getId();
            identificador = p.getUsername();
        }
        guardar(usuarioId, identificador, accion, entidad, entidadId, detalle);
    }

    private void guardar(Long usuarioId, String identificador, String accion,
                         String entidad, Long entidadId, String detalle) {
        Auditoria a = new Auditoria();
        a.setUsuarioId(usuarioId);
        a.setIdentificador(recortar(identificador, 150));
        a.setAccion(accion);
        a.setEntidad(entidad);
        a.setEntidadId(entidadId);
        a.setDetalle(recortar(detalle, 4000));
        a.setIp(ipActual());
        repository.save(a);
    }

    private String ipActual() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest().getRemoteAddr();
        }
        return null;
    }

    private String recortar(String valor, int max) {
        if (valor == null) {
            return null;
        }
        return valor.length() <= max ? valor : valor.substring(0, max);
    }
}