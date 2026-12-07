package ec.edu.ups.tipi.respaldos;

import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.common.PaginaResponse;
import ec.edu.ups.tipi.correo.TipoAviso;
import ec.edu.ups.tipi.respaldos.dto.EstadoRespaldosResponse;
import ec.edu.ups.tipi.respaldos.dto.RespaldoResponse;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.usuarios.Usuario;
import ec.edu.ups.tipi.usuarios.UsuarioRepository;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
public class RespaldoService {

    public static final String ENTIDAD = "RESPALDO";
    public static final String ACCION_SOLICITADO = "RESPALDO_SOLICITADO";
    public static final String ACCION_COMPLETADO = "RESPALDO_COMPLETADO";
    public static final String ACCION_FALLIDO = "RESPALDO_FALLIDO";
    public static final String ACCION_ELIMINADO = "RESPALDO_ELIMINADO";
    public static final String ACCION_VERIFICACION_SOLICITADA = "RESPALDO_VERIFICACION_SOLICITADA";
    public static final String ACCION_VERIFICADO = "RESPALDO_VERIFICADO";
    public static final String ACCION_VERIFICACION_FALLIDA = "RESPALDO_VERIFICACION_FALLIDA";
    static final String IDENTIFICADOR_SISTEMA = "sistema";
    static final String MENSAJE_INTERRUMPIDO = "Interrumpido por reinicio";
    private static final int MAXIMO_MENSAJE = 300;
    private static final ZoneId ZONA = ZoneId.of(RespaldoPropiedades.ZONA_HORARIA);

    private final RespaldoRepository repository;
    private final RespaldoPropiedades propiedades;
    private final DirectorioRespaldos directorios;
    private final GeneradorRespaldo generador;
    private final EjecutorPgDump pgDump;
    private final CerrojoRespaldos cerrojos;
    private final AuditoriaService auditoria;
    private final UsuarioRepository usuarios;
    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher eventos;
    private final ExecutorService ejecutor;
    private final AtomicReference<Long> enVerificacion = new AtomicReference<>();

    public RespaldoService(RespaldoRepository repository, RespaldoPropiedades propiedades,
                           DirectorioRespaldos directorios, GeneradorRespaldo generador, EjecutorPgDump pgDump,
                           CerrojoRespaldos cerrojos, AuditoriaService auditoria, UsuarioRepository usuarios,
                           JdbcTemplate jdbc, ApplicationEventPublisher eventos) {
        this.repository = repository;
        this.propiedades = propiedades;
        this.directorios = directorios;
        this.generador = generador;
        this.pgDump = pgDump;
        this.cerrojos = cerrojos;
        this.auditoria = auditoria;
        this.usuarios = usuarios;
        this.jdbc = jdbc;
        this.eventos = eventos;
        this.ejecutor = Executors.newSingleThreadExecutor(tarea -> {
            Thread hilo = new Thread(tarea, "respaldo");
            hilo.setDaemon(true);
            return hilo;
        });
    }

    @PreDestroy
    void detener() {
        ejecutor.shutdown();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void limpiarAlArrancar() {
        Optional<CerrojoRespaldos.Cerrojo> cerrojo;
        try {
            cerrojo = cerrojos.adquirir();
        } catch (SQLException e) {
            log.warn("No se pudo revisar los respaldos interrumpidos al arrancar: {}", e.getMessage());
            return;
        }
        if (cerrojo.isEmpty()) {
            log.info("Otra instancia tiene un respaldo en curso; no se revisan restos de respaldos anteriores.");
            return;
        }
        try (CerrojoRespaldos.Cerrojo tomado = cerrojo.get()) {
            limpiarRestos();
        } catch (RuntimeException e) {
            log.warn("No se pudo completar la revisión de respaldos interrumpidos: {}", e.getMessage());
        }
    }

    public EstadoRespaldosResponse estado() {
        byte[] clave = claveValida();
        String huella = clave == null ? null : ClaveRespaldo.huellaHex(clave);
        if (clave != null) {
            Arrays.fill(clave, (byte) 0);
        }
        ZonedDateTime proxima = propiedades.habilitado()
                ? CronExpression.parse(propiedades.cron()).next(ZonedDateTime.now(ZONA))
                : null;
        Optional<Respaldo> enCurso = repository.findFirstByEstadoOrderByInicioDescIdDesc(EstadoRespaldo.EN_CURSO);
        Optional<Respaldo> verificando = Optional.ofNullable(enVerificacion.get()).flatMap(repository::findById);
        return new EstadoRespaldosResponse(
                propiedades.habilitado(),
                huella != null,
                huella,
                propiedades.cron(),
                ZONA.getId(),
                proxima == null ? null : proxima.toOffsetDateTime(),
                propiedades.retencionDias(),
                PoliticaRetencion.COMPLETADOS_PROTEGIDOS,
                enCurso.isPresent(),
                enCurso.map(this::respuesta).orElse(null),
                verificando.isPresent(),
                verificando.map(this::respuesta).orElse(null),
                repository.findFirstByEstadoOrderByInicioDescIdDesc(EstadoRespaldo.COMPLETADO)
                        .map(this::respuesta).orElse(null),
                repository.findFirstByEstadoOrderByInicioDescIdDesc(EstadoRespaldo.FALLIDO)
                        .map(this::respuesta).orElse(null));
    }

    public PaginaResponse<RespaldoResponse> listar(int pagina, int tamano) {
        Page<Respaldo> resultado = repository.findAll(PageRequest.of(Math.max(pagina, 0),
                Math.min(Math.max(tamano, 1), 100),
                Sort.by(Sort.Order.desc("inicio"), Sort.Order.desc("id"))));
        List<Long> ids = resultado.getContent().stream().map(Respaldo::getUsuarioId).filter(Objects::nonNull)
                .distinct().toList();
        Map<Long, String> nombres = usuarios.findAllById(ids).stream()
                .collect(Collectors.toMap(Usuario::getId, Usuario::getUsername));
        return PaginaResponse.de(resultado.map(r -> RespaldoResponse.de(r, nombres.get(r.getUsuarioId()))));
    }

    public RespaldoResponse obtener(Long id) {
        return repository.findById(id)
                .map(this::respuesta)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "No existe el respaldo " + id + "."));
    }

    public RespaldoResponse solicitar(UsuarioPrincipal usuario) {
        if (!propiedades.habilitado()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Los respaldos están deshabilitados en este servidor (RESPALDO_HABILITADO=false).");
        }
        byte[] clave;
        try {
            clave = ClaveRespaldo.decodificar(propiedades.clave());
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "No se puede generar el respaldo: " + e.getMessage());
        }
        Respaldo respaldo = iniciar(OrigenRespaldo.MANUAL, usuario.getId(), clave)
                .orElseThrow(() -> {
                    Arrays.fill(clave, (byte) 0);
                    return new ApiException(HttpStatus.CONFLICT,
                            "Ya hay un respaldo en curso; espere a que termine antes de solicitar otro.");
                });
        return RespaldoResponse.de(respaldo, usuario.getUsername());
    }

    public Optional<Respaldo> ejecutarProgramado() {
        if (!propiedades.habilitado()) {
            log.debug("Los respaldos programados están deshabilitados.");
            return Optional.empty();
        }
        byte[] clave;
        try {
            clave = ClaveRespaldo.decodificar(propiedades.clave());
        } catch (IllegalArgumentException e) {
            log.error("No se generó el respaldo programado: {}", e.getMessage());
            return Optional.empty();
        }
        Optional<Respaldo> respaldo = iniciar(OrigenRespaldo.PROGRAMADO, null, clave);
        if (respaldo.isEmpty()) {
            Arrays.fill(clave, (byte) 0);
            log.info("Se omitió el respaldo programado porque ya hay otro en curso.");
        }
        return respaldo;
    }

    private Optional<Respaldo> iniciar(OrigenRespaldo origen, Long usuarioId, byte[] clave) {
        Optional<CerrojoRespaldos.Cerrojo> intento;
        try {
            intento = cerrojos.adquirir();
        } catch (SQLException e) {
            log.error("No se pudo tomar el cerrojo de respaldos: {}", e.getMessage());
            Arrays.fill(clave, (byte) 0);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "No se pudo coordinar el respaldo con la base de datos; intente nuevamente.");
        }
        if (intento.isEmpty()) {
            return Optional.empty();
        }
        CerrojoRespaldos.Cerrojo cerrojo = intento.get();
        Long id = null;
        try {
            limpiarRestos();
            Respaldo respaldo = new Respaldo();
            Instant inicio = Instant.now().truncatedTo(ChronoUnit.MICROS);
            respaldo.setNombreArchivo(GeneradorRespaldo.nombrePara(inicio));
            respaldo.setOrigen(origen);
            respaldo.setEstado(EstadoRespaldo.EN_CURSO);
            respaldo.setUsuarioId(usuarioId);
            respaldo.setInicio(inicio);
            respaldo.setHuellaClave(ClaveRespaldo.huellaHex(clave));
            respaldo = repository.saveAndFlush(respaldo);
            id = respaldo.getId();
            if (origen == OrigenRespaldo.MANUAL) {
                auditoria.registrar(ACCION_SOLICITADO, ENTIDAD, id, "Respaldo manual " + respaldo.getNombreArchivo());
            }
            Long identificador = id;
            ejecutor.execute(() -> ejecutar(identificador, clave, cerrojo));
            log.info("Se inició el respaldo {} ({}).", respaldo.getNombreArchivo(), origen);
            return Optional.of(respaldo);
        } catch (RejectedExecutionException e) {
            finalizarConFallo(id, new ErrorRespaldo("No se pudo iniciar la tarea del respaldo en segundo plano."));
            cerrojo.close();
            Arrays.fill(clave, (byte) 0);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "No se pudo iniciar el respaldo en segundo plano; intente nuevamente.");
        } catch (RuntimeException e) {
            cerrojo.close();
            Arrays.fill(clave, (byte) 0);
            throw e;
        }
    }

    void ejecutar(Long id, byte[] clave, CerrojoRespaldos.Cerrojo cerrojo) {
        boolean completado = false;
        try (cerrojo) {
            Respaldo respaldo = repository.findById(id).orElseThrow(() ->
                    new IllegalStateException("No existe la fila del respaldo " + id));
            try {
                ResultadoRespaldo resultado = generador.generar(respaldo.getNombreArchivo(), clave, metadatos());
                completar(respaldo, resultado);
                completado = true;
            } catch (Exception | Error e) {
                log.error("El respaldo {} falló.", respaldo.getNombreArchivo(), e);
                finalizarConFallo(id, e);
                if (e instanceof Error error) {
                    throw error;
                }
            }
            if (completado) {
                verificarTrasRespaldo(id, clave);
                aplicarRetencion();
            }
        } catch (RuntimeException e) {
            log.error("Error inesperado al terminar el respaldo {}: {}", id, e.getMessage(), e);
        } finally {
            Arrays.fill(clave, (byte) 0);
        }
    }

    public RespaldoResponse solicitarVerificacion(Long id, UsuarioPrincipal usuario) {
        Respaldo respaldo = verificable(id);
        byte[] clave;
        try {
            clave = ClaveRespaldo.decodificar(propiedades.clave());
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "No se puede verificar el respaldo: " + e.getMessage());
        }
        String huella = ClaveRespaldo.huellaHex(clave);
        if (!huella.equals(respaldo.getHuellaClave())) {
            Arrays.fill(clave, (byte) 0);
            throw new ApiException(HttpStatus.CONFLICT, "El respaldo " + id + " se cifró con la clave de huella "
                    + respaldo.getHuellaClave() + " y la clave configurada tiene la huella " + huella
                    + "; no se puede verificar con esta clave.");
        }
        Optional<CerrojoRespaldos.Cerrojo> intento;
        try {
            intento = cerrojos.adquirir();
        } catch (SQLException e) {
            Arrays.fill(clave, (byte) 0);
            log.error("No se pudo tomar el cerrojo de respaldos para verificar: {}", e.getMessage());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "No se pudo coordinar la verificación con la base de datos; intente nuevamente.");
        }
        if (intento.isEmpty()) {
            Arrays.fill(clave, (byte) 0);
            throw new ApiException(HttpStatus.CONFLICT,
                    "Ya hay un respaldo o una verificación en curso; espere a que termine.");
        }
        CerrojoRespaldos.Cerrojo cerrojo = intento.get();
        try {
            respaldo = verificable(id);
            if (!enVerificacion.compareAndSet(null, id)) {
                throw new ApiException(HttpStatus.CONFLICT,
                        "Ya hay una verificación en curso; espere a que termine.");
            }
            auditoria.registrar(ACCION_VERIFICACION_SOLICITADA, ENTIDAD, id,
                    "Verificación manual de " + respaldo.getNombreArchivo());
            ejecutor.execute(() -> verificarEnSegundoPlano(id, clave, cerrojo));
            log.info("Se inició la verificación del respaldo {}.", respaldo.getNombreArchivo());
            return respuesta(respaldo);
        } catch (RejectedExecutionException e) {
            enVerificacion.compareAndSet(id, null);
            cerrojo.close();
            Arrays.fill(clave, (byte) 0);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "No se pudo iniciar la verificación en segundo plano; intente nuevamente.");
        } catch (RuntimeException e) {
            enVerificacion.compareAndSet(id, null);
            cerrojo.close();
            Arrays.fill(clave, (byte) 0);
            throw e;
        }
    }

    private Respaldo verificable(Long id) {
        Respaldo respaldo = repository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "No existe el respaldo " + id + "."));
        if (respaldo.getEstado() != EstadoRespaldo.COMPLETADO) {
            throw new ApiException(HttpStatus.CONFLICT, "Solo se verifican respaldos COMPLETADO; el respaldo " + id
                    + " está " + respaldo.getEstado() + ".");
        }
        Path archivo = archivoDe(respaldo);
        if (archivo == null || !Files.isRegularFile(archivo, LinkOption.NOFOLLOW_LINKS)) {
            throw new ApiException(HttpStatus.CONFLICT, "El archivo " + respaldo.getNombreArchivo()
                    + " no está en el directorio de respaldos de este servidor.");
        }
        return respaldo;
    }

    private void verificarTrasRespaldo(Long id, byte[] clave) {
        enVerificacion.set(id);
        try {
            registrarVerificacion(id, clave, false);
        } catch (RuntimeException e) {
            log.error("No se pudo registrar la verificación automática del respaldo {}: {}", id, e.getMessage(), e);
        } finally {
            enVerificacion.compareAndSet(id, null);
        }
    }

    void verificarEnSegundoPlano(Long id, byte[] clave, CerrojoRespaldos.Cerrojo cerrojo) {
        try (cerrojo) {
            registrarVerificacion(id, clave, true);
        } catch (RuntimeException e) {
            log.error("Error inesperado al verificar el respaldo {}: {}", id, e.getMessage(), e);
        } finally {
            Arrays.fill(clave, (byte) 0);
            enVerificacion.compareAndSet(id, null);
        }
    }

    private void registrarVerificacion(Long id, byte[] clave, boolean manual) {
        Respaldo respaldo = repository.findById(id).orElse(null);
        if (respaldo == null || respaldo.getEstado() != EstadoRespaldo.COMPLETADO) {
            log.warn("Se omitió la verificación del respaldo {} porque ya no está COMPLETADO.", id);
            return;
        }
        String falla;
        try {
            falla = comprobarArchivo(respaldo, clave);
        } catch (Exception e) {
            falla = mensajeCorto(e);
        }
        respaldo.setVerificadoEn(Instant.now().truncatedTo(ChronoUnit.MICROS));
        respaldo.setVerificacion(falla == null ? ResultadoVerificacion.CORRECTA : ResultadoVerificacion.FALLIDA);
        respaldo.setVerificacionMensaje(falla);
        repository.saveAndFlush(respaldo);
        if (falla != null) {
            auditoria.registrarComo(null, IDENTIFICADOR_SISTEMA, ACCION_VERIFICACION_FALLIDA, ENTIDAD, id,
                    "nombre=" + respaldo.getNombreArchivo() + ", motivo=" + falla);
            log.error("La verificación del respaldo {} falló: {}", respaldo.getNombreArchivo(), falla);
            avisar(TipoAviso.VERIFICACION_FALLIDA, id);
        } else {
            if (manual) {
                auditoria.registrarComo(null, IDENTIFICADOR_SISTEMA, ACCION_VERIFICADO, ENTIDAD, id,
                        "nombre=" + respaldo.getNombreArchivo() + ", sha256=" + respaldo.getSha256());
            }
            log.info("Respaldo {} verificado: CORRECTA.", respaldo.getNombreArchivo());
        }
    }

    private String comprobarArchivo(Respaldo respaldo, byte[] clave) throws IOException {
        Path archivo = archivoDe(respaldo);
        if (archivo == null || !Files.isRegularFile(archivo, LinkOption.NOFOLLOW_LINKS)) {
            return "El archivo del respaldo no está en el directorio de respaldos.";
        }
        LecturaRespaldo lectura = LecturaRespaldo.verificar(archivo, clave);
        ManifiestoRespaldo manifiesto = lectura.verificacion().manifiesto();
        if (!Objects.equals(lectura.tamanoBytes(), respaldo.getTamanoBytes())
                || !lectura.sha256().equals(respaldo.getSha256())) {
            return "El archivo no coincide con el tamaño o el SHA-256 registrados al generar el respaldo.";
        }
        if (!Objects.equals(manifiesto.versionEsquema(), respaldo.getVersionEsquema())
                || !Objects.equals(manifiesto.cantidadArchivos(), respaldo.getCantidadArchivos())) {
            return "El manifiesto no coincide con la versión de esquema o la cantidad de archivos registradas.";
        }
        return null;
    }

    private Path archivoDe(Respaldo respaldo) {
        return PoliticaRetencion.archivoDentro(directorios.respaldos(), respaldo.getNombreArchivo());
    }

    private MetadatosRespaldo metadatos() {
        String versionPgDump = pgDump.version();
        String versionServidor = jdbc.queryForObject("show server_version", String.class);
        Integer numeroServidor = jdbc.queryForObject("select current_setting('server_version_num')::int", Integer.class);
        EjecutorPgDump.comprobarCompatibilidad(EjecutorPgDump.versionMayor(versionPgDump),
                numeroServidor == null ? 0 : numeroServidor / 10000);
        String versionEsquema = jdbc.query("""
                select version from flyway_schema_history
                where success and version is not null
                order by installed_rank desc
                limit 1
                """, (fila, n) -> fila.getString(1)).stream().findFirst()
                .orElseThrow(() -> new ErrorRespaldo("No se encontró la versión de Flyway en flyway_schema_history."));
        return new MetadatosRespaldo(versionAplicacion(), versionEsquema, versionPgDump, versionServidor);
    }

    private void completar(Respaldo respaldo, ResultadoRespaldo resultado) {
        respaldo.setEstado(EstadoRespaldo.COMPLETADO);
        respaldo.setFin(Instant.now().truncatedTo(ChronoUnit.MICROS));
        respaldo.setTamanoBytes(resultado.tamanoBytes());
        respaldo.setSha256(resultado.sha256());
        respaldo.setVersionEsquema(resultado.manifiesto().versionEsquema());
        respaldo.setCantidadArchivos(resultado.manifiesto().cantidadArchivos());
        repository.saveAndFlush(respaldo);
        auditoria.registrarComo(null, IDENTIFICADOR_SISTEMA, ACCION_COMPLETADO, ENTIDAD, respaldo.getId(),
                "nombre=" + respaldo.getNombreArchivo() + ", tamanoBytes=" + resultado.tamanoBytes()
                        + ", cantidadArchivos=" + resultado.manifiesto().cantidadArchivos()
                        + ", versionEsquema=" + resultado.manifiesto().versionEsquema());
        log.info("Respaldo {} completado: {} bytes, {} archivos.", respaldo.getNombreArchivo(),
                resultado.tamanoBytes(), resultado.manifiesto().cantidadArchivos());
    }

    private void finalizarConFallo(Long id, Throwable causa) {
        if (id == null) {
            return;
        }
        String mensaje = mensajeCorto(causa);
        try {
            repository.findById(id).filter(r -> r.getEstado() == EstadoRespaldo.EN_CURSO).ifPresent(respaldo -> {
                respaldo.setEstado(EstadoRespaldo.FALLIDO);
                respaldo.setFin(Instant.now().truncatedTo(ChronoUnit.MICROS));
                respaldo.setMensajeError(mensaje);
                repository.saveAndFlush(respaldo);
                auditoria.registrarComo(null, IDENTIFICADOR_SISTEMA, ACCION_FALLIDO, ENTIDAD, id, mensaje);
                avisar(TipoAviso.RESPALDO_FALLIDO, id);
            });
        } catch (RuntimeException e) {
            log.error("No se pudo registrar el fallo del respaldo {}: {}", id, e.getMessage());
        }
    }

    private void avisar(TipoAviso tipo, Long id) {
        try {
            eventos.publishEvent(new AvisoDeRespaldo(tipo, id));
        } catch (RuntimeException e) {
            log.error("No se pudo programar el aviso por correo {} del respaldo {}: {}", tipo, id, e.getMessage());
        }
    }

    private void limpiarRestos() {
        for (Respaldo interrumpido : repository.findByEstadoOrderByInicioDescIdDesc(EstadoRespaldo.EN_CURSO)) {
            interrumpido.setEstado(EstadoRespaldo.FALLIDO);
            interrumpido.setFin(Instant.now().truncatedTo(ChronoUnit.MICROS));
            interrumpido.setMensajeError(MENSAJE_INTERRUMPIDO);
            repository.saveAndFlush(interrumpido);
            auditoria.registrarComo(null, IDENTIFICADOR_SISTEMA, ACCION_FALLIDO, ENTIDAD, interrumpido.getId(),
                    MENSAJE_INTERRUMPIDO);
            log.warn("El respaldo {} quedó interrumpido por un reinicio y se marcó como FALLIDO.",
                    interrumpido.getNombreArchivo());
            avisar(TipoAviso.RESPALDO_FALLIDO, interrumpido.getId());
        }
        try {
            int parciales = generador.borrarParciales();
            if (parciales > 0) {
                log.warn("Se borraron {} archivos parciales de respaldos interrumpidos.", parciales);
            }
        } catch (IOException e) {
            log.warn("No se pudieron revisar los archivos parciales de respaldos: {}", e.getMessage());
        }
    }

    private void aplicarRetencion() {
        try {
            List<PoliticaRetencion.Candidato> completados = repository
                    .findByEstadoOrderByInicioDescIdDesc(EstadoRespaldo.COMPLETADO).stream()
                    .map(r -> new PoliticaRetencion.Candidato(r.getId(), r.getNombreArchivo(), r.getInicio()))
                    .toList();
            List<PoliticaRetencion.Candidato> vencidos = PoliticaRetencion.vencidos(completados, Instant.now(),
                    propiedades.retencionDias());
            Map<Long, Respaldo> porId = repository.findAllById(vencidos.stream().map(PoliticaRetencion.Candidato::id)
                    .toList()).stream().collect(Collectors.toMap(Respaldo::getId, Function.identity()));
            for (PoliticaRetencion.Candidato eliminado : PoliticaRetencion.aplicar(directorios.respaldos(), vencidos)) {
                Respaldo respaldo = porId.get(eliminado.id());
                if (respaldo == null) {
                    continue;
                }
                respaldo.setEstado(EstadoRespaldo.ELIMINADO);
                repository.saveAndFlush(respaldo);
                auditoria.registrarComo(null, IDENTIFICADOR_SISTEMA, ACCION_ELIMINADO, ENTIDAD, respaldo.getId(),
                        "Retención de " + propiedades.retencionDias() + " días: " + respaldo.getNombreArchivo());
                log.info("Retención: se eliminó el respaldo {}.", respaldo.getNombreArchivo());
            }
        } catch (RuntimeException e) {
            log.error("No se pudo aplicar la retención de respaldos: {}", e.getMessage(), e);
        }
    }

    String mensajeCorto(Throwable causa) {
        String texto;
        if (causa instanceof ErrorRespaldo || causa instanceof RespaldoInvalidoException) {
            texto = causa.getMessage();
        } else if (causa.getMessage() == null || causa.getMessage().isBlank()) {
            texto = "Error inesperado (" + causa.getClass().getSimpleName() + ").";
        } else {
            texto = causa.getClass().getSimpleName() + ": " + causa.getMessage();
        }
        texto = pgDump.ocultarSecretos(texto)
                .replace(directorios.respaldos().toString(), "RESPALDO_DIR")
                .replace(directorios.archivos().toString(), "APP_STORAGE_DIR")
                .replaceAll("\\s+", " ")
                .strip();
        if (texto.isEmpty()) {
            texto = "Error inesperado.";
        }
        return texto.length() > MAXIMO_MENSAJE ? texto.substring(0, MAXIMO_MENSAJE - 1) + "…" : texto;
    }

    private byte[] claveValida() {
        try {
            return ClaveRespaldo.decodificar(propiedades.clave());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private RespaldoResponse respuesta(Respaldo respaldo) {
        String solicitadoPor = respaldo.getUsuarioId() == null ? null
                : usuarios.findById(respaldo.getUsuarioId()).map(Usuario::getUsername).orElse(null);
        return RespaldoResponse.de(respaldo, solicitadoPor);
    }

    private static String versionAplicacion() {
        String version = RespaldoService.class.getPackage().getImplementationVersion();
        return version == null || version.isBlank() ? "desarrollo" : version;
    }
}
