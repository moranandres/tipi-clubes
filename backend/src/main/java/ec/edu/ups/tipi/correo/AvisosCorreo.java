package ec.edu.ups.tipi.correo;

import ec.edu.ups.tipi.auditoria.AuditoriaService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Slf4j
@Service
public class AvisosCorreo {

    public static final String ENTIDAD = "RESPALDO";
    public static final String ACCION_AVISO_ENVIADO = "CORREO_AVISO_ENVIADO";
    public static final String ACCION_AVISO_FALLIDO = "CORREO_AVISO_FALLIDO";
    public static final int MAXIMO_AVISOS_POR_TIPO = 5;
    public static final Duration VENTANA_ANTISPAM = Duration.ofHours(24);
    static final String IDENTIFICADOR_SISTEMA = "sistema";
    static final String MOTIVO_SIN_DESTINATARIOS =
            "No hay administradores activos ni direcciones en TIPI_CORREO_AVISOS.";
    static final String MOTIVO_YA_AVISADO = "Este respaldo ya se avisó por correo.";
    static final String MOTIVO_LIMITE = "Ya se enviaron " + MAXIMO_AVISOS_POR_TIPO
            + " avisos de este tipo en las últimas 24 horas.";

    private final AvisoCorreoRepository repository;
    private final ServicioCorreo servicio;
    private final DestinatariosAvisos destinatarios;
    private final AuditoriaService auditoria;
    private final Clock reloj;
    private final Object cerrojo = new Object();

    @Autowired
    public AvisosCorreo(AvisoCorreoRepository repository, ServicioCorreo servicio, DestinatariosAvisos destinatarios,
                        AuditoriaService auditoria) {
        this(repository, servicio, destinatarios, auditoria, Clock.systemUTC());
    }

    public AvisosCorreo(AvisoCorreoRepository repository, ServicioCorreo servicio, DestinatariosAvisos destinatarios,
                        AuditoriaService auditoria, Clock reloj) {
        this.repository = repository;
        this.servicio = servicio;
        this.destinatarios = destinatarios;
        this.auditoria = auditoria;
        this.reloj = reloj;
    }

    public AvisoCorreo avisar(TipoAviso tipo, Long respaldoId, MensajeCorreo mensaje) {
        if (tipo == TipoAviso.PRUEBA) {
            throw new IllegalArgumentException("Los correos de prueba no son avisos.");
        }
        synchronized (cerrojo) {
            Instant ahora = reloj.instant();
            List<String> lista = destinatarios.resolver();
            if (lista.isEmpty()) {
                log.warn("Aviso {} sin destinatarios: no hay administradores activos ni TIPI_CORREO_AVISOS.", tipo);
                return guardar(AvisoCorreo.nuevo(tipo, respaldoId, EstadoAviso.SIN_DESTINATARIOS, 0, 0,
                        MOTIVO_SIN_DESTINATARIOS, null, ahora));
            }
            if (respaldoId != null && repository.existsByTipoAndRespaldoIdAndEstado(tipo, respaldoId,
                    EstadoAviso.ENVIADO)) {
                log.info("Se omitió el aviso {} del respaldo {} porque ya se envió.", tipo, respaldoId);
                return guardar(AvisoCorreo.nuevo(tipo, respaldoId, EstadoAviso.OMITIDO, lista.size(), 0,
                        MOTIVO_YA_AVISADO, null, ahora));
            }
            if (repository.countByTipoAndEstadoAndFechaAfter(tipo, EstadoAviso.ENVIADO,
                    ahora.minus(VENTANA_ANTISPAM)) >= MAXIMO_AVISOS_POR_TIPO) {
                log.warn("Se omitió el aviso {} por el límite de {} avisos en 24 horas.", tipo, MAXIMO_AVISOS_POR_TIPO);
                return guardar(AvisoCorreo.nuevo(tipo, respaldoId, EstadoAviso.OMITIDO, lista.size(), 0,
                        MOTIVO_LIMITE, null, ahora));
            }
            ResultadoEnvio resultado = servicio.enviar(lista, mensaje);
            EstadoAviso estado = resultado.algunoEnviado() ? EstadoAviso.ENVIADO : EstadoAviso.FALLIDO;
            String error = mensajeDeError(resultado);
            AvisoCorreo aviso = guardar(AvisoCorreo.nuevo(tipo, respaldoId, estado, resultado.destinatarios(),
                    resultado.enviados(), error, null, ahora));
            auditar(aviso);
            return aviso;
        }
    }

    private AvisoCorreo guardar(AvisoCorreo aviso) {
        try {
            return repository.saveAndFlush(aviso);
        } catch (DataIntegrityViolationException e) {
            log.error("No se pudo registrar el aviso {} del respaldo {}: {}", aviso.getTipo(), aviso.getRespaldoId(),
                    e.getMostSpecificCause().getMessage());
            return aviso;
        }
    }

    private void auditar(AvisoCorreo aviso) {
        String accion = aviso.getEstado() == EstadoAviso.ENVIADO ? ACCION_AVISO_ENVIADO : ACCION_AVISO_FALLIDO;
        StringBuilder detalle = new StringBuilder("tipo=").append(aviso.getTipo())
                .append(", destinatarios=").append(aviso.getDestinatarios())
                .append(", enviados=").append(aviso.getEnviados());
        if (aviso.getMensajeError() != null) {
            detalle.append(", motivo=").append(aviso.getMensajeError());
        }
        try {
            auditoria.registrarComo(null, IDENTIFICADOR_SISTEMA, accion, ENTIDAD, aviso.getRespaldoId(),
                    detalle.toString());
        } catch (RuntimeException e) {
            log.error("No se pudo auditar el aviso por correo {}: {}", aviso.getId(), e.getMessage());
        }
    }

    static String mensajeDeError(ResultadoEnvio resultado) {
        if (resultado.error() == null) {
            return null;
        }
        if (!resultado.algunoEnviado()) {
            return resultado.error();
        }
        int faltantes = resultado.destinatarios() - resultado.enviados();
        String texto = (faltantes == 1 ? "1 envío falló: " : faltantes + " envíos fallaron: ") + resultado.error();
        return texto.length() > ServicioCorreo.MAXIMO_ERROR
                ? texto.substring(0, ServicioCorreo.MAXIMO_ERROR - 1) + "…" : texto;
    }
}
