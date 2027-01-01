package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.certificados.CertificadoService;
import ec.edu.ups.tipi.certificados.EstadoCertificado;
import ec.edu.ups.tipi.certificados.TipoCertificado;
import ec.edu.ups.tipi.certificados.dto.CertificadoResponse;
import ec.edu.ups.tipi.certificados.dto.CertificadoResumenResponse;
import ec.edu.ups.tipi.certificados.dto.CertificadoVista;
import ec.edu.ups.tipi.clubes.dto.ClubResponse;
import ec.edu.ups.tipi.reportes.AmbitoReportes.Ambito;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import static ec.edu.ups.tipi.reportes.ApoyoReportes.todas;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.verificarRango;

@Service
@RequiredArgsConstructor
public class ReporteCertificadosService {

    public static final String TITULO = "TIPI 3.0 · Reporte de certificados";
    public static final String NOTA = "Los certificados no se eliminan: un certificado anulado conserva su código "
            + "y deja de ser válido en la verificación pública.";
    public static final String TODOS_LOS_TIPOS = "Todos los tipos";
    public static final String VIGENTE = "Vigente";
    public static final String VIGENTES_Y_ANULADOS = "Vigentes y anulados";

    static final int TAMANO_PAGINA = 100;

    private final CertificadoService certificadoService;
    private final AmbitoReportes ambitos;
    private final ApoyoReportes apoyo;
    private final AuditoriaService auditoria;

    public ArchivoReporte generar(FormatoReporte formato, Integer periodoId, Long institucionId, Long clubId,
                                  TipoCertificado tipo, EstadoCertificado estado, LocalDate desde, LocalDate hasta,
                                  UsuarioPrincipal usuario) {
        verificarRango(desde, hasta);
        Ambito ambito = ambitos.resolver(periodoId, institucionId, clubId, usuario);

        Set<Long> clubesDelPeriodo = ambito.clubes().stream().map(ClubResponse::id).collect(Collectors.toSet());
        List<CertificadoVista> certificados = todas(pagina -> certificadoService.listar(null, institucionId, clubId,
                null, tipo, estado, desde, hasta, pagina, TAMANO_PAGINA, usuario)).stream()
                .filter(c -> clubesDelPeriodo.contains(datos(c).clubId()))
                .toList();

        LocalDateTime ahora = LocalDateTime.now(ZONA);
        Filtros filtros = new Filtros(ambito, tipo, estado, desde, hasta);

        DocumentoReporte documento = documento(filtros, certificados, usuario, ahora);
        byte[] contenido = apoyo.generar(documento, formato);
        String nombre = ambito.nombreArchivo("certificados", ahora, formato);

        auditoria.registrar(ACCION, ENTIDAD, ambito.clubId(),
                "reporte=CERTIFICADOS, formato=" + formato + ", " + ambito.filtrosAuditoria()
                        + ", tipo=" + (tipo == null ? "todos" : tipo.name())
                        + ", estado=" + (estado == null ? "todos" : estado.name())
                        + ", desde=" + desde + ", hasta=" + hasta
                        + ", archivo=" + nombre);
        return new ArchivoReporte(nombre, formato, contenido);
    }

    DocumentoReporte documento(Filtros filtros, List<CertificadoVista> certificados, UsuarioPrincipal usuario,
                               LocalDateTime ahora) {
        Ambito ambito = filtros.ambito();
        List<String> encabezado = List.of(
                "Período: " + texto(ambito.periodoNombre()),
                "Institución: " + ambito.institucion().etiqueta(),
                "Club: " + ambito.etiquetaClub(),
                "Tipo: " + (filtros.tipo() == null ? TODOS_LOS_TIPOS : etiqueta(filtros.tipo())),
                "Estado: " + (filtros.estado() == null ? VIGENTES_Y_ANULADOS : etiquetaDeEstado(filtros.estado())),
                "Rango de emisión: " + rango(filtros.desde(), filtros.hasta()),
                datosAl(ahora),
                generado(usuario, ahora),
                NOTA);

        List<TipoCertificado> tipos = filtros.tipo() == null ? List.of(TipoCertificado.values())
                : List.of(filtros.tipo());
        List<ClubResponse> ordenados = ambito.clubes();

        Map<Long, Conteo> porClub = new LinkedHashMap<>();
        Map<String, Conteo> porInstitucion = new LinkedHashMap<>();
        for (ClubResponse club : ordenados) {
            porClub.put(club.id(), new Conteo());
            porInstitucion.computeIfAbsent(texto(club.institucionNombre()), k -> new Conteo());
        }
        Map<Long, String> institucionDelClub = ordenados.stream()
                .collect(Collectors.toMap(ClubResponse::id, c -> texto(c.institucionNombre())));
        Conteo total = new Conteo();
        for (CertificadoVista vista : certificados) {
            Datos d = datos(vista);
            total.agregar(d);
            porClub.get(d.clubId()).agregar(d);
            porInstitucion.get(institucionDelClub.get(d.clubId())).agregar(d);
        }

        List<SeccionReporte> secciones = new ArrayList<>();
        secciones.add(new SeccionReporte("Totales", tablaTotales(tipos, total)));
        if (ambito.porInstitucion()) {
            List<ColumnaReporte> columnas = new ArrayList<>();
            columnas.add(ColumnaReporte.texto("Institución", 3.2f));
            columnas.addAll(columnasPorTipo(tipos));
            List<List<Object>> filas = new ArrayList<>();
            porInstitucion.forEach((nombre, conteo) -> {
                List<Object> fila = new ArrayList<>();
                fila.add(nombre);
                fila.addAll(conteo.valoresPorTipo(tipos));
                filas.add(fila);
            });
            secciones.add(new SeccionReporte("Por institución", new TablaReporte(columnas, filas)));
        }
        List<ColumnaReporte> columnasClub = new ArrayList<>();
        columnasClub.add(ColumnaReporte.texto("Institución", 2.6f));
        columnasClub.add(ColumnaReporte.texto("Club", 2.2f));
        columnasClub.addAll(columnasPorTipo(tipos));
        List<List<Object>> filasClub = new ArrayList<>();
        for (ClubResponse club : ordenados) {
            List<Object> fila = new ArrayList<>(fila(club.institucionNombre(), club.nombre()));
            fila.addAll(porClub.get(club.id()).valoresPorTipo(tipos));
            filasClub.add(fila);
        }
        secciones.add(new SeccionReporte("Por club", new TablaReporte(columnasClub, filasClub)));
        secciones.add(new SeccionReporte("Certificados", tablaCertificados(certificados)));
        return new DocumentoReporte(TITULO, encabezado, secciones, ahora);
    }

    private static TablaReporte tablaTotales(List<TipoCertificado> tipos, Conteo total) {
        List<List<Object>> filas = new ArrayList<>();
        for (TipoCertificado tipo : tipos) {
            long vigentes = total.vigentes(tipo);
            long anulados = total.anulados(tipo);
            filas.add(fila(etiqueta(tipo), vigentes, anulados, vigentes + anulados));
        }
        filas.add(fila("Total", total.vigentes(), total.anulados(), total.total()));
        return new TablaReporte(List.of(
                ColumnaReporte.texto("Tipo de certificado", 3f),
                ColumnaReporte.numerica("Vigentes", 1.1f),
                ColumnaReporte.numerica("Anulados", 1.1f),
                ColumnaReporte.numerica("Total", 1.1f)), filas);
    }

    private static List<ColumnaReporte> columnasPorTipo(List<TipoCertificado> tipos) {
        List<ColumnaReporte> columnas = new ArrayList<>();
        for (TipoCertificado tipo : tipos) {
            columnas.add(ColumnaReporte.numerica(etiqueta(tipo) + " (vigentes)", 1.3f));
        }
        columnas.add(ColumnaReporte.numerica("Anulados", 1f));
        columnas.add(ColumnaReporte.numerica("Total", 1f));
        return columnas;
    }

    private TablaReporte tablaCertificados(List<CertificadoVista> certificados) {
        boolean conNombres = !certificados.isEmpty()
                && certificados.stream().allMatch(c -> c instanceof CertificadoResponse);
        List<ColumnaReporte> columnas = new ArrayList<>();
        columnas.add(ColumnaReporte.centrada("Fecha de emisión", 4.8f));
        columnas.add(ColumnaReporte.centrada("Código de verificación", 9f));
        columnas.add(ColumnaReporte.texto("Tipo", conNombres ? 5.2f : 8f));
        columnas.add(ColumnaReporte.texto("Título", conNombres ? 6f : 12f));
        columnas.add(ColumnaReporte.centrada("Estado", 4f));
        columnas.add(ColumnaReporte.centrada("Código", 5.6f));
        if (conNombres) {
            columnas.add(ColumnaReporte.texto("Apellidos", 4.8f));
            columnas.add(ColumnaReporte.texto("Nombres", 4.8f));
        }
        columnas.add(ColumnaReporte.texto("Institución", conNombres ? 5.8f : 13f));
        columnas.add(ColumnaReporte.texto("Club", conNombres ? 4.8f : 10f));
        if (conNombres) {
            columnas.add(ColumnaReporte.texto("Emitido por", 5.6f));
        }
        columnas.add(ColumnaReporte.centrada("Fecha de anulación", 4.8f));
        if (conNombres) {
            columnas.add(ColumnaReporte.texto("Anulado por", 5.6f));
            columnas.add(ColumnaReporte.texto("Motivo de anulación", 6.2f));
        }

        List<CertificadoVista> ordenados = certificados.stream()
                .sorted(Comparator.comparing((CertificadoVista c) -> datos(c).fechaEmision(),
                                Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(c -> valor(datos(c).codigoVerificacion())))
                .toList();
        List<List<Object>> filas = new ArrayList<>();
        for (CertificadoVista vista : ordenados) {
            Datos d = datos(vista);
            List<Object> fila = new ArrayList<>(fila(d.fechaEmision(), d.codigoVerificacion(), etiqueta(d.tipo()),
                    d.titulo(), etiquetaDeEstado(d.estado()), d.estudianteCodigo()));
            if (conNombres) {
                CertificadoResponse c = (CertificadoResponse) vista;
                fila.add(c.estudianteApellidos());
                fila.add(c.estudianteNombres());
            }
            fila.add(d.institucionNombre());
            fila.add(d.clubNombre());
            if (conNombres) {
                fila.add(((CertificadoResponse) vista).emitidoPorNombre());
            }
            fila.add(fecha(d.fechaAnulacion()));
            if (conNombres) {
                CertificadoResponse c = (CertificadoResponse) vista;
                fila.add(c.anuladoPorNombre());
                fila.add(c.motivoAnulacion());
            }
            filas.add(fila);
        }
        return new TablaReporte(columnas, filas);
    }

    private static Datos datos(CertificadoVista vista) {
        if (vista instanceof CertificadoResponse c) {
            return new Datos(c.codigoVerificacion(), c.tipo(), c.titulo(), c.estado(), c.estudianteCodigo(),
                    c.institucionNombre(), c.clubId(), c.clubNombre(), c.fechaEmision(), c.fechaAnulacion());
        }
        CertificadoResumenResponse r = (CertificadoResumenResponse) vista;
        return new Datos(r.codigoVerificacion(), r.tipo(), r.titulo(), r.estado(), r.estudianteCodigo(),
                r.institucionNombre(), r.clubId(), r.clubNombre(), r.fechaEmision(), r.fechaAnulacion());
    }

    static String etiquetaDeEstado(EstadoCertificado estado) {
        return estado == EstadoCertificado.EMITIDO ? VIGENTE : etiqueta(estado);
    }

    private static LocalDate fecha(Instant instante) {
        return instante == null ? null : LocalDate.ofInstant(instante, ZONA);
    }

    private static String valor(String texto) {
        return texto == null ? "" : texto;
    }

    record Filtros(Ambito ambito, TipoCertificado tipo, EstadoCertificado estado, LocalDate desde,
                   LocalDate hasta) {
    }

    private record Datos(String codigoVerificacion, TipoCertificado tipo, String titulo, EstadoCertificado estado,
                         String estudianteCodigo, String institucionNombre, Long clubId, String clubNombre,
                         LocalDate fechaEmision, Instant fechaAnulacion) {
    }

    private static final class Conteo {

        private final Map<TipoCertificado, Long> vigentes = new EnumMap<>(TipoCertificado.class);
        private final Map<TipoCertificado, Long> anulados = new EnumMap<>(TipoCertificado.class);

        private void agregar(Datos d) {
            Map<TipoCertificado, Long> destino = d.estado() == EstadoCertificado.ANULADO ? anulados : vigentes;
            destino.merge(d.tipo(), 1L, Long::sum);
        }

        private long vigentes(TipoCertificado tipo) {
            return vigentes.getOrDefault(tipo, 0L);
        }

        private long anulados(TipoCertificado tipo) {
            return anulados.getOrDefault(tipo, 0L);
        }

        private long vigentes() {
            return vigentes.values().stream().mapToLong(Long::longValue).sum();
        }

        private long anulados() {
            return anulados.values().stream().mapToLong(Long::longValue).sum();
        }

        private long total() {
            return vigentes() + anulados();
        }

        private List<Object> valoresPorTipo(List<TipoCertificado> tipos) {
            List<Object> valores = new ArrayList<>();
            for (TipoCertificado tipo : tipos) {
                valores.add(vigentes(tipo));
            }
            valores.add(anulados());
            valores.add(total());
            return valores;
        }
    }
}
