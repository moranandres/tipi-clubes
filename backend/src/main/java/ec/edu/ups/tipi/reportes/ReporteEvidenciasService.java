package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.clubes.dto.ClubResponse;
import ec.edu.ups.tipi.evidencias.EstadoEvidencia;
import ec.edu.ups.tipi.evidencias.EvidenciaService;
import ec.edu.ups.tipi.evidencias.TipoEvidencia;
import ec.edu.ups.tipi.evidencias.dto.EvidenciaReporteResponse;
import ec.edu.ups.tipi.reportes.AmbitoReportes.Ambito;
import ec.edu.ups.tipi.security.AlcanceInstitucional;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static ec.edu.ups.tipi.reportes.ApoyoReportes.ACCION;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.ENTIDAD;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.ZONA;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.datosAl;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.etiqueta;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.fila;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.generado;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.rango;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.texto;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.verificarRango;

@Service
@RequiredArgsConstructor
public class ReporteEvidenciasService {

    public static final String TITULO = "TIPI 3.0 · Reporte de evidencias";
    public static final String TODOS_LOS_TIPOS = "Todos los tipos";
    public static final String NOTA_CLUBES = "Clubes con evidencias = clubes con al menos una evidencia que cumple "
            + "los filtros / clubes del período que no están en estado Planificado.";
    public static final String NOTA_DATOS_MINIMOS = "Este reporte no incluye la descripción ni el nombre del archivo "
            + "de cada evidencia, porque su rol no puede verlos.";

    private final AmbitoReportes ambitos;
    private final EvidenciaService evidenciaService;
    private final AlcanceInstitucional alcance;
    private final ApoyoReportes apoyo;
    private final AuditoriaService auditoria;

    public ArchivoReporte generar(FormatoReporte formato, Integer periodoId, Long institucionId, Long clubId,
                                  TipoEvidencia tipo, EstadoEvidencia estado, LocalDate desde, LocalDate hasta,
                                  UsuarioPrincipal usuario) {
        verificarRango(desde, hasta);
        Filtros filtros = new Filtros(ambitos.resolver(periodoId, institucionId, clubId, usuario), tipo,
                estado == null ? EstadoEvidencia.ACTIVA : estado, desde, hasta);
        Ambito ambito = filtros.ambito();
        List<EvidenciaReporteResponse> evidencias = evidenciaService.listarDeClubes(
                ambito.clubesIniciados().stream().map(ClubResponse::id).toList(), tipo, filtros.estado(), desde, hasta,
                usuario);
        LocalDateTime ahora = LocalDateTime.now(ZONA);

        DocumentoReporte documento = documento(filtros, evidencias, usuario, ahora);
        byte[] contenido = apoyo.generar(documento, formato);
        String nombre = ambito.nombreArchivo("evidencias", ahora, formato);

        auditoria.registrar(ACCION, ENTIDAD, ambito.clubId(), "reporte=EVIDENCIAS, formato=" + formato + ", "
                + ambito.filtrosAuditoria() + ", tipo=" + (tipo == null ? "todos" : tipo.name())
                + ", estado=" + filtros.estado().name() + ", desde=" + desde + ", hasta=" + hasta
                + ", archivo=" + nombre);
        return new ArchivoReporte(nombre, formato, contenido);
    }

    DocumentoReporte documento(Filtros filtros, List<EvidenciaReporteResponse> evidencias, UsuarioPrincipal usuario,
                               LocalDateTime ahora) {
        Ambito ambito = filtros.ambito();
        boolean minima = alcance.soloDatosMinimos(usuario);
        List<String> encabezado = new ArrayList<>(List.of(
                "Período: " + texto(ambito.periodoNombre()),
                "Institución: " + ambito.institucion().etiqueta(),
                "Club: " + ambito.etiquetaClub(),
                "Tipo: " + (filtros.tipo() == null ? TODOS_LOS_TIPOS : etiqueta(filtros.tipo())),
                "Estado: " + etiqueta(filtros.estado()),
                "Rango de fechas de la evidencia: " + rango(filtros.desde(), filtros.hasta()),
                datosAl(ahora),
                generado(usuario, ahora),
                NOTA_CLUBES));
        if (minima) {
            encabezado.add(NOTA_DATOS_MINIMOS);
        }

        List<TipoEvidencia> tipos = filtros.tipo() == null ? List.of(TipoEvidencia.values())
                : List.of(filtros.tipo());
        List<ClubResponse> clubes = ambito.clubesIniciados();
        Map<Long, List<EvidenciaReporteResponse>> porClub = evidencias.stream()
                .collect(Collectors.groupingBy(EvidenciaReporteResponse::clubId));

        List<List<Object>> totales = new ArrayList<>();
        tipos.forEach(tipo -> totales.add(fila(etiqueta(tipo), contar(evidencias, tipo))));
        totales.add(fila("Total", (long) evidencias.size()));

        List<SeccionReporte> secciones = new ArrayList<>();
        secciones.add(new SeccionReporte("Totales por tipo", new TablaReporte(List.of(
                ColumnaReporte.texto("Tipo de evidencia", 3f),
                ColumnaReporte.numerica("Evidencias", 1.5f)), totales)));
        secciones.add(new SeccionReporte("Clubes con evidencias", new TablaReporte(columnasDeClubes(),
                List.of(filaDeClubes(clubes, porClub)))));
        if (ambito.porInstitucion()) {
            Map<Long, List<ClubResponse>> porInstitucion = clubes.stream().collect(Collectors.groupingBy(
                    ClubResponse::institucionId, LinkedHashMap::new, Collectors.toList()));
            List<ColumnaReporte> columnas = new ArrayList<>();
            columnas.add(ColumnaReporte.texto("Institución", 3.2f));
            columnas.addAll(columnasPorTipo(tipos));
            columnas.addAll(columnasDeClubes());
            List<List<Object>> filas = new ArrayList<>();
            for (List<ClubResponse> suyos : porInstitucion.values()) {
                List<EvidenciaReporteResponse> deLaInstitucion = suyos.stream()
                        .flatMap(c -> porClub.getOrDefault(c.id(), List.of()).stream()).toList();
                List<Object> fila = new ArrayList<>();
                fila.add(suyos.get(0).institucionNombre());
                fila.addAll(valoresPorTipo(tipos, deLaInstitucion));
                fila.addAll(filaDeClubes(suyos, porClub));
                filas.add(fila);
            }
            secciones.add(new SeccionReporte("Por institución", new TablaReporte(columnas, filas)));
        }

        List<ColumnaReporte> columnasClub = new ArrayList<>(List.of(
                ColumnaReporte.texto("Institución", 2.6f),
                ColumnaReporte.texto("Club", 2.2f)));
        columnasClub.addAll(columnasPorTipo(tipos));
        List<List<Object>> filasClub = new ArrayList<>();
        List<List<Object>> detalle = new ArrayList<>();
        for (ClubResponse club : clubes) {
            List<EvidenciaReporteResponse> suyas = porClub.getOrDefault(club.id(), List.of());
            List<Object> fila = new ArrayList<>(fila(club.institucionNombre(), club.nombre()));
            fila.addAll(valoresPorTipo(tipos, suyas));
            filasClub.add(fila);
            suyas.forEach(e -> detalle.add(filaDetalle(club, e, minima)));
        }
        secciones.add(new SeccionReporte("Por club", new TablaReporte(columnasClub, filasClub)));
        secciones.add(new SeccionReporte("Evidencias", new TablaReporte(columnasDetalle(minima), detalle)));
        return new DocumentoReporte(TITULO, encabezado, secciones, ahora);
    }

    private static List<ColumnaReporte> columnasDetalle(boolean minima) {
        List<ColumnaReporte> columnas = new ArrayList<>(List.of(
                ColumnaReporte.texto("Institución", 2.2f),
                ColumnaReporte.texto("Club", 1.9f),
                ColumnaReporte.texto("Actividad", 2.2f),
                ColumnaReporte.centrada("Fecha", 1.2f),
                ColumnaReporte.centrada("Tipo", 1.2f),
                ColumnaReporte.texto("Título", 2.2f)));
        if (!minima) {
            columnas.add(ColumnaReporte.texto("Descripción", 2.8f));
        }
        columnas.add(ColumnaReporte.texto("Responsable de la actividad", 1.9f));
        columnas.add(ColumnaReporte.texto("Enlace o referencia", 2.6f));
        return columnas;
    }

    private static List<Object> filaDetalle(ClubResponse club, EvidenciaReporteResponse e, boolean minima) {
        List<Object> fila = new ArrayList<>(fila(club.institucionNombre(), club.nombre(), e.actividadTema(),
                e.fechaEvidencia(), etiqueta(e.tipo()), e.titulo()));
        if (!minima) {
            fila.add(e.descripcion());
        }
        fila.add(e.responsableNombre());
        fila.add(referencia(e));
        return fila;
    }

    private static String referencia(EvidenciaReporteResponse e) {
        if (e.url() != null) {
            return e.url();
        }
        return "Evidencia N.º " + e.id() + (e.archivoNombre() == null ? "" : " · " + e.archivoNombre())
                + (e.archivoEliminado() ? " (archivo eliminado)" : "");
    }

    private static List<ColumnaReporte> columnasPorTipo(List<TipoEvidencia> tipos) {
        List<ColumnaReporte> columnas = new ArrayList<>();
        tipos.forEach(tipo -> columnas.add(ColumnaReporte.numerica(etiqueta(tipo), 1.1f)));
        columnas.add(ColumnaReporte.numerica("Total", 1f));
        return columnas;
    }

    private static List<Object> valoresPorTipo(List<TipoEvidencia> tipos, List<EvidenciaReporteResponse> evidencias) {
        List<Object> valores = new ArrayList<>();
        tipos.forEach(tipo -> valores.add(contar(evidencias, tipo)));
        valores.add((long) evidencias.size());
        return valores;
    }

    private static List<ColumnaReporte> columnasDeClubes() {
        return List.of(
                ColumnaReporte.numerica("Clubes", 1f),
                ColumnaReporte.numerica("Clubes con evidencias", 1.1f),
                ColumnaReporte.numerica("% de clubes con evidencias", 1.2f));
    }

    private static List<Object> filaDeClubes(List<ClubResponse> clubes,
                                             Map<Long, List<EvidenciaReporteResponse>> porClub) {
        long conEvidencias = clubes.stream().filter(c -> porClub.containsKey(c.id())).count();
        return fila((long) clubes.size(), conEvidencias, Porcentaje.de(conEvidencias, clubes.size()));
    }

    private static long contar(List<EvidenciaReporteResponse> evidencias, TipoEvidencia tipo) {
        return evidencias.stream().filter(e -> e.tipo() == tipo).count();
    }

    record Filtros(Ambito ambito, TipoEvidencia tipo, EstadoEvidencia estado, LocalDate desde, LocalDate hasta) {
    }
}
