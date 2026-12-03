package ec.edu.ups.tipi.respaldos;

import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.respaldos.dto.EstadoRespaldosResponse;
import ec.edu.ups.tipi.respaldos.dto.RespaldoResponse;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.usuarios.UsuarioRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@ActiveProfiles("test")
@SpringBootTest
class RespaldoIntegracionTest {

    private static final String PG_DUMP = PgDumpLocal.buscar();
    private static final byte[] CLAVE = CifradoRespaldoTest.aleatorio(32);

    @Autowired
    private RespaldoService service;

    @Autowired
    private RespaldoRepository repository;

    @Autowired
    private CerrojoRespaldos cerrojos;

    @Autowired
    private DirectorioRespaldos directorios;

    @Autowired
    private UsuarioRepository usuarios;

    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void propiedades(DynamicPropertyRegistry registro) {
        registro.add("tipi.respaldos.habilitado", () -> "true");
        registro.add("tipi.respaldos.clave", () -> Base64.getEncoder().encodeToString(CLAVE));
        registro.add("tipi.respaldos.directorio", () -> "target/respaldos-integracion");
        registro.add("tipi.respaldos.pg-dump", () -> PG_DUMP == null ? "pg_dump" : PG_DUMP);
    }

    @BeforeAll
    static void exigePgDump() {
        assumeTrue(PG_DUMP != null, "pg_dump no está disponible en este equipo; se omite la integración real");
    }

    @AfterEach
    void limpiarSesion() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void generaUnRespaldoCifradoConPgDumpRealContraLaBaseDePruebas() throws Exception {
        UsuarioPrincipal admin = autenticarAdmin();

        RespaldoResponse iniciado = service.solicitar(admin);

        assertThat(iniciado.estado()).isEqualTo(EstadoRespaldo.EN_CURSO);
        assertThat(iniciado.origen()).isEqualTo(OrigenRespaldo.MANUAL);
        assertThat(iniciado.usuarioId()).isEqualTo(admin.getId());
        assertThat(iniciado.huellaClave()).isEqualTo(ClaveRespaldo.huellaHex(CLAVE));
        Respaldo terminado = esperar(iniciado.id());
        assertThat(terminado.getEstado()).as(terminado.getMensajeError()).isEqualTo(EstadoRespaldo.COMPLETADO);

        Path archivo = directorios.respaldos().resolve(terminado.getNombreArchivo());
        assertThat(archivo).isRegularFile();
        assertThat(terminado.getTamanoBytes()).isEqualTo(Files.size(archivo));
        assertThat(terminado.getSha256()).isEqualTo(sha256(archivo));
        try (Stream<Path> contenido = Files.list(directorios.respaldos())) {
            assertThat(contenido.map(ruta -> ruta.getFileName().toString()))
                    .allMatch(nombre -> nombre.endsWith(".tipibak"));
        }
        assertThatThrownBy(() -> new ZipFile(archivo.toFile()).close()).isInstanceOf(ZipException.class);

        AtomicReference<byte[]> firma = new AtomicReference<>();
        VerificacionRespaldo verificacion = LectorRespaldo.leer(archivo, CLAVE, (nombre, contenido) -> {
            if (nombre.equals(LectorRespaldo.ENTRADA_BASE)) {
                firma.set(contenido.readNBytes(5));
            }
        });
        String versionEsquema = jdbc.queryForObject("select version from flyway_schema_history "
                + "where success and version is not null order by installed_rank desc limit 1", String.class);
        assertThat(new String(firma.get(), StandardCharsets.US_ASCII)).isEqualTo("PGDMP");
        assertThat(verificacion.manifiesto().versionEsquema()).isEqualTo(versionEsquema);
        assertThat(terminado.getVersionEsquema()).isEqualTo(versionEsquema);
        assertThat(verificacion.manifiesto().versionPgDump()).contains("pg_dump");
        assertThat(verificacion.archivosVerificados()).isEqualTo(terminado.getCantidadArchivos());

        List<String> acciones = jdbc.queryForList(
                "select accion from auditoria where entidad = 'RESPALDO' and entidad_id = ? order by id",
                String.class, terminado.getId());
        assertThat(acciones).containsExactly(RespaldoService.ACCION_SOLICITADO, RespaldoService.ACCION_COMPLETADO);
        String detalles = String.join(" ", jdbc.queryForList(
                "select coalesce(detalle, '') from auditoria where entidad = 'RESPALDO' and entidad_id = ?",
                String.class, terminado.getId()));
        assertThat(detalles).doesNotContain(Base64.getEncoder().encodeToString(CLAVE));

        Respaldo verificado = esperarVerificacion(terminado.getId(), null);
        assertThat(verificado.getVerificacion()).as(verificado.getVerificacionMensaje())
                .isEqualTo(ResultadoVerificacion.CORRECTA);
        assertThat(verificado.getVerificacionMensaje()).isNull();
        assertThat(verificado.getVerificadoEn()).isAfterOrEqualTo(verificado.getFin());

        EstadoRespaldosResponse estado = service.estado();
        assertThat(estado.habilitado()).isTrue();
        assertThat(estado.claveConfigurada()).isTrue();
        assertThat(estado.proximaEjecucion()).isNotNull();
        assertThat(estado.hayEnCurso()).isFalse();
        assertThat(estado.ultimoCompletado().id()).isEqualTo(terminado.getId());
        assertThat(estado.ultimoCompletado().verificacion()).isEqualTo(ResultadoVerificacion.CORRECTA);

        esperarCerrojoLibre();
        RespaldoResponse solicitada = service.solicitarVerificacion(terminado.getId(), admin);
        assertThat(solicitada.id()).isEqualTo(terminado.getId());
        Respaldo reverificado = esperarVerificacion(terminado.getId(), verificado.getVerificadoEn());
        assertThat(reverificado.getVerificacion()).isEqualTo(ResultadoVerificacion.CORRECTA);
        assertThat(reverificado.getEstado()).isEqualTo(EstadoRespaldo.COMPLETADO);
        assertThat(jdbc.queryForList("select accion from auditoria where entidad = 'RESPALDO' and entidad_id = ? "
                + "order by id", String.class, terminado.getId()))
                .containsExactly(RespaldoService.ACCION_SOLICITADO, RespaldoService.ACCION_COMPLETADO,
                        RespaldoService.ACCION_VERIFICACION_SOLICITADA, RespaldoService.ACCION_VERIFICADO);
        assertThat(jdbc.queryForObject("select usuario_id from auditoria where entidad = 'RESPALDO' and entidad_id = ? "
                + "and accion = ?", Long.class, terminado.getId(), RespaldoService.ACCION_VERIFICACION_SOLICITADA))
                .isEqualTo(admin.getId());

        try (CerrojoRespaldos.Cerrojo cerrojo = cerrojos.adquirir().orElseThrow()) {
            assertThatThrownBy(() -> service.solicitarVerificacion(terminado.getId(), admin))
                    .isInstanceOfSatisfying(ApiException.class,
                            e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        }
    }

    @Test
    void respondeConflictoSiOtroRespaldoTieneElCerrojo() throws Exception {
        UsuarioPrincipal admin = autenticarAdmin();
        long antes = repository.count();

        try (CerrojoRespaldos.Cerrojo cerrojo = cerrojos.adquirir().orElseThrow()) {
            assertThatThrownBy(() -> service.solicitar(admin))
                    .isInstanceOfSatisfying(ApiException.class,
                            e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
            assertThat(service.ejecutarProgramado()).isEmpty();
        }

        assertThat(repository.count()).isEqualTo(antes);
    }

    private UsuarioPrincipal autenticarAdmin() {
        UsuarioPrincipal admin = new UsuarioPrincipal(usuarios.buscarPorIdentificador("admin").orElseThrow());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, admin.getAuthorities()));
        return admin;
    }

    private Respaldo esperar(Long id) throws InterruptedException {
        Instant limite = Instant.now().plus(Duration.ofMinutes(3));
        while (Instant.now().isBefore(limite)) {
            Respaldo respaldo = repository.findById(id).orElseThrow();
            if (respaldo.getEstado() != EstadoRespaldo.EN_CURSO) {
                return respaldo;
            }
            Thread.sleep(250);
        }
        throw new AssertionError("El respaldo " + id + " no terminó a tiempo");
    }

    private Respaldo esperarVerificacion(Long id, Instant anterior) throws InterruptedException {
        Instant limite = Instant.now().plus(Duration.ofMinutes(3));
        while (Instant.now().isBefore(limite)) {
            Respaldo respaldo = repository.findById(id).orElseThrow();
            if (respaldo.getVerificadoEn() != null
                    && (anterior == null || respaldo.getVerificadoEn().isAfter(anterior))) {
                return respaldo;
            }
            Thread.sleep(250);
        }
        throw new AssertionError("La verificación del respaldo " + id + " no terminó a tiempo");
    }

    private void esperarCerrojoLibre() throws Exception {
        Instant limite = Instant.now().plus(Duration.ofMinutes(1));
        while (Instant.now().isBefore(limite)) {
            java.util.Optional<CerrojoRespaldos.Cerrojo> cerrojo = cerrojos.adquirir();
            if (cerrojo.isPresent()) {
                cerrojo.get().close();
                return;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("El cerrojo de respaldos no se liberó a tiempo");
    }

    private static String sha256(Path archivo) throws IOException {
        try {
            MessageDigest resumen = MessageDigest.getInstance("SHA-256");
            try (InputStream entrada = new DigestInputStream(Files.newInputStream(archivo), resumen)) {
                entrada.transferTo(OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(resumen.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
