package ec.edu.ups.tipi.instituciones;

import ec.edu.ups.tipi.apoyo.ClienteApi;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.Respuesta;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.hikari.maximum-pool-size=25")
class RegistroSimultaneoDeInstitucionTest {

    private static final String CODIGO_DE_LA_FICHA = "09H99822";
    private static final String NOMBRE = "Unidad Educativa de Ensayo CP 006-2-2 ";
    private static final String RECHAZO_DE_LA_RESTRICCION =
            "La operación viola una restricción de integridad de datos (por ejemplo, un valor duplicado).";
    private static final int RONDAS = 20;
    private static final int HILOS = 8;
    private static final Duration TOPE_DE_ESPERA = Duration.ofSeconds(20);
    private static final SecureRandom AZAR = new SecureRandom();

    @LocalServerPort
    private int puerto;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder codificador;

    @Value("${tipi.storage.directorio}")
    private String directorio;

    private ClienteApi api;
    private String token;

    @BeforeEach
    void preparar() {
        DatosDePrueba datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
        token = api.token(datos.usuario("ADMIN", null).usuario(), DatosDePrueba.CLAVE);
        borrarInstituciones();
        liberarCodigoDeLaFicha();
    }

    @AfterEach
    void borrarInstituciones() {
        jdbc.update("delete from instituciones where nombre like ?", NOMBRE + "%");
    }

    @Test
    @DisplayName("CU-006-EE-2-PP-2: de varias altas simultáneas con el mismo código AMIE queda una sola institución")
    void deVariasAltasSimultaneasConElMismoCodigoQuedaUnaSolaInstitucion() throws Exception {
        comprobarRonda(CODIGO_DE_LA_FICHA, 2);
        for (int ronda = 1; ronda <= RONDAS; ronda++) {
            comprobarRonda(codigoLibre(), HILOS);
        }
    }

    @Test
    @DisplayName("CU-006-EE-2-PP-2: la restricción única rechaza con 409 el alta que no vio el código sin confirmar")
    void laRestriccionUnicaRechazaElAltaQueNoVioElCodigoSinConfirmar() throws Exception {
        String codigo = codigoLibre();
        long marca = ultimaAuditoria();
        ExecutorService ejecutor = Executors.newSingleThreadExecutor();
        try (Connection otra = jdbc.getDataSource().getConnection()) {
            otra.setAutoCommit(false);
            try {
                insertarSinConfirmar(otra, codigo);
                Future<Respuesta> alta = ejecutor.submit(() -> registrar(codigo, "B"));
                esperarPeticionBloqueadaPor(proceso(otra));
                assertFalse(alta.isDone(), "El alta respondió antes de confirmarse la otra transacción");
                otra.commit();

                Respuesta respuesta = alta.get(30, TimeUnit.SECONDS);
                assertEquals(409, respuesta.estado(), respuesta::texto);
                assertEquals(RECHAZO_DE_LA_RESTRICCION, respuesta.detalle());
            } finally {
                otra.rollback();
                otra.setAutoCommit(true);
            }
        } finally {
            ejecutor.shutdownNow();
        }
        assertEquals(List.of(NOMBRE + "A"), jdbc.queryForList(
                "select nombre from instituciones where codigo_amie = ?", String.class, codigo));
        assertEquals(0, creacionesAuditadas(codigo, marca), "El alta rechazada quedó en la auditoría");
    }

    private void comprobarRonda(String codigo, int hilos) throws Exception {
        long marca = ultimaAuditoria();
        List<Respuesta> respuestas = simultaneas(hilos, i -> registrar(codigo, String.valueOf((char) ('A' + i))));
        String resumen = codigo + ": " + respuestas.stream().map(r -> r.estado() + " " + r.detalle()).toList();

        assertTrue(respuestas.stream().noneMatch(r -> r.estado() >= 500), () -> "Respuesta 5xx. " + resumen);
        assertEquals(1, respuestas.stream().filter(r -> r.estado() == 201).count(), resumen);
        assertEquals(hilos - 1, respuestas.stream().filter(r -> rechazoEsperado(r, codigo)).count(), resumen);

        Respuesta creada = respuestas.stream().filter(r -> r.estado() == 201).findFirst().orElseThrow();
        Long id = creada.json().get("id").asLong();
        assertEquals(List.of(id), jdbc.queryForList(
                "select id from instituciones where codigo_amie = ?", Long.class, codigo), resumen);
        assertEquals(1, creacionesAuditadas(codigo, marca), resumen);
        assertEquals(1, jdbc.queryForObject("""
                select count(*) from auditoria
                where accion = 'INSTITUCION_CREADA' and entidad = 'INSTITUCION' and entidad_id = ?
                """, Long.class, id), resumen);
    }

    private boolean rechazoEsperado(Respuesta respuesta, String codigo) {
        return respuesta.estado() == 409
                && (respuesta.detalle().equals("Ya existe una institución con el código AMIE " + codigo + ".")
                || respuesta.detalle().equals(RECHAZO_DE_LA_RESTRICCION));
    }

    private Respuesta registrar(String codigo, String peticion) {
        return api.post("/api/instituciones", token, Map.of("codigoAmie", codigo, "nombre", NOMBRE + peticion,
                "provincia", "Guayas", "canton", "Guayaquil"));
    }

    private void insertarSinConfirmar(Connection conexion, String codigo) throws SQLException {
        try (PreparedStatement alta = conexion.prepareStatement("""
                insert into instituciones (codigo_amie, nombre, provincia, canton)
                values (?, ?, 'Guayas', 'Guayaquil')
                """)) {
            alta.setString(1, codigo);
            alta.setString(2, NOMBRE + "A");
            alta.executeUpdate();
        }
    }

    private int proceso(Connection conexion) throws SQLException {
        try (Statement sentencia = conexion.createStatement();
             ResultSet resultado = sentencia.executeQuery("select pg_backend_pid()")) {
            resultado.next();
            return resultado.getInt(1);
        }
    }

    private void esperarPeticionBloqueadaPor(int proceso) throws InterruptedException {
        long limite = System.nanoTime() + TOPE_DE_ESPERA.toNanos();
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
        throw new AssertionError("Ninguna petición quedó esperando el bloqueo en " + TOPE_DE_ESPERA.toSeconds() + " s");
    }

    private List<Respuesta> simultaneas(int hilos, IntFunction<Respuesta> peticion) throws Exception {
        ExecutorService ejecutor = Executors.newFixedThreadPool(hilos);
        CyclicBarrier barrera = new CyclicBarrier(hilos);
        try {
            List<Future<Respuesta>> futuros = new ArrayList<>();
            for (int i = 0; i < hilos; i++) {
                int indice = i;
                futuros.add(ejecutor.submit(() -> {
                    barrera.await(30, TimeUnit.SECONDS);
                    return peticion.apply(indice);
                }));
            }
            List<Respuesta> respuestas = new ArrayList<>();
            for (Future<Respuesta> futuro : futuros) {
                respuestas.add(futuro.get(120, TimeUnit.SECONDS));
            }
            return respuestas;
        } finally {
            ejecutor.shutdownNow();
        }
    }

    private void liberarCodigoDeLaFicha() {
        jdbc.update("update instituciones set codigo_amie = ? where codigo_amie = ?", codigoLibre(),
                CODIGO_DE_LA_FICHA);
    }

    private String codigoLibre() {
        for (int intento = 0; intento < 50; intento++) {
            String codigo = String.format("09C%05d", AZAR.nextInt(100_000));
            Long usos = jdbc.queryForObject("select count(*) from instituciones where codigo_amie = ?", Long.class,
                    codigo);
            if (usos == 0) {
                return codigo;
            }
        }
        throw new IllegalStateException("No se encontró un código AMIE libre con el prefijo 09C");
    }

    private long ultimaAuditoria() {
        return jdbc.queryForObject("select coalesce(max(id), 0) from auditoria", Long.class);
    }

    private long creacionesAuditadas(String codigo, long desde) {
        return jdbc.queryForObject("""
                select count(*) from auditoria
                where accion = 'INSTITUCION_CREADA' and id > ? and detalle like ?
                """, Long.class, desde, "AMIE=" + codigo + ",%");
    }
}
