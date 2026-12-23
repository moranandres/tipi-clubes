package ec.edu.ups.tipi.inscripciones;

import ec.edu.ups.tipi.apoyo.ClienteApi;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.DatosDePrueba.Cuenta;
import ec.edu.ups.tipi.apoyo.Respuesta;
import ec.edu.ups.tipi.apoyo.ResultadosB7;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.hikari.maximum-pool-size=25")
@ExtendWith(OutputCaptureExtension.class)
class InscripcionesSimultaneasTest {

    private static final int RONDAS_CLUB = 30;
    private static final int HILOS_CLUB = 20;
    private static final int CUPO_CLUB = 5;
    private static final int RONDAS_CURSO = 10;
    private static final int HILOS_CURSO = 12;
    private static final int CUPO_CURSO = 3;
    private static final int RONDAS_RESOLUTORES = 10;
    private static final int RONDAS_DUPLICADAS = 10;
    private static final int HILOS_DUPLICADAS = 10;
    private static final int RONDAS_ULTIMO_CUPO_CLUB = 30;
    private static final int RONDAS_ULTIMO_CUPO_CURSO = 10;
    private static final int HILOS_ULTIMO_CUPO_CURSO = 20;
    private static final Map<String, Object> APROBAR = Map.of("nivelAsignado", "PRINCIPIANTE");
    private static final List<String> ENCABEZADO = List.of("escenario", "ronda", "descripcion", "hilos", "cupo",
            "intentos", "aprobadas", "rechazadas_409", "rechazos_por_regla_bd", "rechazos_por_servicio",
            "otros_codigos", "activas_en_bd", "sobreinscripciones", "interbloqueos_40P01", "serializacion_40001",
            "latencia_p50_ms", "latencia_p95_ms", "latencia_max_ms");
    private static final Map<String, List<List<Object>>> FILAS = new TreeMap<>();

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

    @BeforeEach
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
    }

    @AfterAll
    static void escribirResultados() {
        List<List<Object>> filas = new ArrayList<>();
        synchronized (FILAS) {
            FILAS.values().forEach(filas::addAll);
        }
        ResultadosB7.escribir("concurrencia.csv", ENCABEZADO, filas);
    }

    @Test
    void noHaySobreinscripcionDelClubConAprobacionesSimultaneas(CapturedOutput salida) throws Exception {
        Institucion institucion = institucion();
        for (int ronda = 1; ronda <= RONDAS_CLUB; ronda++) {
            Long club = datos.club(institucion.id(), institucion.periodo(), institucion.docenteId(), CUPO_CLUB);
            List<Long> estudiantes = new ArrayList<>();
            List<Long> solicitudes = new ArrayList<>();
            for (int i = 0; i < HILOS_CLUB; i++) {
                Long estudiante = datos.estudianteAutorizado(institucion.id());
                estudiantes.add(estudiante);
                solicitudes.add(datos.solicitudEnRevision(estudiante, institucion.id(), club, null,
                        institucion.docente().id(), institucion.responsable().id()));
            }

            int marca = salida.getAll().length();
            List<Respuesta> respuestas = simultaneas(HILOS_CLUB, i -> api.patch(
                    "/api/solicitudes-inscripcion/" + solicitudes.get(i) + "/aprobacion",
                    institucion.tokenResponsable(), APROBAR));
            long activas = contar("select count(*) from inscripciones where club_id = ? and estado = 'ACTIVA'", club);
            registrar("A", ronda, "Club con cupo " + CUPO_CLUB + " y " + HILOS_CLUB + " aprobaciones simultáneas",
                    HILOS_CLUB, CUPO_CLUB, respuestas, activas, Math.max(0, activas - CUPO_CLUB),
                    salida.getAll().substring(marca));

            String mensaje = "El club alcanzó su cupo máximo de " + CUPO_CLUB + " integrantes";
            assertEquals(CUPO_CLUB, cuantas(respuestas, 200), () -> "Ronda con aprobadas distintas del cupo: "
                    + resumen(respuestas));
            assertEquals(HILOS_CLUB - CUPO_CLUB, cuantasConMensaje(respuestas, 409, mensaje),
                    () -> "Los rechazos deben ser 409 con el mensaje del disparador: " + resumen(respuestas));
            assertEquals(CUPO_CLUB, activas);
            assertEquals(0, contar("select count(*) from inscripciones where club_id = ? and sobrecupo_autorizado",
                    club));
            for (int i = 0; i < HILOS_CLUB; i++) {
                Map<String, Object> solicitud = jdbc.queryForMap(
                        "select estado, inscripcion_id from solicitudes_inscripcion where id = ?", solicitudes.get(i));
                long inscripciones = contar("select count(*) from inscripciones where estudiante_id = ? and club_id = ?",
                        estudiantes.get(i), club);
                if (respuestas.get(i).estado() == 200) {
                    assertEquals("APROBADA", solicitud.get("estado"));
                    assertNotNull(solicitud.get("inscripcion_id"));
                    assertEquals(1, inscripciones);
                } else {
                    assertEquals("EN_REVISION", solicitud.get("estado"));
                    assertNull(solicitud.get("inscripcion_id"));
                    assertEquals(0, inscripciones);
                }
            }
        }
    }

    @Test
    void noHaySobreinscripcionDelCursoYLaAprobacionRechazadaNoDejaInscripcionEnElClub(CapturedOutput salida)
            throws Exception {
        Institucion institucion = institucion();
        for (int ronda = 1; ronda <= RONDAS_CURSO; ronda++) {
            Long club = datos.club(institucion.id(), institucion.periodo(), institucion.docenteId(), 40);
            Long curso = datos.curso(club, institucion.id(), CUPO_CURSO);
            List<Long> estudiantes = new ArrayList<>();
            List<Long> solicitudes = new ArrayList<>();
            for (int i = 0; i < HILOS_CURSO; i++) {
                Long estudiante = datos.estudianteAutorizado(institucion.id());
                estudiantes.add(estudiante);
                solicitudes.add(datos.solicitudEnRevision(estudiante, institucion.id(), club, curso,
                        institucion.docente().id(), institucion.responsable().id()));
            }

            int marca = salida.getAll().length();
            List<Respuesta> respuestas = simultaneas(HILOS_CURSO, i -> api.patch(
                    "/api/solicitudes-inscripcion/" + solicitudes.get(i) + "/aprobacion",
                    institucion.tokenResponsable(), APROBAR));
            long activasCurso = contar(
                    "select count(*) from inscripciones_curso where curso_id = ? and estado = 'ACTIVA'", curso);
            long activasClub = contar(
                    "select count(*) from inscripciones where club_id = ? and estado = 'ACTIVA'", club);
            registrar("B", ronda, "Curso con cupo " + CUPO_CURSO + " y " + HILOS_CURSO + " aprobaciones simultáneas",
                    HILOS_CURSO, CUPO_CURSO, respuestas, activasCurso, Math.max(0, activasCurso - CUPO_CURSO),
                    salida.getAll().substring(marca));

            String mensaje = "El curso alcanzó su cupo máximo de " + CUPO_CURSO + " participantes";
            assertEquals(CUPO_CURSO, cuantas(respuestas, 200), () -> resumen(respuestas));
            assertEquals(HILOS_CURSO - CUPO_CURSO, cuantasConMensaje(respuestas, 409, mensaje),
                    () -> resumen(respuestas));
            assertEquals(CUPO_CURSO, activasCurso);
            assertEquals(CUPO_CURSO, activasClub, "Las aprobaciones rechazadas no deben dejar inscripción en el club");
            for (int i = 0; i < HILOS_CURSO; i++) {
                if (respuestas.get(i).estado() != 200) {
                    assertEquals(0, contar("select count(*) from inscripciones where estudiante_id = ? and club_id = ?",
                            estudiantes.get(i), club));
                    assertEquals(0, contar("select count(*) from inscripciones_curso where estudiante_id = ?",
                            estudiantes.get(i)));
                    assertEquals("EN_REVISION", jdbc.queryForObject(
                            "select estado from solicitudes_inscripcion where id = ?", String.class,
                            solicitudes.get(i)));
                }
            }
        }
    }

    @ParameterizedTest(name = "{0} aprobaciones simultáneas")
    @ValueSource(ints = {20, 50})
    void elUltimoCupoDelClubSeAsignaUnaSolaVez(int hilos, CapturedOutput salida) throws Exception {
        Institucion institucion = institucion();
        for (int ronda = 1; ronda <= RONDAS_ULTIMO_CUPO_CLUB; ronda++) {
            Long club = datos.club(institucion.id(), institucion.periodo(), institucion.docenteId(), CUPO_CLUB);
            integrantes(institucion, club, CUPO_CLUB - 1);
            List<Long> estudiantes = new ArrayList<>();
            List<Long> solicitudes = new ArrayList<>();
            solicitudesEnRevision(institucion, club, null, hilos, estudiantes, solicitudes);

            int marca = salida.getAll().length();
            List<Respuesta> respuestas = simultaneas(hilos,
                    i -> aprobar(solicitudes.get(i), institucion.tokenResponsable(), APROBAR));
            long activas = contar("select count(*) from inscripciones where club_id = ? and estado = 'ACTIVA'", club);
            registrar(hilos == 20 ? "F" : "G", ronda, "Último cupo de un club de " + CUPO_CLUB + " con " + hilos
                            + " aprobaciones simultáneas", hilos, CUPO_CLUB, respuestas, activas,
                    Math.max(0, activas - CUPO_CLUB), salida.getAll().substring(marca));

            comprobarUnaSolaAprobada(respuestas, "El club alcanzó su cupo máximo de " + CUPO_CLUB + " integrantes",
                    club, estudiantes, solicitudes);
            assertEquals(CUPO_CLUB, activas);
            assertEquals(CUPO_CLUB, contar("select count(*) from inscripciones where club_id = ?", club));
        }
    }

    @Test
    void elUltimoCupoDelCursoSeAsignaUnaSolaVezSinDejarInscripcionEnElClub(CapturedOutput salida) throws Exception {
        Institucion institucion = institucion();
        for (int ronda = 1; ronda <= RONDAS_ULTIMO_CUPO_CURSO; ronda++) {
            Long club = datos.club(institucion.id(), institucion.periodo(), institucion.docenteId(), 40);
            Long curso = datos.curso(club, institucion.id(), CUPO_CURSO);
            for (Long participante : integrantes(institucion, club, CUPO_CURSO - 1)) {
                jdbc.update("""
                        insert into inscripciones_curso (estudiante_id, curso_id, club_id, fecha_ingreso)
                        values (?, ?, ?, current_date - 5)
                        """, participante, curso, club);
            }
            List<Long> estudiantes = new ArrayList<>();
            List<Long> solicitudes = new ArrayList<>();
            solicitudesEnRevision(institucion, club, curso, HILOS_ULTIMO_CUPO_CURSO, estudiantes, solicitudes);

            int marca = salida.getAll().length();
            List<Respuesta> respuestas = simultaneas(HILOS_ULTIMO_CUPO_CURSO,
                    i -> aprobar(solicitudes.get(i), institucion.tokenResponsable(), APROBAR));
            long activasCurso = contar(
                    "select count(*) from inscripciones_curso where curso_id = ? and estado = 'ACTIVA'", curso);
            registrar("H", ronda, "Último cupo de un curso de " + CUPO_CURSO + " con " + HILOS_ULTIMO_CUPO_CURSO
                            + " aprobaciones simultáneas", HILOS_ULTIMO_CUPO_CURSO, CUPO_CURSO, respuestas, activasCurso,
                    Math.max(0, activasCurso - CUPO_CURSO), salida.getAll().substring(marca));

            comprobarUnaSolaAprobada(respuestas, "El curso alcanzó su cupo máximo de " + CUPO_CURSO + " participantes",
                    club, estudiantes, solicitudes);
            assertEquals(CUPO_CURSO, activasCurso);
            assertEquals(CUPO_CURSO, contar("select count(*) from inscripciones where club_id = ?", club),
                    "Las aprobaciones rechazadas no deben dejar inscripción en el club");
        }
    }

    @Test
    void dosResolutoresAprobandoLaMismaSolicitudGeneranUnaSolaInscripcion(CapturedOutput salida) throws Exception {
        Institucion institucion = institucion();
        Cuenta administrador = datos.usuario("ADMIN", null);
        String tokenAdministrador = api.token(administrador.usuario(), DatosDePrueba.CLAVE);
        for (int ronda = 1; ronda <= RONDAS_RESOLUTORES; ronda++) {
            Long club = datos.club(institucion.id(), institucion.periodo(), institucion.docenteId(), 10);
            Long estudiante = datos.estudianteAutorizado(institucion.id());
            Long solicitud = datos.solicitudEnRevision(estudiante, institucion.id(), club, null,
                    institucion.docente().id(), institucion.responsable().id());
            String[] tokens = {tokenAdministrador, institucion.tokenResponsable()};

            int marca = salida.getAll().length();
            List<Respuesta> respuestas = simultaneas(2, i -> api.patch(
                    "/api/solicitudes-inscripcion/" + solicitud + "/aprobacion", tokens[i], APROBAR));
            long inscripciones = contar("select count(*) from inscripciones where estudiante_id = ? and club_id = ?",
                    estudiante, club);
            registrar("C", ronda, "Misma solicitud aprobada a la vez por un ADMIN y un RESP_INSTITUCIONAL", 2, 10,
                    respuestas, inscripciones, Math.max(0, inscripciones - 1), salida.getAll().substring(marca));

            assertEquals(1, cuantas(respuestas, 200), () -> resumen(respuestas));
            assertEquals(1, cuantasConMensaje(respuestas, 409, "Estado actual: APROBADA"), () -> resumen(respuestas));
            assertEquals(1, inscripciones);
            assertEquals("APROBADA", jdbc.queryForObject("select estado from solicitudes_inscripcion where id = ?",
                    String.class, solicitud));
        }
    }

    @Test
    void solicitudesDuplicadasSimultaneasDejanUnaSolaSolicitudAbierta(CapturedOutput salida) throws Exception {
        Institucion institucion = institucion();
        for (int ronda = 1; ronda <= RONDAS_DUPLICADAS; ronda++) {
            Long club = datos.club(institucion.id(), institucion.periodo(), institucion.docenteId(), 10);
            Long estudiante = datos.estudianteAutorizado(institucion.id());
            Map<String, Object> cuerpo = Map.of("estudianteId", estudiante, "clubId", club, "nivel", "PRINCIPIANTE",
                    "motivacion", "Quiere participar en el club de robótica");

            int marca = salida.getAll().length();
            List<Respuesta> respuestas = simultaneas(HILOS_DUPLICADAS, i -> api.post(
                    "/api/solicitudes-inscripcion", institucion.tokenDocente(), cuerpo));
            long abiertas = contar("""
                    select count(*) from solicitudes_inscripcion
                    where estudiante_id = ? and club_id = ? and estado in ('PENDIENTE', 'EN_REVISION')
                    """, estudiante, club);
            registrar("D", ronda, "Mismo estudiante y club registrados " + HILOS_DUPLICADAS + " veces a la vez",
                    HILOS_DUPLICADAS, 1, respuestas, abiertas, Math.max(0, abiertas - 1),
                    salida.getAll().substring(marca));

            assertEquals(1, cuantas(respuestas, 201), () -> resumen(respuestas));
            assertEquals(HILOS_DUPLICADAS - 1, cuantas(respuestas, 409), () -> resumen(respuestas));
            assertEquals(1, abiertas);
            assertEquals(1, contar("select count(*) from solicitudes_inscripcion where estudiante_id = ? and club_id = ?",
                    estudiante, club));
        }
    }

    @Test
    void soloElAdministradorAutorizaSobrecupoYUnRetiroLiberaElCupo(CapturedOutput salida) {
        Institucion institucion = institucion();
        Cuenta administrador = datos.usuario("ADMIN", null);
        String tokenAdministrador = api.token(administrador.usuario(), DatosDePrueba.CLAVE);
        String responsable = institucion.tokenResponsable();
        Map<String, Object> sobrecupoJustificado = Map.of("nivelAsignado", "PRINCIPIANTE",
                "autorizarSobrecupo", true, "observacion", "Estudiante destacado en la feria zonal");
        Map<String, Object> sobrecupoSinJustificar = Map.of("nivelAsignado", "PRINCIPIANTE",
                "autorizarSobrecupo", true);

        Long club = datos.club(institucion.id(), institucion.periodo(), institucion.docenteId(), 2);
        Long[] solicitudes = new Long[3];
        Long[] estudiantes = new Long[3];
        for (int i = 0; i < 3; i++) {
            estudiantes[i] = datos.estudianteAutorizado(institucion.id());
            solicitudes[i] = datos.solicitudEnRevision(estudiantes[i], institucion.id(), club, null,
                    institucion.docente().id(), institucion.responsable().id());
        }
        paso(salida, 1, "Primera aprobación normal", 200, aprobar(solicitudes[0], responsable, APROBAR), club, 2);
        paso(salida, 2, "Segunda aprobación normal, el club queda lleno", 200,
                aprobar(solicitudes[1], responsable, APROBAR), club, 2);
        paso(salida, 3, "RESP_INSTITUCIONAL intenta autorizar sobrecupo", 403,
                aprobar(solicitudes[2], responsable, sobrecupoJustificado), club, 2);
        paso(salida, 4, "ADMIN autoriza sobrecupo sin observación", 400,
                aprobar(solicitudes[2], tokenAdministrador, sobrecupoSinJustificar), club, 2);
        paso(salida, 5, "Aprobación normal con el club lleno", 409,
                aprobar(solicitudes[2], responsable, APROBAR), club, 2);
        paso(salida, 6, "ADMIN autoriza sobrecupo con observación", 200,
                aprobar(solicitudes[2], tokenAdministrador, sobrecupoJustificado), club, 2);
        assertEquals(Boolean.TRUE, jdbc.queryForObject("""
                select sobrecupo_autorizado from inscripciones where estudiante_id = ? and club_id = ?
                """, Boolean.class, estudiantes[2], club));
        assertEquals(Boolean.TRUE, jdbc.queryForObject(
                "select sobrecupo_autorizado from solicitudes_inscripcion where id = ?", Boolean.class, solicitudes[2]));
        assertEquals(3, contar("select count(*) from inscripciones where club_id = ? and estado = 'ACTIVA'", club));

        Long otroClub = datos.club(institucion.id(), institucion.periodo(), institucion.docenteId(), 2);
        Long[] pendientes = new Long[3];
        for (int i = 0; i < 3; i++) {
            pendientes[i] = datos.solicitudEnRevision(datos.estudianteAutorizado(institucion.id()), institucion.id(),
                    otroClub, null, institucion.docente().id(), institucion.responsable().id());
        }
        paso(salida, 7, "Primera aprobación normal en un club con cupo 2", 200,
                aprobar(pendientes[0], responsable, APROBAR), otroClub, 2);
        paso(salida, 8, "Segunda aprobación normal, el club queda lleno", 200,
                aprobar(pendientes[1], responsable, APROBAR), otroClub, 2);
        paso(salida, 9, "Tercera aprobación con el club lleno", 409,
                aprobar(pendientes[2], responsable, APROBAR), otroClub, 2);
        Long inscripcion = jdbc.queryForObject("select inscripcion_id from solicitudes_inscripcion where id = ?",
                Long.class, pendientes[0]);
        Respuesta retiro = api.post("/api/solicitudes-retiro", institucion.tokenDocente(),
                Map.of("inscripcionId", inscripcion, "motivo", "Cambio de horario escolar del estudiante"));
        paso(salida, 10, "El docente registra el retiro de un integrante", 201, retiro, otroClub, 2);
        Long retiroId = retiro.json().get("id").asLong();
        paso(salida, 11, "RESP_INSTITUCIONAL aprueba el retiro", 200,
                api.patch("/api/solicitudes-retiro/" + retiroId + "/aprobacion", responsable, Map.of()), otroClub, 2);
        paso(salida, 12, "La aprobación pendiente pasa con el cupo liberado", 200,
                aprobar(pendientes[2], responsable, APROBAR), otroClub, 2);
        assertEquals(2, contar("select count(*) from inscripciones where club_id = ? and estado = 'ACTIVA'", otroClub));
        assertEquals(0, contar("select count(*) from inscripciones where club_id = ? and sobrecupo_autorizado",
                otroClub));
    }

    private Respuesta aprobar(Long solicitud, String token, Map<String, Object> cuerpo) {
        return api.patch("/api/solicitudes-inscripcion/" + solicitud + "/aprobacion", token, cuerpo);
    }

    private List<Long> integrantes(Institucion institucion, Long club, int cantidad) {
        List<Long> estudiantes = new ArrayList<>();
        for (int i = 0; i < cantidad; i++) {
            Long estudiante = datos.estudianteAutorizado(institucion.id());
            datos.inscripcion(estudiante, club, institucion.id(), institucion.periodo());
            estudiantes.add(estudiante);
        }
        return estudiantes;
    }

    private void solicitudesEnRevision(Institucion institucion, Long club, Long curso, int cantidad,
                                       List<Long> estudiantes, List<Long> solicitudes) {
        for (int i = 0; i < cantidad; i++) {
            Long estudiante = datos.estudianteAutorizado(institucion.id());
            estudiantes.add(estudiante);
            solicitudes.add(datos.solicitudEnRevision(estudiante, institucion.id(), club, curso,
                    institucion.docente().id(), institucion.responsable().id()));
        }
    }

    private void comprobarUnaSolaAprobada(List<Respuesta> respuestas, String mensaje, Long club,
                                          List<Long> estudiantes, List<Long> solicitudes) {
        assertEquals(1, cuantas(respuestas, 200), () -> resumen(respuestas));
        assertEquals(respuestas.size() - 1, cuantasConMensaje(respuestas, 409, mensaje), () -> resumen(respuestas));
        for (int i = 0; i < respuestas.size(); i++) {
            boolean aprobada = respuestas.get(i).estado() == 200;
            Map<String, Object> solicitud = jdbc.queryForMap(
                    "select estado, inscripcion_id from solicitudes_inscripcion where id = ?", solicitudes.get(i));
            assertEquals(aprobada ? "APROBADA" : "EN_REVISION", solicitud.get("estado"));
            assertEquals(aprobada, solicitud.get("inscripcion_id") != null);
            assertEquals(aprobada ? 1 : 0, contar(
                    "select count(*) from inscripciones where estudiante_id = ? and club_id = ?",
                    estudiantes.get(i), club));
            assertEquals(aprobada ? 1 : 0, contar("""
                    select count(*) from auditoria
                    where entidad = 'SOLICITUD_INSCRIPCION' and entidad_id = ? and accion = 'SOLICITUD_INSCRIPCION_APROBADA'
                    """, solicitudes.get(i)));
        }
    }

    private void paso(CapturedOutput salida, int numero, String descripcion, int esperado, Respuesta respuesta,
                      Long club, int cupo) {
        long activas = contar("""
                select count(*) from inscripciones where club_id = ? and estado = 'ACTIVA' and not sobrecupo_autorizado
                """, club);
        registrar("E", numero, descripcion + " (esperado " + esperado + ")", 1, cupo, List.of(respuesta), activas,
                Math.max(0, activas - cupo), "");
        assertEquals(esperado, respuesta.estado(), () -> descripcion + ": " + respuesta.texto());
    }

    private Institucion institucion() {
        Long id = datos.institucion();
        Integer periodo = datos.periodo();
        Cuenta docente = datos.usuario("DOCENTE", id);
        Long docenteId = datos.docente(id, docente.id());
        Cuenta responsable = datos.usuario("RESP_INSTITUCIONAL", id);
        return new Institucion(id, periodo, docente, docenteId, responsable,
                api.token(docente.usuario(), DatosDePrueba.CLAVE),
                api.token(responsable.usuario(), DatosDePrueba.CLAVE));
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

    private void registrar(String escenario, int ronda, String descripcion, int hilos, int cupo,
                           List<Respuesta> respuestas, long activas, long sobreinscripciones, String registro) {
        List<Double> latencias = respuestas.stream().map(Respuesta::milisegundos).toList();
        long aprobadas = respuestas.stream().filter(Respuesta::exitosa).count();
        long conflictos = cuantas(respuestas, 409);
        long porBase = respuestas.stream().filter(r -> r.estado() == 409 && porReglaDeBase(r.detalle())).count();
        long otros = respuestas.stream().filter(r -> !r.exitosa() && r.estado() != 409).count();
        if ("E".equals(escenario)) {
            otros = 0;
        }
        List<Object> fila = List.of(escenario, ronda, descripcion, hilos, cupo, respuestas.size(), aprobadas,
                conflictos, porBase, conflictos - porBase, otros, activas, sobreinscripciones,
                apariciones(registro, "SQLState: 40P01"), apariciones(registro, "SQLState: 40001"),
                ResultadosB7.ms(ResultadosB7.percentil(latencias, 50)),
                ResultadosB7.ms(ResultadosB7.percentil(latencias, 95)),
                ResultadosB7.ms(ResultadosB7.maximo(latencias)));
        synchronized (FILAS) {
            FILAS.computeIfAbsent(escenario, clave -> new ArrayList<>()).add(fila);
        }
        assertEquals(0, apariciones(registro, "SQLState: 40P01"), "Se detectó un interbloqueo: " + registro);
        assertEquals(0, apariciones(registro, "SQLState: 40001"), "Se detectó un error de serialización: " + registro);
        assertTrue(respuestas.stream().noneMatch(r -> r.estado() >= 500), () -> "Respuesta 5xx: " + resumen(respuestas));
    }

    private boolean porReglaDeBase(String detalle) {
        return detalle.contains("alcanzó su cupo máximo") || detalle.contains("restricción de integridad");
    }

    private static long apariciones(String texto, String patron) {
        long total = 0;
        int desde = texto.indexOf(patron);
        while (desde >= 0) {
            total++;
            desde = texto.indexOf(patron, desde + patron.length());
        }
        return total;
    }

    private long cuantas(List<Respuesta> respuestas, int estado) {
        return respuestas.stream().filter(r -> r.estado() == estado).count();
    }

    private long cuantasConMensaje(List<Respuesta> respuestas, int estado, String mensaje) {
        return respuestas.stream().filter(r -> r.estado() == estado && r.detalle().contains(mensaje)).count();
    }

    private String resumen(List<Respuesta> respuestas) {
        return Arrays.toString(respuestas.stream().map(r -> r.estado() + " " + r.detalle()).toArray());
    }

    private long contar(String sql, Object... argumentos) {
        return jdbc.queryForObject(sql, Long.class, argumentos);
    }

    private record Institucion(Long id, Integer periodo, Cuenta docente, Long docenteId, Cuenta responsable,
                               String tokenDocente, String tokenResponsable) {
    }
}
