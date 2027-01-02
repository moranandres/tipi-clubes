package ec.edu.ups.tipi.instituciones;

import ec.edu.ups.tipi.apoyo.ClienteApi;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.Respuesta;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ReglasDeDocumentosDeAdhesionTest {

    private static final int HILOS = 6;
    private static final int RONDAS = 5;
    private static final String REPETIDO =
            "Este archivo ya está registrado como documento de respaldo de la institución («Convenio simultáneo»).";
    private static final String REPETIDO_A_LA_VEZ =
            "Otra persona registró al mismo tiempo este archivo como documento de respaldo de la institución.";
    private static final String ALTA = """
            insert into institucion_documentos_adhesion (institucion_id, tipo, referencia, fecha_documento,
                archivo_ruta, archivo_nombre, archivo_tipo, archivo_tamano, archivo_hash, registrado_por)
            values (?, 'CONVENIO', 'Convenio ficticio', current_date - 1, 'adhesiones/prueba.pdf', 'convenio.pdf',
                'application/pdf', 10, ?, 1)
            returning id
            """;
    private static final String RETIRO = """
            update institucion_documentos_adhesion set motivo_retiro = 'Equivocado', retirado_por = 1,
                fecha_retiro = now(), archivo_ruta = null
            where id = ?
            """;

    @LocalServerPort
    private int puerto;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder codificador;

    @Value("${tipi.storage.directorio}")
    private String directorio;

    private DatosDePrueba datos;
    private ClienteApi api;
    private Long institucion;
    private String admin;

    @BeforeEach
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
        institucion = datos.institucion();
        admin = api.token(datos.usuario("ADMIN", null).usuario(), DatosDePrueba.CLAVE);
    }

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource(delimiter = '|', textBlock = """
            tipo           | 'CONTRATO'                | ck_documentos_adhesion_tipo
            referencia     | '   '                     | ck_documentos_adhesion_textos
            archivo_nombre | ' '                       | ck_documentos_adhesion_textos
            archivo_hash   | 'abc'                     | ck_documentos_adhesion_archivo
            archivo_hash   | repeat('Z', 64)           | ck_documentos_adhesion_archivo
            archivo_tipo   | 'text/plain'              | ck_documentos_adhesion_archivo
            archivo_tamano | 0                         | ck_documentos_adhesion_archivo
            archivo_tamano | 5242881                   | ck_documentos_adhesion_archivo
            archivo_ruta   | null                      | ck_documentos_adhesion_retiro
            archivo_ruta   | ' '                       | ck_documentos_adhesion_retiro
            motivo_retiro  | 'Sin retiro'              | ck_documentos_adhesion_retiro
            retirado_por   | 1                         | ck_documentos_adhesion_retiro
            referencia     | repeat('a', 151)          | character varying(150)
            referencia     | null                      | referencia
            fecha_documento| null                      | fecha_documento
            fecha_documento| fn_hoy_guayaquil() + 1    | La fecha del documento no puede ser futura
            fecha_retiro   | now()                     | Todo documento de respaldo se registra primero como vigente
            """, quoteCharacter = '`')
    void laBaseRechazaPorSqlDirectoLoMismoQueElServicio(String columna, String valor, String motivo) {
        Map<String, String> valores = new LinkedHashMap<>(Map.of("institucion_id", institucion.toString(),
                "tipo", "'CONVENIO'", "referencia", "'Convenio ficticio'", "fecha_documento", "current_date - 1",
                "archivo_ruta", "'adhesiones/prueba.pdf'", "archivo_nombre", "'convenio.pdf'",
                "archivo_tipo", "'application/pdf'", "archivo_tamano", "10",
                "archivo_hash", "'" + huella() + "'", "registrado_por", "1"));
        valores.put(columna, valor);
        String alta = "insert into institucion_documentos_adhesion (" + String.join(", ", valores.keySet())
                + ") values (" + String.join(", ", valores.values()) + ")";

        assertThatThrownBy(() -> jdbc.update(alta)).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(motivo);
        assertThat(documentos()).isZero();
    }

    @Test
    void unDocumentoRegistradoNoSeEditaNiSeBorra() {
        Long otra = datos.institucion();
        Long id = jdbc.queryForObject(ALTA, Long.class, institucion, huella());

        for (String cambio : List.of("tipo = 'ACTA'", "referencia = 'Otra'", "fecha_documento = current_date - 5",
                "archivo_nombre = 'otro.pdf'", "archivo_tipo = 'image/png'", "archivo_tamano = 11",
                "archivo_hash = '" + huella() + "'", "archivo_ruta = 'adhesiones/otra.pdf'",
                "fecha_registro = now() - interval '1 day'", "registrado_por = registrado_por",
                "institucion_id = " + otra)) {
            assertThatThrownBy(() -> jdbc.update("update institucion_documentos_adhesion set " + cambio
                    + " where id = ?", id)).as(cambio)
                    .hasMessageContaining("no se edita; retírelo y cargue otro");
        }
        assertThatThrownBy(() -> jdbc.update("""
                update institucion_documentos_adhesion set motivo_retiro = 'Equivocado', retirado_por = 1,
                    fecha_retiro = now(), archivo_ruta = null, referencia = 'Otra'
                where id = ?
                """, id)).hasMessageContaining("no se edita; retírelo y cargue otro");
        assertThatThrownBy(() -> jdbc.update("delete from institucion_documentos_adhesion where id = ?", id))
                .hasMessageContaining("forman parte del historial de la institución y no se eliminan");
        assertThatThrownBy(() -> jdbc.update("delete from instituciones where id = ?", institucion))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void elRetiroEsCompletoYUnSoloRetiroPorDocumento() {
        Long id = jdbc.queryForObject(ALTA, Long.class, institucion, huella());

        for (String incompleto : List.of("fecha_retiro = now(), retirado_por = 1, archivo_ruta = null",
                "fecha_retiro = now(), retirado_por = 1, motivo_retiro = '  ', archivo_ruta = null",
                "fecha_retiro = now(), motivo_retiro = 'Equivocado', archivo_ruta = null",
                "fecha_retiro = now(), retirado_por = 1, motivo_retiro = 'Equivocado'")) {
            assertThatThrownBy(() -> jdbc.update("update institucion_documentos_adhesion set " + incompleto
                    + " where id = ?", id)).as(incompleto).hasMessageContaining("ck_documentos_adhesion_retiro");
        }
        assertThat(jdbc.update(RETIRO, id)).isEqualTo(1);
        assertThatThrownBy(() -> jdbc.update(RETIRO, id)).hasMessageContaining("ya fue retirado y no se modifica");
        assertThatThrownBy(() -> jdbc.update("""
                update institucion_documentos_adhesion set motivo_retiro = null, retirado_por = null,
                    fecha_retiro = null, archivo_ruta = 'adhesiones/prueba.pdf'
                where id = ?
                """, id)).hasMessageContaining("ya fue retirado y no se modifica");
    }

    @Test
    void laHuellaSeRepiteSoloDespuesDelRetiroOEnOtraInstitucion() {
        String huella = huella();
        Long id = jdbc.queryForObject(ALTA, Long.class, institucion, huella);

        assertThatThrownBy(() -> jdbc.queryForObject(ALTA, Long.class, institucion, huella))
                .hasMessageContaining("ux_documentos_adhesion_archivo_vigente");
        assertThat(jdbc.queryForObject(ALTA, Long.class, datos.institucion(), huella)).isNotNull();
        jdbc.update(RETIRO, id);
        assertThat(jdbc.queryForObject(ALTA, Long.class, institucion, huella)).isNotEqualTo(id);
        assertThat(documentos()).isEqualTo(2);
    }

    @Test
    @DisplayName("GP-RF-09: de varias cargas simultáneas del mismo archivo queda un documento y ningún archivo huérfano")
    void deVariasCargasSimultaneasQuedaUnSoloDocumento() throws Exception {
        for (int ronda = 0; ronda < RONDAS; ronda++) {
            institucion = datos.institucion();
            byte[] contenido = pdf();
            Set<Path> antes = archivos();
            List<Respuesta> respuestas = simultaneas(() -> cargar(contenido));
            String resumen = respuestas.stream().map(r -> r.estado() + " " + r.detalle()).toList().toString();

            assertThat(respuestas.stream().filter(r -> r.estado() == 201)).as(resumen).hasSize(1);
            assertThat(respuestas.stream().filter(r -> r.estado() == 409)
                    .filter(r -> Set.of(REPETIDO, REPETIDO_A_LA_VEZ).contains(r.detalle())))
                    .as(resumen).hasSize(HILOS - 1);
            assertThat(documentos()).isEqualTo(1);
            Set<Path> nuevos = archivos();
            nuevos.removeAll(antes);
            assertThat(nuevos).containsExactly(datos.almacenamiento().resolve(jdbc.queryForObject(
                    "select archivo_ruta from institucion_documentos_adhesion where institucion_id = ?",
                    String.class, institucion)).normalize());
            assertThat(auditadas("INSTITUCION_DOCUMENTO_CARGADO")).isEqualTo(1);
        }
    }

    @Test
    void elIndiceUnicoRechazaConSuMensajeLaCargaQueNoVioLaOtraSinConfirmar() throws Exception {
        byte[] contenido = pdf();
        Set<Path> antes = archivos();
        ExecutorService ejecutor = Executors.newSingleThreadExecutor();
        try (Connection otra = jdbc.getDataSource().getConnection()) {
            otra.setAutoCommit(false);
            try {
                try (PreparedStatement alta = otra.prepareStatement(ALTA)) {
                    alta.setLong(1, institucion);
                    alta.setString(2, DatosDePrueba.sha256Hex(contenido));
                    alta.executeQuery();
                }
                Future<Respuesta> carga = ejecutor.submit(() -> cargar(contenido));
                esperarPeticionBloqueadaPor(proceso(otra));
                otra.commit();

                Respuesta respuesta = carga.get(30, TimeUnit.SECONDS);
                assertThat(respuesta.estado()).isEqualTo(409);
                assertThat(respuesta.detalle()).isEqualTo(REPETIDO_A_LA_VEZ);
            } finally {
                otra.rollback();
                otra.setAutoCommit(true);
            }
        } finally {
            ejecutor.shutdownNow();
        }
        assertThat(documentos()).isEqualTo(1);
        assertThat(archivos()).isEqualTo(antes);
        assertThat(auditadas("INSTITUCION_DOCUMENTO_CARGADO")).isZero();
    }

    @Test
    void deVariosRetirosSimultaneosSoloUnoSeAplica() throws Exception {
        long id = cargar(pdf()).json().get("id").asLong();
        String ruta = "/api/instituciones/" + institucion + "/documentos-adhesion/" + id + "/retiro";

        List<Respuesta> respuestas = simultaneas(() -> api.post(ruta, admin, Map.of("motivo", "Equivocado")));

        assertThat(respuestas.stream().filter(r -> r.estado() == 200)).hasSize(1);
        assertThat(respuestas.stream().filter(r -> r.estado() == 409))
                .hasSize(HILOS - 1).allMatch(r -> r.detalle().equals("El documento ya fue retirado."));
        assertThat(auditadas("INSTITUCION_DOCUMENTO_RETIRADO")).isEqualTo(1);
    }

    private Respuesta cargar(byte[] contenido) {
        return api.multipart("/api/instituciones/" + institucion + "/documentos-adhesion", admin,
                Map.of("tipo", "CONVENIO", "referencia", "Convenio simultáneo", "fechaDocumento",
                        LocalDate.now(ZoneId.of("America/Guayaquil")).toString()),
                "convenio.pdf", "application/pdf", contenido);
    }

    private List<Respuesta> simultaneas(Supplier<Respuesta> peticion) throws Exception {
        ExecutorService ejecutor = Executors.newFixedThreadPool(HILOS);
        CyclicBarrier barrera = new CyclicBarrier(HILOS);
        try {
            List<Future<Respuesta>> futuros = new ArrayList<>();
            for (int i = 0; i < HILOS; i++) {
                futuros.add(ejecutor.submit(() -> {
                    barrera.await(30, TimeUnit.SECONDS);
                    return peticion.get();
                }));
            }
            List<Respuesta> respuestas = new ArrayList<>();
            for (Future<Respuesta> futuro : futuros) {
                respuestas.add(futuro.get(60, TimeUnit.SECONDS));
            }
            return respuestas;
        } finally {
            ejecutor.shutdownNow();
        }
    }

    private Set<Path> archivos() throws IOException {
        Path carpeta = datos.almacenamiento().resolve("adhesiones");
        if (!Files.isDirectory(carpeta)) {
            return new HashSet<>();
        }
        try (Stream<Path> rutas = Files.walk(carpeta)) {
            return rutas.filter(Files::isRegularFile).map(Path::normalize).collect(Collectors.toSet());
        }
    }

    private long documentos() {
        return jdbc.queryForObject("select count(*) from institucion_documentos_adhesion where institucion_id = ?",
                Long.class, institucion);
    }

    private long auditadas(String accion) {
        return jdbc.queryForObject("select count(*) from auditoria where accion = ? and entidad_id = ?", Long.class,
                accion, institucion);
    }

    private static int proceso(Connection conexion) throws SQLException {
        try (Statement sentencia = conexion.createStatement();
             ResultSet resultado = sentencia.executeQuery("select pg_backend_pid()")) {
            resultado.next();
            return resultado.getInt(1);
        }
    }

    private void esperarPeticionBloqueadaPor(int proceso) throws InterruptedException {
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (System.nanoTime() < limite) {
            Long bloqueadas = jdbc.queryForObject("""
                    select count(*) from pg_stat_activity
                    where wait_event_type = 'Lock' and ? = any(pg_blocking_pids(pid))
                    """, Long.class, proceso);
            if (bloqueadas == 1) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("Ninguna carga quedó esperando a la otra transacción");
    }

    private static String huella() {
        return DatosDePrueba.sha256Hex(DatosDePrueba.sufijo().getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] pdf() {
        try (PDDocument documento = new PDDocument(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            documento.addPage(new PDPage());
            documento.getDocumentInformation().setTitle("Documento ficticio " + DatosDePrueba.sufijo());
            documento.save(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
