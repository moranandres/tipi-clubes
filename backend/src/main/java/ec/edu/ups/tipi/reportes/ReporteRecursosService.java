package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.clubes.ClubService;
import ec.edu.ups.tipi.clubes.dto.ClubResponse;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.recursos.AsignacionRecursoService;
import ec.edu.ups.tipi.recursos.EstadoRecurso;
import ec.edu.ups.tipi.recursos.RecursoService;
import ec.edu.ups.tipi.recursos.TipoRecurso;
import ec.edu.ups.tipi.recursos.dto.AsignacionRecursoResponse;
import ec.edu.ups.tipi.recursos.dto.RecursoResponse;
import ec.edu.ups.tipi.reportes.ApoyoReportes.InstitucionReporte;
import ec.edu.ups.tipi.security.AlcanceInstitucional;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.text.Collator;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.ToLongFunction;

import static ec.edu.ups.tipi.reportes.AmbitoReportes.TODOS_LOS_CLUBES;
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

@Service
@RequiredArgsConstructor
public class ReporteRecursosService {

    public static final String TITULO = "TIPI 3.0 · Reporte de recursos tecnológicos";
    public static final String NOTA = "Muestra la situación actual de los recursos: no depende del período "
            + "académico.";
    public static final String NOTA_DISPONIBLES = "Disponibles: cantidad total menos unidades asignadas, solo si el "
            + "recurso está operativo; en mantenimiento o de baja no hay disponibles y el resto se cuenta como no "
            + "disponible.";
    public static final String NOTA_SIN_INVENTARIO = "No incluye el inventario: se muestra al Administrador, al "
            + "Coordinador TIPI 3.0 y a Consulta cuando no eligen institución ni club.";
    public static final String TODOS_LOS_TIPOS = "Todos los tipos";
    public static final String TODOS_LOS_ESTADOS = "Todos los estados";
    public static final String TODA_LA_INSTITUCION = "Toda la institución";

    private final RecursoService recursoService;
    private final AsignacionRecursoService asignacionService;
    private final ClubService clubService;
    private final AlcanceInstitucional alcance;
    private final ApoyoReportes apoyo;
    private final AuditoriaService auditoria;

    public ArchivoReporte generar(FormatoReporte formato, Long institucionId, Long clubId, TipoRecurso tipo,
                                  EstadoRecurso estado, UsuarioPrincipal usuario) {
        if (institucionId != null) {
            alcance.verificar(usuario, institucionId);
        }
        ClubResponse club = clubId == null ? null : clubService.obtener(clubId, usuario);
        if (club != null && institucionId != null && !institucionId.equals(club.institucionId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "El club no pertenece a la institución indicada.");
        }
        InstitucionReporte institucion = apoyo.institucion(club == null ? institucionId : club.institucionId(),
                usuario);
        List<RecursoResponse> inventario = alcance.esGlobal(usuario) && institucionId == null && club == null
                ? recursoService.inventario(tipo, estado, usuario) : null;
        List<AsignacionRecursoResponse> asignaciones = ordenar(
                asignacionService.todas(institucionId, clubId, tipo, estado, usuario));
        LocalDateTime ahora = LocalDateTime.now(ZONA);

        DocumentoReporte documento = documento(institucion, club, tipo, estado, inventario, asignaciones, usuario,
                ahora);
        byte[] contenido = apoyo.generar(documento, formato);
        String nombre = "recursos_" + institucion.sufijoArchivo()
                + (club == null ? "" : "_club-" + club.id())
                + (tipo == null ? "" : "_" + tipo.name().toLowerCase(Locale.ROOT))
                + (estado == null ? "" : "_" + estado.name().toLowerCase(Locale.ROOT))
                + "_" + ahora.format(SELLO) + "." + formato.extension();

        auditoria.registrar(ACCION, ENTIDAD, null, "reporte=RECURSOS, formato=" + formato
                + ", institucionId=" + institucion.filtroAuditoria()
                + ", clubId=" + (club == null ? "todos" : club.id())
                + ", tipo=" + (tipo == null ? "todos" : tipo.name())
                + ", estado=" + (estado == null ? "todos" : estado.name()) + ", archivo=" + nombre);
        return new ArchivoReporte(nombre, formato, contenido);
    }

    DocumentoReporte documento(InstitucionReporte institucion, ClubResponse club, TipoRecurso tipo,
                               EstadoRecurso estado, List<RecursoResponse> inventario,
                               List<AsignacionRecursoResponse> asignaciones, UsuarioPrincipal usuario,
                               LocalDateTime ahora) {
        List<String> encabezado = List.of(
                "Institución: " + institucion.etiqueta(),
                "Club: " + (club == null ? TODOS_LOS_CLUBES : texto(club.nombre())),
                "Tipo de recurso: " + (tipo == null ? TODOS_LOS_TIPOS : etiqueta(tipo)),
                "Estado del recurso: " + (estado == null ? TODOS_LOS_ESTADOS : etiqueta(estado)),
                datosAl(ahora),
                generado(usuario, ahora),
                NOTA,
                inventario == null ? NOTA_SIN_INVENTARIO : NOTA_DISPONIBLES);

        List<TipoRecurso> tipos = tipo == null ? List.of(TipoRecurso.values()) : List.of(tipo);
        List<AsignacionRecursoResponse> vigentes = asignaciones.stream()
                .filter(a -> a.fechaDevolucion() == null).toList();
        List<AsignacionRecursoResponse> devueltas = asignaciones.stream()
                .filter(a -> a.fechaDevolucion() != null).toList();

        List<SeccionReporte> secciones = new ArrayList<>();
        if (inventario == null) {
            secciones.add(asignadasPorTipo(tipos, vigentes));
        } else {
            secciones.add(totalesPorTipo(tipos, inventario));
            secciones.add(inventario(inventario));
        }
        Map<Long, List<AsignacionRecursoResponse>> porInstitucion = new LinkedHashMap<>();
        vigentes.forEach(a -> porInstitucion.computeIfAbsent(a.institucionId(), id -> new ArrayList<>()).add(a));
        if (!institucion.soloDocente() && porInstitucion.size() > 1) {
            secciones.add(porInstitucion(tipos, porInstitucion));
        }
        secciones.add(vigentes(vigentes));
        secciones.add(devoluciones(devueltas));
        return new DocumentoReporte(TITULO, encabezado, secciones, ahora);
    }

    private static SeccionReporte asignadasPorTipo(List<TipoRecurso> tipos,
                                                   List<AsignacionRecursoResponse> vigentes) {
        List<List<Object>> filas = new ArrayList<>();
        tipos.forEach(t -> filas.add(fila(etiqueta(t), unidades(vigentes, t))));
        filas.add(fila("Total", unidades(vigentes, null)));
        return new SeccionReporte("Totales por tipo", new TablaReporte(List.of(
                ColumnaReporte.texto("Tipo de recurso", 3f),
                ColumnaReporte.numerica("Unidades asignadas", 1.5f)), filas));
    }

    private static SeccionReporte totalesPorTipo(List<TipoRecurso> tipos, List<RecursoResponse> inventario) {
        List<List<Object>> filas = new ArrayList<>();
        tipos.forEach(t -> filas.add(totales(etiqueta(t),
                inventario.stream().filter(r -> r.tipo() == t).toList())));
        filas.add(totales("Total", inventario));
        return new SeccionReporte("Totales por tipo", new TablaReporte(List.of(
                ColumnaReporte.texto("Tipo de recurso", 3f),
                ColumnaReporte.numerica("Registros", 1.2f),
                ColumnaReporte.numerica("Cantidad total", 1.2f),
                ColumnaReporte.numerica("Asignadas", 1.2f),
                ColumnaReporte.numerica("Disponibles", 1.2f),
                ColumnaReporte.numerica("No disponibles", 1.2f)), filas));
    }

    private static List<Object> totales(String nombre, List<RecursoResponse> recursos) {
        return fila(nombre, (long) recursos.size(), suma(recursos, RecursoResponse::cantidadTotal),
                suma(recursos, RecursoResponse::asignadas), suma(recursos, RecursoResponse::disponibles),
                suma(recursos, RecursoResponse::noDisponibles));
    }

    private static SeccionReporte inventario(List<RecursoResponse> inventario) {
        return new SeccionReporte("Inventario", new TablaReporte(List.of(
                ColumnaReporte.texto("Código", 1.3f),
                ColumnaReporte.texto("Recurso", 2.6f),
                ColumnaReporte.texto("Tipo", 1.2f),
                ColumnaReporte.centrada("Estado", 1.2f),
                ColumnaReporte.texto("Ubicación", 2f),
                ColumnaReporte.numerica("Total", 0.7f),
                ColumnaReporte.numerica("Asignadas", 0.9f),
                ColumnaReporte.numerica("Disponibles", 0.9f),
                ColumnaReporte.texto("Novedad", 2.4f)),
                inventario.stream().map(r -> fila(r.codigo(), r.nombre(), etiqueta(r.tipo()), etiqueta(r.estado()),
                        r.ubicacion(), r.cantidadTotal(), r.asignadas(), r.disponibles(), r.novedad())).toList()));
    }

    private static SeccionReporte porInstitucion(List<TipoRecurso> tipos,
                                                 Map<Long, List<AsignacionRecursoResponse>> instituciones) {
        List<ColumnaReporte> columnas = new ArrayList<>();
        columnas.add(ColumnaReporte.texto("Institución", 3.2f));
        tipos.forEach(t -> columnas.add(ColumnaReporte.numerica(etiqueta(t), 1.1f)));
        columnas.add(ColumnaReporte.numerica("Total de unidades", 1.1f));
        List<List<Object>> filas = new ArrayList<>();
        instituciones.values().forEach(asignaciones -> {
            List<Object> fila = new ArrayList<>();
            fila.add(asignaciones.get(0).institucionNombre());
            tipos.forEach(t -> fila.add(unidades(asignaciones, t)));
            fila.add(unidades(asignaciones, null));
            filas.add(fila);
        });
        return new SeccionReporte("Por institución", new TablaReporte(columnas, filas));
    }

    private static SeccionReporte vigentes(List<AsignacionRecursoResponse> vigentes) {
        return new SeccionReporte("Asignaciones vigentes", new TablaReporte(List.of(
                ColumnaReporte.texto("Institución", 2.4f),
                ColumnaReporte.texto("Club", 2f),
                ColumnaReporte.centrada("Estado del club", 1.1f),
                ColumnaReporte.texto("Código", 1.3f),
                ColumnaReporte.texto("Recurso", 2.4f),
                ColumnaReporte.texto("Tipo", 1.2f),
                ColumnaReporte.centrada("Estado", 1.2f),
                ColumnaReporte.numerica("Cantidad", 0.8f),
                ColumnaReporte.centrada("Entrega", 1f)),
                vigentes.stream().map(a -> fila(a.institucionNombre(), club(a), etiqueta(a.clubEstado()),
                        a.recursoCodigo(), a.recursoNombre(), etiqueta(a.recursoTipo()), etiqueta(a.recursoEstado()),
                        a.cantidad(), a.fechaEntrega())).toList()));
    }

    private static SeccionReporte devoluciones(List<AsignacionRecursoResponse> devueltas) {
        return new SeccionReporte("Devoluciones", new TablaReporte(List.of(
                ColumnaReporte.texto("Institución", 2.4f),
                ColumnaReporte.texto("Club", 2f),
                ColumnaReporte.texto("Código", 1.3f),
                ColumnaReporte.texto("Recurso", 2.4f),
                ColumnaReporte.numerica("Cantidad", 0.8f),
                ColumnaReporte.centrada("Entrega", 1f),
                ColumnaReporte.centrada("Devolución", 1f),
                ColumnaReporte.texto("Novedad de la devolución", 2.4f)),
                devueltas.stream().map(a -> fila(a.institucionNombre(), club(a), a.recursoCodigo(),
                        a.recursoNombre(), a.cantidad(), a.fechaEntrega(), a.fechaDevolucion(),
                        a.novedadDevolucion())).toList()));
    }

    private static List<AsignacionRecursoResponse> ordenar(List<AsignacionRecursoResponse> asignaciones) {
        Collator collator = collator();
        return asignaciones.stream()
                .sorted(Comparator.comparing((AsignacionRecursoResponse a) -> texto(a.institucionNombre()), collator)
                        .thenComparing(AsignacionRecursoResponse::institucionId)
                        .thenComparing(ReporteRecursosService::club, collator)
                        .thenComparing(AsignacionRecursoResponse::recursoCodigo)
                        .thenComparing(AsignacionRecursoResponse::fechaEntrega)
                        .thenComparing(AsignacionRecursoResponse::id))
                .toList();
    }

    private static String club(AsignacionRecursoResponse asignacion) {
        return asignacion.clubId() == null ? TODA_LA_INSTITUCION : asignacion.clubNombre();
    }

    private static long unidades(List<AsignacionRecursoResponse> asignaciones, TipoRecurso tipo) {
        return asignaciones.stream().filter(a -> tipo == null || a.recursoTipo() == tipo)
                .mapToLong(AsignacionRecursoResponse::cantidad).sum();
    }

    private static long suma(List<RecursoResponse> recursos, ToLongFunction<RecursoResponse> cantidad) {
        return recursos.stream().mapToLong(cantidad).sum();
    }
}
