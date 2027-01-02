package ec.edu.ups.tipi.recursos;

import ec.edu.ups.tipi.apoyo.ClienteApi;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.Respuesta;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ReglasDeRecursosTest {

    private static final int HILOS = 6;
    private static final int RONDAS = 5;
    private static final String AGOTADO = "No quedan unidades disponibles de este recurso.";
    private static final String ASIGNAR = """
            insert into asignaciones_recursos (recurso_id, institucion_id, club_id, cantidad, fecha_entrega,
                registrado_por)
            values (?, ?, ?, ?, fn_hoy_guayaquil() - 3, 1)
            returning id
            """;
    private static final String DEVOLVER = """
            update asignaciones_recursos set fecha_devolucion = fn_hoy_guayaquil(), devolucion_registrada_por = 1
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
    private Long otra;
    private Long club;
    private String admin;

    @BeforeEach
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
        institucion = datos.institucion();
        otra = datos.institucion();
        club = datos.club(institucion, datos.periodo(), datos.docente(institucion, null), 20);
        admin = api.token(datos.usuario("ADMIN", null).usuario(), DatosDePrueba.CLAVE);
    }

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            codigo         | ' '                 | ck_recursos_codigo
            codigo         | 'abc'               | ck_recursos_codigo
            codigo         | repeat('A', 31)     | character varying(30)
            codigo         | null                | codigo
            tipo           | 'DRON'              | ck_recursos_tipo
            nombre         | ' '                 | ck_recursos_textos
            descripcion    | ' '                 | ck_recursos_textos
            ubicacion      | ' '                 | ck_recursos_textos
            ubicacion      | null                | ubicacion
            novedad        | ' '                 | ck_recursos_textos
            cantidad_total | 0                   | ck_recursos_cantidad
            cantidad_total | 10000               | ck_recursos_cantidad
            estado         | 'PERDIDO'           | ck_recursos_estado
            estado         | 'EN_MANTENIMIENTO'  | ck_recursos_novedad
            estado         | 'DE_BAJA'           | ck_recursos_novedad
            registrado_por | null                | registrado_por
            """)
    void laBaseRechazaUnRecursoInvalido(String columna, String valor, String motivo) {
        Map<String, String> valores = new LinkedHashMap<>(Map.of("codigo", "'" + codigo() + "'", "tipo", "'ROBOT'",
                "nombre", "'Robot'", "cantidad_total", "5", "ubicacion", "'Bodega'", "registrado_por", "1"));
        valores.put(columna, valor);
        rechaza("insert into recursos (" + String.join(", ", valores.keySet()) + ") values ("
                + String.join(", ", valores.values()) + ")", motivo);
    }

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            cantidad                  | 0                        | ck_asignaciones_recursos_cantidad
            cantidad                  | -1                       | ck_asignaciones_recursos_cantidad
            cantidad                  | 6                        | supera las unidades disponibles del recurso (5)
            institucion_id            | null                     | institucion_id
            fecha_entrega             | null                     | fecha_entrega
            fecha_entrega             | fn_hoy_guayaquil() + 1   | La fecha de entrega no puede ser futura
            fecha_devolucion          | fn_hoy_guayaquil()       | se registra primero como vigente
            novedad_devolucion        | 'Rueda rota'             | ck_asignaciones_recursos_devolucion
            devolucion_registrada_por | 1                        | ck_asignaciones_recursos_devolucion
            """)
    void laBaseRechazaUnaAsignacionInvalida(String columna, String valor, String motivo) {
        Long recurso = recurso(5);
        Map<String, String> valores = new LinkedHashMap<>(Map.of("recurso_id", recurso.toString(), "institucion_id",
                institucion.toString(), "club_id", club.toString(), "cantidad", "1", "fecha_entrega",
                "fn_hoy_guayaquil()", "registrado_por", "1"));
        valores.put(columna, valor);
        rechaza("insert into asignaciones_recursos (" + String.join(", ", valores.keySet()) + ") values ("
                + String.join(", ", valores.values()) + ")", motivo);
        assertThat(asignadas(recurso)).isZero();
    }

    @Test
    void elCodigoEsUnicoYElClubDebeSerDeLaInstitucion() {
        String codigo = codigo();
        jdbc.update("insert into recursos (codigo, tipo, nombre, cantidad_total, ubicacion, registrado_por) "
                + "values (?, 'ROBOT', 'Robot', 5, 'Bodega', 1)", codigo);
        rechaza("insert into recursos (codigo, tipo, nombre, cantidad_total, ubicacion, registrado_por) values ('"
                + codigo + "', 'SENSOR', 'Otro', 1, 'Aula', 1)", "ux_recursos_codigo");
        assertThatThrownBy(() -> jdbc.queryForObject(ASIGNAR, Long.class, recurso(5), otra, club, 1))
                .hasMessageContaining("fk_asignaciones_recursos_club_institucion");
    }

    @Test
    void laBaseNoDejaAsignarDeMasNiReducirNiDarDeBajaLoAsignado() {
        Long recurso = recurso(5);
        Long asignacion = asignar(recurso, 4);

        assertThatThrownBy(() -> asignar(recurso, 2)).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("La cantidad supera las unidades disponibles del recurso (1)");
        asignar(recurso, 1);
        rechaza("update recursos set cantidad_total = 4 where id = " + recurso,
                "La cantidad total no puede ser menor que las unidades asignadas (5)");
        rechaza("update recursos set estado = 'DE_BAJA', novedad = 'Dañado' where id = " + recurso,
                "No se puede dar de baja un recurso con asignaciones vigentes (2)");
        jdbc.update("update recursos set estado = 'EN_MANTENIMIENTO', novedad = 'En taller' where id = ?", recurso);
        jdbc.update(DEVOLVER, asignacion);
        assertThatThrownBy(() -> asignar(recurso, 1))
                .hasMessageContaining("Solo se asignan recursos en estado operativo");
        jdbc.update("update recursos set cantidad_total = 1, estado = 'OPERATIVO' where id = ?", recurso);
        assertThat(asignadas(recurso)).isEqualTo(1);
    }

    @Test
    void unaAsignacionSoloPasaDeVigenteADevuelta() {
        Long recurso = recurso(5);
        Long asignacion = asignar(recurso, 2);

        for (String cambio : List.of("cantidad = 1", "recurso_id = " + recurso(5), "club_id = null",
                "institucion_id = " + otra + ", club_id = null", "fecha_entrega = fn_hoy_guayaquil()",
                "registrado_por = registrado_por", "fecha_registro = now() - interval '1 day'",
                "fecha_devolucion = fn_hoy_guayaquil(), devolucion_registrada_por = 1, cantidad = 1")) {
            rechaza("update asignaciones_recursos set " + cambio + " where id = " + asignacion,
                    "no se edita; registre su devolución y cree otra");
        }
        rechaza("update asignaciones_recursos set fecha_devolucion = fn_hoy_guayaquil() + 1, "
                + "devolucion_registrada_por = 1 where id = " + asignacion, "La fecha de devolución no puede ser futura");
        for (String incompleta : List.of("fecha_devolucion = fn_hoy_guayaquil()",
                "fecha_devolucion = fn_hoy_guayaquil() - 4, devolucion_registrada_por = 1",
                "fecha_devolucion = fn_hoy_guayaquil(), devolucion_registrada_por = 1, novedad_devolucion = ' '")) {
            rechaza("update asignaciones_recursos set " + incompleta + " where id = " + asignacion,
                    "ck_asignaciones_recursos_devolucion");
        }
        assertThat(jdbc.update(DEVOLVER, asignacion)).isEqualTo(1);
        for (String cambio : List.of("novedad_devolucion = 'Otra'", "cantidad = 1",
                "fecha_devolucion = null, devolucion_registrada_por = null")) {
            rechaza("update asignaciones_recursos set " + cambio + " where id = " + asignacion,
                    "ya fue devuelta y no se modifica");
        }
        assertThat(asignadas(recurso)).isZero();
    }

    @Test
    void losRecursosYLasAsignacionesNoSeBorran() {
        Long recurso = recurso(5);
        Long asignacion = asignar(recurso, 2);

        rechaza("delete from asignaciones_recursos where id = " + asignacion,
                "forman parte del historial del recurso y no se eliminan");
        rechaza("delete from recursos where id = " + recurso, "forman parte del inventario y no se eliminan");
        assertThatThrownBy(() -> jdbc.update("delete from clubes where id = ?", club))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    @DisplayName("GP-RF-30: de varias asignaciones simultáneas de la última unidad solo una se registra")
    void deVariasAsignacionesDeLaUltimaUnidadQuedaUna() throws Exception {
        for (int ronda = 0; ronda < RONDAS; ronda++) {
            Long recurso = recurso(3);
            asignar(recurso, 2);
            List<Respuesta> respuestas = simultaneas(Stream.generate(() -> (Callable<Respuesta>)
                    () -> pedirAsignacion(recurso, 1)).limit(HILOS).toList());

            assertThat(respuestas.stream().filter(r -> r.estado() == 201)).as(resumen(respuestas)).hasSize(1);
            assertThat(respuestas.stream().filter(r -> r.estado() == 409 && r.detalle().equals(AGOTADO)))
                    .as(resumen(respuestas)).hasSize(HILOS - 1);
            assertThat(asignadas(recurso)).isEqualTo(3);
        }
    }

    @Test
    void unaAsignacionYUnaReduccionALaVezNuncaDejanMasAsignadasQueElTotal() throws Exception {
        for (int ronda = 0; ronda < RONDAS * 2; ronda++) {
            String codigo = codigo();
            Long recurso = recurso(codigo, 5);
            List<Respuesta> respuestas = simultaneas(List.of(() -> pedirAsignacion(recurso, 4),
                    () -> api.put("/api/recursos/" + recurso, admin, Map.of("codigo", codigo, "tipo", "ROBOT",
                            "nombre", "Robot", "cantidadTotal", 2, "ubicacion", "Bodega"))));

            int asignacion = respuestas.get(0).estado();
            int reduccion = respuestas.get(1).estado();
            assertThat(List.of(asignacion, reduccion)).as(resumen(respuestas))
                    .isIn(List.of(201, 409), List.of(409, 200));
            assertThat(asignadas(recurso)).isEqualTo(asignacion == 201 ? 4 : 0);
            assertThat(total(recurso)).isEqualTo(asignacion == 201 ? 5 : 2);
        }
    }

    @Test
    void elDisparadorEsperaALaOtraTransaccionYNoPasaDelTotal() throws Exception {
        Long recurso = recurso(5);
        ExecutorService ejecutor = Executors.newSingleThreadExecutor();
        try (Connection otraConexion = jdbc.getDataSource().getConnection()) {
            otraConexion.setAutoCommit(false);
            try {
                try (PreparedStatement alta = otraConexion.prepareStatement(ASIGNAR)) {
                    alta.setLong(1, recurso);
                    alta.setLong(2, institucion);
                    alta.setLong(3, club);
                    alta.setInt(4, 5);
                    alta.executeQuery();
                }
                Future<Long> segunda = ejecutor.submit(() -> asignar(recurso, 1));
                esperarBloqueadaPor(proceso(otraConexion));
                otraConexion.commit();

                assertThatThrownBy(() -> segunda.get(30, TimeUnit.SECONDS))
                        .hasMessageContaining("La cantidad supera las unidades disponibles del recurso (0)");
            } finally {
                otraConexion.rollback();
                otraConexion.setAutoCommit(true);
            }
        } finally {
            ejecutor.shutdownNow();
        }
        assertThat(asignadas(recurso)).isEqualTo(5);
    }

    @Test
    void deVariasAltasConElMismoCodigoYDeVariasDevolucionesSoloUnaSeAplica() throws Exception {
        String codigo = codigo();
        List<Respuesta> altas = simultaneas(Stream.generate(() -> (Callable<Respuesta>) () -> api.post("/api/recursos",
                admin, Map.of("codigo", codigo, "tipo", "ROBOT", "nombre", "Robot", "cantidadTotal", 5,
                        "ubicacion", "Bodega"))).limit(HILOS).toList());
        assertThat(altas.stream().filter(r -> r.estado() == 201)).as(resumen(altas)).hasSize(1);
        assertThat(altas.stream().filter(r -> r.detalle().equals("Ya existe un recurso con ese código.")))
                .as(resumen(altas)).hasSize(HILOS - 1);

        Long asignacion = asignar(recurso(5), 2);
        List<Respuesta> devoluciones = simultaneas(Stream.generate(() -> (Callable<Respuesta>) () -> api.patch(
                "/api/asignaciones-recursos/" + asignacion + "/devolucion", admin, Map.of())).limit(HILOS).toList());
        assertThat(devoluciones.stream().filter(r -> r.estado() == 200)).as(resumen(devoluciones)).hasSize(1);
        assertThat(devoluciones.stream().filter(r -> r.estado() == 409)).hasSize(HILOS - 1);
        assertThat(jdbc.queryForObject("select count(*) from auditoria where accion = 'RECURSO_DEVUELTO' "
                + "and entidad_id = ?", Long.class, asignacion)).isEqualTo(1);
    }

    private Respuesta pedirAsignacion(Long recurso, int cantidad) {
        return api.post("/api/asignaciones-recursos", admin, Map.of("recursoId", recurso, "institucionId",
                institucion, "clubId", club, "cantidad", cantidad));
    }

    private List<Respuesta> simultaneas(List<Callable<Respuesta>> peticiones) throws Exception {
        ExecutorService ejecutor = Executors.newFixedThreadPool(peticiones.size());
        CyclicBarrier barrera = new CyclicBarrier(peticiones.size());
        try {
            List<Future<Respuesta>> futuros = new ArrayList<>();
            for (Callable<Respuesta> peticion : peticiones) {
                futuros.add(ejecutor.submit(() -> {
                    barrera.await(30, TimeUnit.SECONDS);
                    return peticion.call();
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

    private void rechaza(String sql, String motivo) {
        assertThatThrownBy(() -> jdbc.update(sql)).as(sql).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(motivo);
    }

    private Long recurso(int cantidad) {
        return recurso(codigo(), cantidad);
    }

    private Long recurso(String codigo, int cantidad) {
        return jdbc.queryForObject("""
                insert into recursos (codigo, tipo, nombre, cantidad_total, ubicacion, registrado_por)
                values (?, 'ROBOT', 'Robot', ?, 'Bodega', 1) returning id
                """, Long.class, codigo, cantidad);
    }

    private Long asignar(Long recurso, int cantidad) {
        return jdbc.queryForObject(ASIGNAR, Long.class, recurso, institucion, club, cantidad);
    }

    private long asignadas(Long recurso) {
        return jdbc.queryForObject("""
                select coalesce(sum(cantidad), 0) from asignaciones_recursos
                where recurso_id = ? and fecha_devolucion is null
                """, Long.class, recurso);
    }

    private int total(Long recurso) {
        return jdbc.queryForObject("select cantidad_total from recursos where id = ?", Integer.class, recurso);
    }

    private static int proceso(Connection conexion) throws SQLException {
        try (Statement sentencia = conexion.createStatement();
             ResultSet resultado = sentencia.executeQuery("select pg_backend_pid()")) {
            resultado.next();
            return resultado.getInt(1);
        }
    }

    private void esperarBloqueadaPor(int proceso) throws InterruptedException {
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
        throw new AssertionError("Ninguna asignación quedó esperando a la otra transacción");
    }

    private static String resumen(List<Respuesta> respuestas) {
        return respuestas.stream().map(r -> r.estado() + " " + r.detalle()).toList().toString();
    }

    private static String codigo() {
        return "B40-" + DatosDePrueba.sufijo().toUpperCase();
    }
}
