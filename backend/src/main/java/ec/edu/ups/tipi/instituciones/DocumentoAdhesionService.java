package ec.edu.ups.tipi.instituciones;

import ec.edu.ups.tipi.almacenamiento.AlmacenamientoArchivos;
import ec.edu.ups.tipi.almacenamiento.ArchivoGuardado;
import ec.edu.ups.tipi.almacenamiento.ArchivoPreparado;
import ec.edu.ups.tipi.almacenamiento.DocumentoDescarga;
import ec.edu.ups.tipi.almacenamiento.SaneamientoArchivos;
import ec.edu.ups.tipi.almacenamiento.TipoArchivo;
import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.common.Hashes;
import ec.edu.ups.tipi.instituciones.dto.DocumentoAdhesionRequest;
import ec.edu.ups.tipi.instituciones.dto.DocumentoAdhesionResponse;
import ec.edu.ups.tipi.instituciones.dto.RetiroDocumentoAdhesionRequest;
import ec.edu.ups.tipi.security.AlcanceInstitucional;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.usuarios.Usuario;
import ec.edu.ups.tipi.usuarios.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class DocumentoAdhesionService {

    private static final Set<TipoArchivo> FORMATOS = Set.of(TipoArchivo.PDF, TipoArchivo.JPEG, TipoArchivo.PNG);
    private static final long MAX_ARCHIVO_BYTES = 5L * 1024 * 1024;
    private static final ZoneId ZONA = ZoneId.of("America/Guayaquil");
    private static final String SUBCARPETA = "adhesiones";
    private static final String INDICE_ARCHIVO = "ux_documentos_adhesion_archivo_vigente";
    private static final String ENTIDAD = "INSTITUCION";

    private final DocumentoAdhesionRepository repository;
    private final InstitucionRepository institucionRepository;
    private final UsuarioRepository usuarioRepository;
    private final AlcanceInstitucional alcance;
    private final AuditoriaService auditoria;
    private final AlmacenamientoArchivos almacenamiento;
    private final SaneamientoArchivos saneamiento;

    @Transactional(readOnly = true)
    public List<DocumentoAdhesionResponse> listar(Long institucionId, UsuarioPrincipal usuario) {
        verificarInstitucion(institucionId, usuario);
        List<DocumentoAdhesion> documentos = repository.deInstitucion(institucionId);
        if (alcance.soloDatosMinimos(usuario)) {
            return documentos.stream().map(DocumentoAdhesionResponse::minima).toList();
        }
        Map<Long, String> nombres = nombresDeUsuarios(documentos);
        return documentos.stream().map(documento -> DocumentoAdhesionResponse.completa(documento, nombres)).toList();
    }

    @Transactional
    public DocumentoAdhesionResponse registrar(Long institucionId, DocumentoAdhesionRequest request,
                                               MultipartFile archivo, UsuarioPrincipal usuario) {
        verificarInstitucion(institucionId, usuario);
        if (request.fechaDocumento().isAfter(LocalDate.now(ZONA))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "La fecha del documento no puede ser futura.");
        }
        ArchivoPreparado preparado = saneamiento.preparar(archivo, FORMATOS, MAX_ARCHIVO_BYTES);
        String hash = Hashes.sha256Hex(preparado.contenido());
        repository.findFirstByInstitucionIdAndArchivoHashAndFechaRetiroIsNull(institucionId, hash)
                .ifPresent(vigente -> {
                    throw new ApiException(HttpStatus.CONFLICT,
                            "Este archivo ya está registrado como documento de respaldo de la institución («"
                                    + vigente.getReferencia() + "»).");
                });
        ArchivoGuardado guardado = almacenamiento.guardarGenerado(preparado.contenido(), preparado.tipo(),
                SUBCARPETA, preparado.nombreOriginal());

        DocumentoAdhesion documento = new DocumentoAdhesion();
        documento.setInstitucionId(institucionId);
        documento.setTipo(TipoDocumentoAdhesion.valueOf(request.tipo()));
        documento.setReferencia(request.referencia().trim());
        documento.setFechaDocumento(request.fechaDocumento());
        documento.setArchivoRuta(guardado.ruta());
        documento.setArchivoNombre(guardado.nombreOriginal());
        documento.setArchivoTipo(guardado.tipoMime());
        documento.setArchivoTamano(guardado.tamano());
        documento.setArchivoHash(guardado.hash());
        documento.setRegistradoPor(usuario.getId());
        documento = guardar(documento);

        auditoria.registrar("INSTITUCION_DOCUMENTO_CARGADO", ENTIDAD, institucionId, detalle(documento));
        return completa(documento);
    }

    @Transactional
    public DocumentoDescarga descargar(Long institucionId, Long documentoId, UsuarioPrincipal usuario) {
        verificarInstitucion(institucionId, usuario);
        DocumentoAdhesion documento = repository.findByIdAndInstitucionId(documentoId, institucionId)
                .orElseThrow(DocumentoAdhesionService::noEncontrado);
        if (documento.getFechaRetiro() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "El documento fue retirado y su archivo se eliminó.");
        }
        Resource recurso = almacenamiento.abrir(documento.getArchivoRuta());
        auditoria.registrar("INSTITUCION_DOCUMENTO_DESCARGADO", ENTIDAD, institucionId, detalle(documento));
        return new DocumentoDescarga(recurso, documento.getArchivoTipo(), documento.getArchivoNombre(),
                documento.getArchivoTamano());
    }

    @Transactional
    public DocumentoAdhesionResponse retirar(Long institucionId, Long documentoId,
                                             RetiroDocumentoAdhesionRequest request, UsuarioPrincipal usuario) {
        verificarInstitucion(institucionId, usuario);
        DocumentoAdhesion documento = repository.bloquear(documentoId, institucionId)
                .orElseThrow(DocumentoAdhesionService::noEncontrado);
        if (documento.getFechaRetiro() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "El documento ya fue retirado.");
        }
        String ruta = documento.getArchivoRuta();
        documento.setMotivoRetiro(request.motivo().trim());
        documento.setRetiradoPor(usuario.getId());
        documento.setFechaRetiro(Instant.now());
        documento.setArchivoRuta(null);
        documento = repository.saveAndFlush(documento);
        almacenamiento.eliminarAlConfirmar(ruta);

        auditoria.registrar("INSTITUCION_DOCUMENTO_RETIRADO", ENTIDAD, institucionId,
                detalle(documento) + "; archivo eliminado del repositorio; motivo registrado");
        return completa(documento);
    }

    private void verificarInstitucion(Long institucionId, UsuarioPrincipal usuario) {
        alcance.verificar(usuario, institucionId);
        if (!institucionRepository.existsById(institucionId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Institución no encontrada.");
        }
    }

    private DocumentoAdhesion guardar(DocumentoAdhesion documento) {
        try {
            return repository.saveAndFlush(documento);
        } catch (DataIntegrityViolationException ex) {
            String detalle = ex.getMostSpecificCause().getMessage();
            if (detalle != null && detalle.contains(INDICE_ARCHIVO)) {
                throw new ApiException(HttpStatus.CONFLICT,
                        "Otra persona registró al mismo tiempo este archivo como documento de respaldo de la institución.");
            }
            throw ex;
        }
    }

    private DocumentoAdhesionResponse completa(DocumentoAdhesion documento) {
        return DocumentoAdhesionResponse.completa(documento, nombresDeUsuarios(List.of(documento)));
    }

    private Map<Long, String> nombresDeUsuarios(List<DocumentoAdhesion> documentos) {
        Set<Long> ids = documentos.stream()
                .flatMap(documento -> Stream.of(documento.getRegistradoPor(), documento.getRetiradoPor()))
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return usuarioRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Usuario::getId, u -> u.getNombres() + " " + u.getApellidos()));
    }

    private static String detalle(DocumentoAdhesion documento) {
        return "documentoId=" + documento.getId() + "; tipo=" + documento.getTipo()
                + "; formato=" + documento.getArchivoTipo() + ", tamano=" + documento.getArchivoTamano()
                + ", sha256=" + documento.getArchivoHash();
    }

    private static ApiException noEncontrado() {
        return new ApiException(HttpStatus.NOT_FOUND, "Documento de respaldo no encontrado.");
    }
}
