package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.common.PaginaResponse;
import ec.edu.ups.tipi.instituciones.Institucion;
import ec.edu.ups.tipi.instituciones.InstitucionRepository;
import ec.edu.ups.tipi.security.AlcanceInstitucional;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.seguimiento.dto.InstitucionSeguimientoResponse;
import ec.edu.ups.tipi.seguimiento.dto.ResumenSeguimientoResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.text.Collator;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.IntFunction;

@Component
@RequiredArgsConstructor
public class ApoyoReportes {

    public static final String ACCION = "REPORTE_EXPORTADO";
    public static final String ENTIDAD = "REPORTE";
    public static final String TODAS = "Todas las instituciones";
    public static final String CLUBES_DEL_DOCENTE = "Clubes que coordina el docente";
    public static final String TODO_EL_PERIODO = "Todo el período";
    public static final ZoneId ZONA = ZoneId.of("America/Guayaquil");
    public static final Locale ES = Locale.forLanguageTag("es-EC");
    public static final DateTimeFormatter SELLO = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm");

    private static final String DOCENTE = "DOCENTE";

    private final InstitucionRepository institucionRepository;
    private final AlcanceInstitucional alcance;
    private final GeneradorPdfReporte generadorPdf;
    private final GeneradorXlsxReporte generadorXlsx;

    public record InstitucionReporte(Long id, boolean soloDocente, String nombre) {

        public String etiqueta() {
            return soloDocente ? CLUBES_DEL_DOCENTE : id == null ? TODAS : nombre;
        }

        public String sufijoArchivo() {
            return soloDocente ? "mis-clubes" : id == null ? "todas" : slug(nombre);
        }

        public String filtroAuditoria() {
            return soloDocente ? "clubes del docente" : id == null ? "todas" : String.valueOf(id);
        }
    }

    public byte[] generar(DocumentoReporte documento, FormatoReporte formato) {
        return switch (formato) {
            case PDF -> generadorPdf.generar(documento);
            case XLSX -> generadorXlsx.generar(documento);
        };
    }

    public InstitucionReporte institucion(ResumenSeguimientoResponse r, Long institucionId,
                                          UsuarioPrincipal usuario) {
        Long filtrada = r.institucionId() != null ? r.institucionId() : institucionId;
        boolean soloDocente = !alcance.esGlobal(usuario) && r.institucionId() == null;
        String nombre = soloDocente || filtrada == null ? null : nombreInstitucion(r, filtrada);
        return new InstitucionReporte(soloDocente ? null : filtrada, soloDocente, nombre);
    }

    public InstitucionReporte institucion(Long institucionFiltrada, UsuarioPrincipal usuario) {
        if (alcance.esGlobal(usuario)) {
            return institucionFiltrada == null ? new InstitucionReporte(null, false, null)
                    : new InstitucionReporte(institucionFiltrada, false, nombreInstitucion(institucionFiltrada));
        }
        if (DOCENTE.equals(usuario.getRolCodigo())) {
            return new InstitucionReporte(null, true, null);
        }
        Long propia = alcance.institucionPropia(usuario);
        return new InstitucionReporte(propia, false, nombreInstitucion(propia));
    }

    public InstitucionReporte institucionDeLaCuenta(Long institucionFiltrada, UsuarioPrincipal usuario) {
        Long id = alcance.esGlobal(usuario) ? institucionFiltrada : alcance.institucionPropia(usuario);
        return new InstitucionReporte(id, false, id == null ? null : nombreInstitucion(id));
    }

    public static String etiqueta(Enum<?> valor) {
        if (valor == null) {
            return null;
        }
        return switch (valor.name()) {
            case "CRITICO" -> "Crítico";
            case "PLANIFICADO" -> "Planificado";
            case "HIBRIDO" -> "Híbrido";
            case "KIT_ROBOTICA" -> "Kit de robótica";
            case "FOTOGRAFIA" -> "Fotografía";
            case "PARTICIPACION_CURSO" -> "Participación en curso";
            case "APROBACION_CURSO" -> "Aprobación de curso";
            case "PARTICIPACION_COMPETENCIA" -> "Participación en competencia";
            case "RECONOCIMIENTO_COMPETENCIA" -> "Reconocimiento en competencia";
            default -> {
                String texto = valor.name().replace('_', ' ').toLowerCase(ES);
                yield Character.toUpperCase(texto.charAt(0)) + texto.substring(1);
            }
        };
    }

    public static String slug(String valor) {
        if (valor == null) {
            return "sin-nombre";
        }
        String sinTildes = Normalizer.normalize(valor, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        String limpio = sinTildes.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (limpio.length() > 60) {
            String corte = limpio.substring(0, 60);
            int guion = corte.lastIndexOf('-');
            limpio = (guion > 20 ? corte.substring(0, guion) : corte).replaceAll("-+$", "");
        }
        return limpio.isEmpty() ? "sin-nombre" : limpio;
    }

    public static String generado(UsuarioPrincipal usuario, LocalDateTime ahora) {
        return "Generado el " + FormatoValores.fechaHora(ahora) + " (America/Guayaquil) por "
                + usuario.getUsername();
    }

    public static String datosAl(LocalDateTime ahora) {
        return "Datos al " + FormatoValores.fechaHora(ahora);
    }

    public static void verificarRango(LocalDate desde, LocalDate hasta) {
        if (desde != null && hasta != null && hasta.isBefore(desde)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "La fecha «hasta» no puede ser anterior a «desde».");
        }
    }

    public static String rango(LocalDate desde, LocalDate hasta) {
        if (desde == null && hasta == null) {
            return TODO_EL_PERIODO;
        }
        if (hasta == null) {
            return "desde el " + FormatoValores.fecha(desde);
        }
        if (desde == null) {
            return "hasta el " + FormatoValores.fecha(hasta);
        }
        return FormatoValores.fecha(desde) + " – " + FormatoValores.fecha(hasta);
    }

    public static Collator collator() {
        Collator collator = Collator.getInstance(ES);
        collator.setStrength(Collator.SECONDARY);
        return collator;
    }

    public static String texto(String valor) {
        return valor == null || valor.isBlank() ? FormatoValores.NULO : valor;
    }

    public static List<Object> fila(Object... valores) {
        return Arrays.asList(valores);
    }

    public static <T> List<T> todas(IntFunction<PaginaResponse<T>> consulta) {
        List<T> resultado = new ArrayList<>();
        int pagina = 0;
        PaginaResponse<T> actual = consulta.apply(pagina);
        resultado.addAll(actual.contenido());
        while (pagina + 1 < actual.totalPaginas()) {
            pagina++;
            actual = consulta.apply(pagina);
            resultado.addAll(actual.contenido());
        }
        return resultado;
    }

    private String nombreInstitucion(ResumenSeguimientoResponse r, Long institucionId) {
        return r.instituciones().stream()
                .filter(i -> institucionId.equals(i.institucionId()))
                .map(InstitucionSeguimientoResponse::institucionNombre)
                .findFirst()
                .orElseGet(() -> nombreInstitucion(institucionId));
    }

    private String nombreInstitucion(Long institucionId) {
        return institucionRepository.findById(institucionId).map(Institucion::getNombre)
                .orElse("Institución " + institucionId);
    }
}
