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
import java.util.Objects;

@Slf4j
@Service
public class AvisosCorreo {

    public static final String ENTIDAD = "RESPALDO";
    public static final String ENTIDAD_CERTIFICADO = "CERTIFICADO";
    public static final String ACCION_AVISO_ENVIADO = "CORREO_AVISO_ENVIADO";
    public static final String ACCION_AVISO_FALLIDO = "CORREO_AVISO_FALLIDO";
    public static final String ACCION_AVISO_CERTIFICADO_ENVIADO = "CORREO_AVISO_CERTIFICADO_ENVIADO";
    public static final String ACCION_AVISO_CERTIFICADO_FALLIDO = "CORREO_AVISO_CERTIFICADO_FALLIDO";
    public static final int MAXIMO_AVISOS_POR_TIPO = 5;
    public static final Duration VENTANA_ANTISPAM = Duration.ofHours(24);
    static final String IDENTIFICADOR_SISTEMA = "sistema";
    static final String MOTIVO_SIN_DESTINATARIOS =
            "No hay administradores activos ni direcciones en TIPI_CORREO_AVISOS.";
    static final String MOTIVO_YA_AVISADO = "Este respaldo ya se avisó por correo.";
    static final String MOTIVO_CERTIFICADO_YA_AVISADO = "Este certificado ya se avisó por correo.";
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
        if (tipo.deCertificado()) {
            throw new IllegalArgumentException("Los avisos de certificado se envían con avisarCertificado.");
        }
        return avisar(tipo, Referencia.deRespaldo(respaldoId), mensaje);
    }

    public AvisoCorreo avisarCertificado(TipoAviso tipo, Long certificadoId, MensajeCorreo mensaje) {
        Objects.requireNonNull(certificadoId, "certificadoId");
        if (!tipo.deCertificado()) {
            throw new IllegalArgumentException("El aviso " + tipo + " no es de un certificado.");
        }
        return avisar(tipo, Referencia.deCertificado(certificadoId), mensaje);
    }

    private AvisoCorreo avisar(TipoAviso tipo, Referencia referencia, MensajeCorreo mensaje) {
        synchronized (cerrojo) {
            Instant ahora = reloj.instant();
            List<String> lista = destinatarios.resolver();
            if (lista.isEmpty()) {
                log.warn("Aviso {} sin destinatarios: no hay administradores activos ni TIPI_CORREO_AVISOS.", tipo);
                return guardar(referencia.nuevo(tipo, EstadoAviso.SIN_DESTINATARIOS, 0, 0,
                        MOTIVO_SIN_DESTINATARIOS, ahora));
            }
            if (yaAvisado(tipo, referencia)) {
                log.info("Se omitió el aviso {} del {} {} porque ya se envió.", tipo, referencia.descripcion(),
                        referencia.entidadId());
                return guardar(referencia.nuevo(tipo, EstadoAviso.OMITIDO, lista.size(), 0,
                        referencia.motivoYaAvisado(), ahora));
            }
            if (repository.countByTipoAndEstadoAndFechaAfter(tipo, EstadoAviso.ENVIADO,
                    ahora.minus(VENTANA_ANTISPAM)) >= MAXIMO_AVISOS_POR_TIPO) {
                log.warn("Se omitió el aviso {} por el límite de {} avisos en 24 horas.", tipo, MAXIMO_AVISOS_POR_TIPO);
                return guardar(referencia.nuevo(tipo, EstadoAviso.OMITIDO, lista.size(), 0, MOTIVO_LIMITE, ahora));
            }
            ResultadoEnvio resultado = servicio.enviar(lista, mensaje);
            EstadoAviso estado = resultado.algunoEnviado() ? EstadoAviso.ENVIADO : EstadoAviso.FALLIDO;
            String error = mensajeDeError(resultado);
            AvisoCorreo aviso = guardar(referencia.nuevo(tipo, estado, resultado.destinatarios(),
                    resultado.enviados(), error, ahora));
            auditar(aviso, referencia);
            return aviso;
        }
    }

    private boolean yaAvisado(TipoAviso tipo, Referencia referencia) {
        if (referencia.certificadoId() != null) {
            return repository.existsByTipoAndCertificadoIdAndEstado(tipo, referencia.certificadoId(),
                    EstadoAviso.ENVIADO);
        }
        return referencia.respaldoId() != null && repository.existsByTipoAndRespaldoIdAndEstado(tipo,
                referencia.respaldoId(), EstadoAviso.ENVIADO);
    }

    private AvisoCorreo guardar(AvisoCorreo aviso) {
        try {
            return repository.saveAndFlush(aviso);
        } catch (DataIntegrityViolationException e) {
            log.error("No se pudo registrar el aviso {} (respaldo {}, certificado {}): {}", aviso.getTipo(),
                    aviso.getRespaldoId(), aviso.getCertificadoId(), e.getMostSpecificCause().getMessage());
            return aviso;
        }
    }

    private void auditar(AvisoCorreo aviso, Referencia referencia) {
        String accion = aviso.getEstado() == EstadoAviso.ENVIADO ? referencia.accionEnviado()
                : referencia.accionFallido();
        StringBuilder detalle = new StringBuilder("tipo=").append(aviso.getTipo())
                .append(", destinatarios=").append(aviso.getDestinatarios())
                .append(", enviados=").append(aviso.getEnviados());
        if (aviso.getMensajeError() != null) {
            detalle.append(", motivo=").append(aviso.getMensajeError());
        }
        try {
            auditoria.registrarComo(null, IDENTIFICADOR_SISTEMA, accion, referencia.entidad(),
                    referencia.entidadId(), detalle.toString());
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

    private record Referencia(Long respaldoId, Long certificadoId, String entidad, String descripcion,
                              String accionEnviado, String accionFallido, String motivoYaAvisado) {

        static Referencia deRespaldo(Long respaldoId) {
            return new Referencia(respaldoId, null, ENTIDAD, "respaldo", ACCION_AVISO_ENVIADO, ACCION_AVISO_FALLIDO,
                    MOTIVO_YA_AVISADO);
        }

        static Referencia deCertificado(Long certificadoId) {
            return new Referencia(null, certificadoId, ENTIDAD_CERTIFICADO, "certificado",
                    ACCION_AVISO_CERTIFICADO_ENVIADO, ACCION_AVISO_CERTIFICADO_FALLIDO, MOTIVO_CERTIFICADO_YA_AVISADO);
        }

        Long entidadId() {
            return certificadoId != null ? certificadoId : respaldoId;
        }

        AvisoCorreo nuevo(TipoAviso tipo, EstadoAviso estado, int destinatarios, int enviados, String mensajeError,
                          Instant fecha) {
            return AvisoCorreo.nuevo(tipo, respaldoId, certificadoId, estado, destinatarios, enviados, mensajeError,
                    null, fecha);
        }
    }
}
