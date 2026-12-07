package ec.edu.ups.tipi.correo;

import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.common.PaginaResponse;
import ec.edu.ups.tipi.correo.dto.AvisoCorreoResponse;
import ec.edu.ups.tipi.correo.dto.EstadoCorreoResponse;
import ec.edu.ups.tipi.correo.dto.PruebaCorreoResponse;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.usuarios.Usuario;
import ec.edu.ups.tipi.usuarios.UsuarioRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Slf4j
@Service
public class CorreoService {

    public static final String ACCION_PRUEBA_ENVIADA = "CORREO_PRUEBA_ENVIADA";
    public static final String ACCION_PRUEBA_FALLIDA = "CORREO_PRUEBA_FALLIDA";
    public static final int MAXIMO_PRUEBAS = 3;
    public static final Duration VENTANA_PRUEBAS = Duration.ofMinutes(10);
    static final String MENSAJE_LIMITE = "Ya envió " + MAXIMO_PRUEBAS + " correos de prueba en los últimos "
            + VENTANA_PRUEBAS.toMinutes() + " minutos; espere unos minutos antes de enviar otro.";
    private static final String RUTA_RESPALDOS = "/portal/respaldos";

    private final ConfiguracionCorreo configuracion;
    private final DestinatariosAvisos destinatarios;
    private final AvisoCorreoRepository repository;
    private final UsuarioRepository usuarios;
    private final ServicioCorreo servicio;
    private final AuditoriaService auditoria;
    private final String frontendBaseUrl;
    private final Clock reloj;
    private final Object cerrojo = new Object();

    @Autowired
    public CorreoService(ConfiguracionCorreo configuracion, DestinatariosAvisos destinatarios,
                         AvisoCorreoRepository repository, UsuarioRepository usuarios, ServicioCorreo servicio,
                         AuditoriaService auditoria, @Value("${tipi.frontend.base-url}") String frontendBaseUrl) {
        this(configuracion, destinatarios, repository, usuarios, servicio, auditoria, frontendBaseUrl,
                Clock.systemUTC());
    }

    CorreoService(ConfiguracionCorreo configuracion, DestinatariosAvisos destinatarios,
                  AvisoCorreoRepository repository, UsuarioRepository usuarios, ServicioCorreo servicio,
                  AuditoriaService auditoria, String frontendBaseUrl, Clock reloj) {
        this.configuracion = configuracion;
        this.destinatarios = destinatarios;
        this.repository = repository;
        this.usuarios = usuarios;
        this.servicio = servicio;
        this.auditoria = auditoria;
        this.frontendBaseUrl = frontendBaseUrl.endsWith("/")
                ? frontendBaseUrl.substring(0, frontendBaseUrl.length() - 1) : frontendBaseUrl;
        this.reloj = reloj;
    }

    public EstadoCorreoResponse estado(UsuarioPrincipal usuario) {
        DestinatariosAvisos.Resumen resumen = destinatarios.resumen();
        String correoDePrueba = usuarios.findById(usuario.getId()).map(Usuario::getEmail).orElse(null);
        return new EstadoCorreoResponse(
                configuracion.getServidor(),
                configuracion.getPuerto(),
                configuracion.seguridad(),
                configuracion.getRemitente(),
                configuracion.isAutenticacion(),
                Math.max(1, configuracion.getTiempoEsperaMs() / 1000),
                resumen.total(),
                resumen.administradores(),
                resumen.adicionales(),
                resumen.deEjemplo(),
                correoDePrueba,
                MAXIMO_PRUEBAS,
                (int) VENTANA_PRUEBAS.toMinutes(),
                repository.findFirstByTipoNotOrderByFechaDescIdDesc(TipoAviso.PRUEBA).map(this::respuesta).orElse(null),
                repository.findFirstByTipoOrderByFechaDescIdDesc(TipoAviso.PRUEBA).map(this::respuesta).orElse(null));
    }

    public PaginaResponse<AvisoCorreoResponse> listar(int pagina, int tamano) {
        Page<AvisoCorreo> resultado = repository.findAll(PageRequest.of(Math.max(pagina, 0),
                Math.min(Math.max(tamano, 1), 100), Sort.by(Sort.Order.desc("fecha"), Sort.Order.desc("id"))));
        List<Long> ids = resultado.getContent().stream().map(AvisoCorreo::getSolicitadoPor).filter(Objects::nonNull)
                .distinct().toList();
        Map<Long, String> nombres = usuarios.findAllById(ids).stream()
                .collect(Collectors.toMap(Usuario::getId, Usuario::getUsername));
        return PaginaResponse.de(resultado.map(aviso -> AvisoCorreoResponse.de(aviso,
                nombres.get(aviso.getSolicitadoPor()))));
    }

    public PruebaCorreoResponse enviarPrueba(UsuarioPrincipal usuario) {
        Usuario admin = usuarios.findById(usuario.getId())
                .filter(Usuario::isActivo)
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "Su cuenta no está activa."));
        synchronized (cerrojo) {
            Instant ahora = reloj.instant();
            long recientes = repository.countByTipoAndSolicitadoPorAndFechaAfter(TipoAviso.PRUEBA, admin.getId(),
                    ahora.minus(VENTANA_PRUEBAS));
            if (recientes >= MAXIMO_PRUEBAS) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, MENSAJE_LIMITE);
            }
            ResultadoEnvio resultado = servicio.enviar(admin.getEmail(), mensajeDePrueba(admin, ahora));
            boolean enviado = resultado.todosEnviados();
            AvisoCorreo aviso = repository.saveAndFlush(AvisoCorreo.nuevo(TipoAviso.PRUEBA, null,
                    enviado ? EstadoAviso.ENVIADO : EstadoAviso.FALLIDO, 1, resultado.enviados(),
                    enviado ? null : resultado.error(), admin.getId(), ahora));
            String detalle = "servidor=" + configuracion.servidorYPuerto() + ", seguridad=" + configuracion.seguridad()
                    + ", dominioDestino=" + DireccionesCorreo.dominioDe(admin.getEmail())
                    + (enviado ? "" : ", motivo=" + resultado.error());
            auditoria.registrarComo(admin.getId(), admin.getUsername(),
                    enviado ? ACCION_PRUEBA_ENVIADA : ACCION_PRUEBA_FALLIDA, null, null, detalle);
            if (!enviado) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "No se pudo enviar el correo de prueba. "
                        + resultado.error());
            }
            return new PruebaCorreoResponse(aviso.getId(), admin.getEmail(), aviso.getEstado(),
                    configuracion.servidorYPuerto(), configuracion.seguridad(), aviso.getFecha());
        }
    }

    MensajeCorreo mensajeDePrueba(Usuario admin, Instant ahora) {
        return PlantillaAviso.crear(
                "TIPI 3.0: correo de prueba",
                "Correo de prueba de TIPI 3.0",
                "{{usuario}} pidió este correo desde la pantalla de respaldos del portal. Si lo recibe, el sistema "
                        + "puede enviar los avisos por correo.",
                List.of(new PlantillaAviso.Dato("Servidor SMTP", "{{servidor}}"),
                        new PlantillaAviso.Dato("Seguridad", "{{seguridad}}"),
                        new PlantillaAviso.Dato("Remitente", "{{remitente}}"),
                        new PlantillaAviso.Dato("Enviado", "{{momento}}")),
                "no necesita hacer nada. Si este correo llegó a la carpeta de correo no deseado, revise los registros SPF, DKIM y "
                        + "DMARC del dominio del remitente.",
                "Abrir los respaldos en el portal",
                Map.of("usuario", admin.getUsername(),
                        "servidor", configuracion.servidorYPuerto(),
                        "seguridad", textoDeSeguridad(configuracion.seguridad()),
                        "remitente", configuracion.getRemitente(),
                        "momento", FormatoFechas.momento(ahora),
                        "enlace", frontendBaseUrl + RUTA_RESPALDOS));
    }

    static String textoDeSeguridad(ModoSeguridad seguridad) {
        return switch (seguridad) {
            case STARTTLS -> "STARTTLS obligatorio";
            case TLS -> "TLS directo";
            case NINGUNO -> "sin cifrado";
        };
    }

    private AvisoCorreoResponse respuesta(AvisoCorreo aviso) {
        String solicitadoPor = aviso.getSolicitadoPor() == null ? null
                : usuarios.findById(aviso.getSolicitadoPor()).map(Usuario::getUsername).orElse(null);
        return AvisoCorreoResponse.de(aviso, solicitadoPor);
    }
}
