package ec.edu.ups.tipi.respaldos;

import ec.edu.ups.tipi.correo.AvisoCorreo;
import ec.edu.ups.tipi.correo.AvisoCorreoRepository;
import ec.edu.ups.tipi.correo.AvisosCorreo;
import ec.edu.ups.tipi.correo.EstadoAviso;
import ec.edu.ups.tipi.correo.FormatoFechas;
import ec.edu.ups.tipi.correo.MensajeCorreo;
import ec.edu.ups.tipi.correo.PlantillaAviso;
import ec.edu.ups.tipi.correo.TipoAviso;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

@Slf4j
@Component
public class AvisosRespaldos {

    public static final int HORAS_MAXIMAS_SIN_RESPALDO = 26;
    private static final ZoneId ZONA = ZoneId.of(RespaldoPropiedades.ZONA_HORARIA);
    private static final Pattern RUTA = Pattern.compile("(?<![\\w/\\\\])(?:[A-Za-z]:)?(?:[\\\\/][^\\s\\\\/\"'«»:;,()]+)+[\\\\/]?");
    private static final String SIN_MOTIVO = "El servidor no registró el motivo.";
    private static final String RUTA_RESPALDOS = "/portal/respaldos";

    private final AvisosCorreo avisos;
    private final AvisoCorreoRepository historial;
    private final RespaldoRepository repository;
    private final RespaldoPropiedades propiedades;
    private final String frontendBaseUrl;
    private final Clock reloj;

    @Autowired
    public AvisosRespaldos(AvisosCorreo avisos, AvisoCorreoRepository historial, RespaldoRepository repository,
                           RespaldoPropiedades propiedades, @Value("${tipi.frontend.base-url}") String frontendBaseUrl) {
        this(avisos, historial, repository, propiedades, frontendBaseUrl, Clock.systemUTC());
    }

    public AvisosRespaldos(AvisosCorreo avisos, AvisoCorreoRepository historial, RespaldoRepository repository,
                           RespaldoPropiedades propiedades, String frontendBaseUrl, Clock reloj) {
        this.avisos = avisos;
        this.historial = historial;
        this.repository = repository;
        this.propiedades = propiedades;
        this.frontendBaseUrl = frontendBaseUrl.endsWith("/")
                ? frontendBaseUrl.substring(0, frontendBaseUrl.length() - 1) : frontendBaseUrl;
        this.reloj = reloj;
    }

    @Async
    @TransactionalEventListener(fallbackExecution = true)
    public void alFallar(AvisoDeRespaldo evento) {
        try {
            avisarFallo(evento);
        } catch (RuntimeException e) {
            log.error("No se pudo procesar el aviso {} del respaldo {}: {}", evento.tipo(), evento.respaldoId(),
                    e.getMessage(), e);
        }
    }

    Optional<AvisoCorreo> avisarFallo(AvisoDeRespaldo evento) {
        Optional<Respaldo> respaldo = repository.findById(evento.respaldoId());
        if (respaldo.isEmpty()) {
            log.warn("No se envió el aviso {} porque no existe el respaldo {}.", evento.tipo(), evento.respaldoId());
            return Optional.empty();
        }
        MensajeCorreo mensaje = switch (evento.tipo()) {
            case RESPALDO_FALLIDO -> mensajeDeFallo(respaldo.get());
            case VERIFICACION_FALLIDA -> mensajeDeVerificacion(respaldo.get());
            default -> throw new IllegalArgumentException("Tipo de aviso de respaldo no válido: " + evento.tipo());
        };
        return Optional.of(avisos.avisar(evento.tipo(), evento.respaldoId(), mensaje));
    }

    public Optional<AvisoCorreo> revisarAtrasados() {
        if (!propiedades.habilitado()) {
            log.debug("Los respaldos están deshabilitados; no se revisa si están al día.");
            return Optional.empty();
        }
        Instant ahora = reloj.instant();
        Optional<Respaldo> ultimo = repository.findFirstByEstadoOrderByInicioDescIdDesc(EstadoRespaldo.COMPLETADO);
        if (ultimo.isPresent() && !ultimo.get().getInicio()
                .isBefore(ahora.minus(Duration.ofHours(HORAS_MAXIMAS_SIN_RESPALDO)))) {
            return Optional.empty();
        }
        Instant inicioDelDia = ahora.atZone(ZONA).toLocalDate().atStartOfDay(ZONA).toInstant();
        if (historial.existsByTipoAndEstadoAndFechaGreaterThanEqual(TipoAviso.SIN_RESPALDO_RECIENTE,
                EstadoAviso.ENVIADO, inicioDelDia)) {
            log.info("Ya se avisó hoy que no hay un respaldo reciente.");
            return Optional.empty();
        }
        return Optional.of(avisos.avisar(TipoAviso.SIN_RESPALDO_RECIENTE, null,
                mensajeSinRespaldo(ultimo.orElse(null), ahora)));
    }

    MensajeCorreo mensajeDeFallo(Respaldo respaldo) {
        Instant momento = respaldo.getFin() != null ? respaldo.getFin() : respaldo.getInicio();
        return PlantillaAviso.crear(
                "TIPI 3.0: el respaldo del {{dia}} falló",
                "El respaldo del {{dia}} falló",
                "El respaldo N.º {{id}} terminó con error y no dejó una copia de seguridad nueva.",
                List.of(new PlantillaAviso.Dato("Fecha y hora", "{{momento}}"),
                        new PlantillaAviso.Dato("Respaldo", "N.º {{id}}"),
                        new PlantillaAviso.Dato("Origen", "{{origen}}"),
                        new PlantillaAviso.Dato("Error", "{{error}}")),
                "revise la causa en el detalle del respaldo y, cuando la corrija, use «Respaldar ahora» en el portal.",
                "Ver el respaldo",
                Map.of("dia", FormatoFechas.dia(momento),
                        "momento", FormatoFechas.momento(momento),
                        "id", String.valueOf(respaldo.getId()),
                        "origen", textoDeOrigen(respaldo.getOrigen()),
                        "error", sinRutas(respaldo.getMensajeError()),
                        "enlace", enlaceDe(respaldo.getId())));
    }

    MensajeCorreo mensajeDeVerificacion(Respaldo respaldo) {
        Instant verificado = respaldo.getVerificadoEn() != null ? respaldo.getVerificadoEn() : reloj.instant();
        return PlantillaAviso.crear(
                "TIPI 3.0: la verificación del respaldo del {{dia}} falló",
                "La verificación del respaldo del {{dia}} falló",
                "La verificación de integridad del respaldo N.º {{id}} falló: no use esa copia para restaurar.",
                List.of(new PlantillaAviso.Dato("Respaldo generado", "{{momento}}"),
                        new PlantillaAviso.Dato("Verificado", "{{verificado}}"),
                        new PlantillaAviso.Dato("Respaldo", "N.º {{id}}"),
                        new PlantillaAviso.Dato("Origen", "{{origen}}"),
                        new PlantillaAviso.Dato("Motivo", "{{error}}")),
                "genere un respaldo nuevo con «Respaldar ahora» y revise el disco del servidor.",
                "Ver el respaldo",
                Map.of("dia", FormatoFechas.dia(respaldo.getInicio()),
                        "momento", FormatoFechas.momento(respaldo.getInicio()),
                        "verificado", FormatoFechas.momento(verificado),
                        "id", String.valueOf(respaldo.getId()),
                        "origen", textoDeOrigen(respaldo.getOrigen()),
                        "error", sinRutas(respaldo.getVerificacionMensaje()),
                        "enlace", enlaceDe(respaldo.getId())));
    }

    MensajeCorreo mensajeSinRespaldo(Respaldo ultimo, Instant ahora) {
        return PlantillaAviso.crear(
                "TIPI 3.0: no hay un respaldo completado en las últimas " + HORAS_MAXIMAS_SIN_RESPALDO + " horas",
                "No hay un respaldo completado en las últimas " + HORAS_MAXIMAS_SIN_RESPALDO + " horas",
                "Los respaldos están activados, pero el sistema no completó ninguno en las últimas "
                        + HORAS_MAXIMAS_SIN_RESPALDO + " horas.",
                List.of(new PlantillaAviso.Dato("Último respaldo completado", "{{ultimo}}"),
                        new PlantillaAviso.Dato("Revisión", "{{momento}}")),
                "revise en el portal el historial y los fallos recientes, y use «Respaldar ahora».",
                "Ver los respaldos",
                Map.of("ultimo", ultimo == null ? "Ninguno todavía"
                                : FormatoFechas.momento(ultimo.getInicio()) + ", N.º " + ultimo.getId(),
                        "momento", FormatoFechas.momento(ahora),
                        "enlace", frontendBaseUrl + RUTA_RESPALDOS));
    }

    static String sinRutas(String texto) {
        if (texto == null || texto.isBlank()) {
            return SIN_MOTIVO;
        }
        return RUTA.matcher(texto).replaceAll("[ruta del servidor]");
    }

    private static String textoDeOrigen(OrigenRespaldo origen) {
        return origen == OrigenRespaldo.MANUAL ? "Manual, desde el portal" : "Programado";
    }

    private String enlaceDe(Long id) {
        return frontendBaseUrl + RUTA_RESPALDOS + "/" + id;
    }
}
