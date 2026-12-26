package ec.edu.ups.tipi.asistencias;

import ec.edu.ups.tipi.apoyo.ClienteApi;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.DatosDePrueba.Cuenta;
import ec.edu.ups.tipi.apoyo.Respuesta;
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

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.hikari.maximum-pool-size=25")
class RegistroSimultaneoDeAsistenciaTest {

    private static final int RONDAS = 20;
    private static final Duration TOPE_DE_ESPERA = Duration.ofSeconds(20);
    private static final String FALTA_EL_MOTIVO =
            "Indique el motivo de la corrección: la asistencia de 1 estudiante ya estaba registrada y cambia.";
    private static final String RECHAZO_DE_LA_RESTRICCION = "Otra persona registró al mismo tiempo la asistencia de "
            + "algún estudiante de esta sesión. Recargue la planilla e intente de nuevo.";

    @LocalServerPort
    private int puerto;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder codificador;

    @Value("${tipi.storage.directorio}")
    private String directorio;

    private ClienteApi api;
    private Long institucion;
    private Long club;
    private Long docenteId;
    private Long estudiante;
    private Long inscripcion;
    private List<Cuenta> personas;
    private List<String> tokens;

    @BeforeEach
    void preparar() {
        DatosDePrueba datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
        institucion = datos.institucion();
        Integer periodo = datos.periodo();
        Cuenta docente = datos.usuario("DOCENTE", institucion);
        Cuenta responsable = datos.usuario("RESP_INSTITUCIONAL", institucion);
        docenteId = datos.docente(institucion, docente.id());
        club = datos.club(institucion, periodo, docenteId, 20);
        estudiante = datos.estudianteAutorizado(institucion);
        jdbc.update("update estudiantes set nombres = 'Alondra', apellidos = 'Tigrero Herdoíza' where id = ?",
                estudiante);
        inscripcion = datos.inscripcion(estudiante, club, institucion, periodo);
        personas = List.of(docente, responsable);
        tokens = personas.stream().map(p -> api.token(p.usuario(), DatosDePrueba.CLAVE)).toList();
    }

    @Test
    @DisplayName("CU-020-EE-2-PP-4: con el mismo estado, las dos personas reciben 200 y queda un registro sin correcciones")
    void conElMismoEstadoLasDosRecibenExitoYQuedaUnRegistroSinCorrecciones() throws Exception {
        for (int ronda = 1; ronda <= RONDAS; ronda++) {
            Long actividad = actividadEjecutada("A", ronda);
            List<Respuesta> respuestas = simultaneas(2, i -> registrar(actividad, tokens.get(i), "PRESENTE"));
            String resumen = resumen(ronda, respuestas);

            assertEquals(List.of(200, 200), respuestas.stream().map(Respuesta::estado).toList(), resumen);
            assertEquals(List.of("PRESENTE"), estadosGuardados(actividad), resumen);
            comprobarSinCorrecciones(actividad, resumen);
        }
    }

    @Test
    @DisplayName("CU-020-EE-2-PP-4: con estados distintos y sin motivo, una persona recibe 200 y la otra 400")
    void conEstadosDistintosYSinMotivoUnaRecibeExitoYLaOtraDebeIndicarElMotivo() throws Exception {
        List<String> estados = List.of("PRESENTE", "AUSENTE");
        for (int ronda = 1; ronda <= RONDAS; ronda++) {
            Long actividad = actividadEjecutada("B", ronda);
            List<Respuesta> respuestas = simultaneas(2, i -> registrar(actividad, tokens.get(i), estados.get(i)));
            String resumen = resumen(ronda, respuestas);

            assertEquals(List.of(200, 400), respuestas.stream().map(Respuesta::estado).sorted().toList(), resumen);
            int aceptada = respuestas.get(0).estado() == 200 ? 0 : 1;
            assertEquals(FALTA_EL_MOTIVO, respuestas.get(1 - aceptada).detalle(), resumen);
            assertEquals(List.of(estados.get(aceptada)), estadosGuardados(actividad), resumen);
            assertEquals(List.of(personas.get(aceptada).id()), jdbc.queryForList(
                    "select registrado_por from asistencias where actividad_id = ?", Long.class, actividad), resumen);
            comprobarSinCorrecciones(actividad, resumen);
        }
    }

    @Test
    @DisplayName("CU-020-EE-2-PP-4: la restricción única rechaza con 409 el registro que no vio el de otra transacción")
    void laRestriccionUnicaRechazaElRegistroQueNoVioElDeOtraTransaccion() throws Exception {
        Long actividad = actividadEjecutada("C", 1);
        ExecutorService ejecutor = Executors.newSingleThreadExecutor();
        try (Connection otra = jdbc.getDataSource().getConnection()) {
            otra.setAutoCommit(false);
            try {
                insertarSinConfirmar(otra, actividad);
                Future<Respuesta> registro = ejecutor.submit(() -> registrar(actividad, tokens.get(0), "AUSENTE"));
                esperarPeticionBloqueadaPor(proceso(otra));
                assertFalse(registro.isDone(), "El registro respondió antes de confirmarse la otra transacción");
                otra.commit();

                Respuesta respuesta = registro.get(30, TimeUnit.SECONDS);
                assertEquals(409, respuesta.estado(), respuesta::texto);
                assertEquals(RECHAZO_DE_LA_RESTRICCION, respuesta.detalle());
            } finally {
                otra.rollback();
                otra.setAutoCommit(true);
            }
        } finally {
            ejecutor.shutdownNow();
        }
        assertEquals(List.of("PRESENTE"), estadosGuardados(actividad));
        assertEquals(0, correcciones(actividad));
        assertEquals(0, registrosAuditados(actividad), "El registro rechazado quedó en la auditoría");
    }

    private void comprobarSinCorrecciones(Long actividad, String resumen) {
        assertEquals(0, correcciones(actividad), resumen);
        assertEquals(1, registrosAuditados(actividad), resumen);
    }

    private Respuesta registrar(Long actividad, String token, String estado) {
        return api.put("/api/actividades/" + actividad + "/asistencia", token,
                Map.of("registros", List.of(Map.of("estudianteId", estudiante, "estado", estado))));
    }

    private Long actividadEjecutada(String letra, int diasAtras) {
        Long actividad = jdbc.queryForObject("""
                insert into actividades (club_id, institucion_id, responsable_id, fecha, hora_inicio, hora_fin, tema,
                    objetivo, creado_por)
                values (?, ?, ?, current_date - ?::int, '08:00', '09:00', ?, 'Programar el robot', ?) returning id
                """, Long.class, club, institucion, docenteId, diasAtras,
                "Sesión de ensayo CP 020-2-4 " + letra + " " + DatosDePrueba.sufijo(), personas.get(0).id());
        jdbc.update("""
                update actividades set estado = 'EJECUTADA', resumen_ejecucion = 'Sesión realizada',
                    ejecutada_por = ?, fecha_registro_ejecucion = now()
                where id = ?
                """, personas.get(0).id(), actividad);
        return actividad;
    }

    private void insertarSinConfirmar(Connection conexion, Long actividad) throws SQLException {
        try (PreparedStatement alta = conexion.prepareStatement("""
                insert into asistencias (actividad_id, club_id, estudiante_id, inscripcion_id, estado, registrado_por)
                values (?, ?, ?, ?, 'PRESENTE', ?)
                """)) {
            alta.setLong(1, actividad);
            alta.setLong(2, club);
            alta.setLong(3, estudiante);
            alta.setLong(4, inscripcion);
            alta.setLong(5, personas.get(1).id());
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

    private List<String> estadosGuardados(Long actividad) {
        return jdbc.queryForList("select estado from asistencias where actividad_id = ?", String.class, actividad);
    }

    private long correcciones(Long actividad) {
        return jdbc.queryForObject("""
                select count(*) from asistencia_correcciones c join asistencias a on a.id = c.asistencia_id
                where a.actividad_id = ?
                """, Long.class, actividad);
    }

    private long registrosAuditados(Long actividad) {
        return jdbc.queryForObject("""
                select count(*) from auditoria
                where accion = 'ASISTENCIA_REGISTRADA' and entidad = 'ACTIVIDAD' and entidad_id = ?
                """, Long.class, actividad);
    }

    private String resumen(int ronda, List<Respuesta> respuestas) {
        return "Ronda " + ronda + ": " + respuestas.stream().map(r -> r.estado() + " " + r.detalle()).toList();
    }
}
