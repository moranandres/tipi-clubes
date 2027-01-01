package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.instituciones.EstadoAdhesion;
import ec.edu.ups.tipi.instituciones.InstitucionService;
import ec.edu.ups.tipi.instituciones.dto.InstitucionResponse;
import ec.edu.ups.tipi.reportes.ApoyoReportes.InstitucionReporte;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.usuarios.Usuario;
import ec.edu.ups.tipi.usuarios.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.text.Collator;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static ec.edu.ups.tipi.reportes.ApoyoReportes.ACCION;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.ENTIDAD;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.SELLO;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.ZONA;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.collator;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.datosAl;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.etiqueta;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.fila;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.generado;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.texto;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.todas;

@Service
@RequiredArgsConstructor
public class ReporteInstitucionesService {

    public static final String TITULO = "TIPI 3.0 · Reporte de instituciones adheridas";
    public static final String NOTA = "Muestra el estado actual de las instituciones: no depende del período "
            + "académico.";
    public static final String TODOS_LOS_ESTADOS = "Todos los estados";
    public static final String SIN_ASIGNAR = "Sin asignar";

    static final int TAMANO_PAGINA = 100;

    private final InstitucionService institucionService;
    private final UsuarioRepository usuarioRepository;
    private final ApoyoReportes apoyo;
    private final AuditoriaService auditoria;

    public ArchivoReporte generar(FormatoReporte formato, Long institucionId, EstadoAdhesion estado,
                                  UsuarioPrincipal usuario) {
        List<InstitucionResponse> instituciones = instituciones(institucionId, estado, usuario);
        Map<Long, String> responsables = responsables(instituciones);
        LocalDateTime ahora = LocalDateTime.now(ZONA);
        InstitucionReporte institucion = apoyo.institucionDeLaCuenta(institucionId, usuario);

        DocumentoReporte documento = documento(institucion, estado, instituciones, responsables, usuario, ahora);
        byte[] contenido = apoyo.generar(documento, formato);
        String nombre = "instituciones_" + institucion.sufijoArchivo()
                + (estado == null ? "" : "_" + estado.name().toLowerCase(Locale.ROOT))
                + "_" + ahora.format(SELLO) + "." + formato.extension();

        auditoria.registrar(ACCION, ENTIDAD, null, "reporte=INSTITUCIONES, formato=" + formato
                + ", institucionId=" + institucion.filtroAuditoria()
                + ", estado=" + (estado == null ? "todos" : estado.name()) + ", archivo=" + nombre);
        return new ArchivoReporte(nombre, formato, contenido);
    }

    List<InstitucionResponse> instituciones(Long institucionId, EstadoAdhesion estado, UsuarioPrincipal usuario) {
        if (institucionId != null) {
            InstitucionResponse institucion = institucionService.obtener(institucionId, usuario);
            return estado == null || estado == institucion.estadoAdhesion() ? List.of(institucion) : List.of();
        }
        Collator collator = collator();
        return todas(pagina -> institucionService.listar(null, null, null, estado, pagina, TAMANO_PAGINA, usuario))
                .stream()
                .sorted(Comparator.comparing((InstitucionResponse i) -> texto(i.nombre()), collator)
                        .thenComparing(InstitucionResponse::id))
                .toList();
    }

    DocumentoReporte documento(InstitucionReporte institucion, EstadoAdhesion estado,
                               List<InstitucionResponse> instituciones, Map<Long, String> responsables,
                               UsuarioPrincipal usuario, LocalDateTime ahora) {
        List<String> encabezado = List.of(
                "Institución: " + institucion.etiqueta(),
                "Estado de adhesión: " + (estado == null ? TODOS_LOS_ESTADOS : etiqueta(estado)),
                datosAl(ahora),
                generado(usuario, ahora),
                NOTA);

        List<List<Object>> totales = new ArrayList<>();
        for (EstadoAdhesion valor : estado == null ? EstadoAdhesion.values() : new EstadoAdhesion[]{estado}) {
            totales.add(fila(etiqueta(valor),
                    instituciones.stream().filter(i -> i.estadoAdhesion() == valor).count()));
        }
        totales.add(fila("Total", (long) instituciones.size()));

        List<List<Object>> filas = new ArrayList<>();
        for (InstitucionResponse i : instituciones) {
            filas.add(fila(i.codigoAmie(), i.nombre(), i.provincia(), i.canton(), i.direccion(),
                    i.responsableId() == null ? SIN_ASIGNAR : responsables.get(i.responsableId()), i.fechaAdhesion(),
                    etiqueta(i.estadoAdhesion())));
        }
        return new DocumentoReporte(TITULO, encabezado, List.of(
                new SeccionReporte("Totales por estado", new TablaReporte(List.of(
                        ColumnaReporte.texto("Estado de adhesión", 3f),
                        ColumnaReporte.numerica("Instituciones", 1.5f)), totales)),
                new SeccionReporte("Instituciones", new TablaReporte(List.of(
                        ColumnaReporte.centrada("Código AMIE", 1.2f),
                        ColumnaReporte.texto("Nombre", 3f),
                        ColumnaReporte.texto("Provincia", 1.2f),
                        ColumnaReporte.texto("Cantón", 1.3f),
                        ColumnaReporte.texto("Dirección", 2.8f),
                        ColumnaReporte.texto("Responsable institucional", 2.2f),
                        ColumnaReporte.centrada("Fecha de adhesión", 1.1f),
                        ColumnaReporte.centrada("Estado", 1.1f)), filas))), ahora);
    }

    private Map<Long, String> responsables(List<InstitucionResponse> instituciones) {
        Set<Long> ids = instituciones.stream().map(InstitucionResponse::responsableId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return ids.isEmpty() ? Map.of() : usuarioRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Usuario::getId, u -> u.getApellidos() + " " + u.getNombres()));
    }
}
