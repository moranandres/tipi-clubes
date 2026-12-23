package ec.edu.ups.tipi.clubes;

import ec.edu.ups.tipi.apoyo.ClienteApi;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.DatosDePrueba.Cuenta;
import ec.edu.ups.tipi.apoyo.Respuesta;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CierreClubServiceTest {

    private static final ZoneId ZONA = ZoneId.of("America/Guayaquil");
    private static final String OBSERVACION = "Cancelada automáticamente por el cierre del club";
    private static final Map<String, Object> CERRAR = Map.of("estado", "CERRADO", "motivo", "Fin del período");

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
    private Integer periodo;
    private Cuenta docente;
    private Long docenteId;
    private Cuenta responsable;
    private String token;
    private Long club;

    @BeforeEach
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
        institucion = datos.institucion();
        periodo = datos.periodo();
        docente = datos.usuario("DOCENTE", institucion);
        docenteId = datos.docente(institucion, docente.id());
        responsable = datos.usuario("RESP_INSTITUCIONAL", institucion);
        token = api.token(responsable.usuario(), DatosDePrueba.CLAVE);
        club = datos.club(institucion, periodo, docenteId, 20);
    }

    @Test
    void unCursoAbiertoBloqueaElCierre() {
        Long curso = datos.curso(club, institucion, 10);
        String nombre = jdbc.queryForObject("select nombre from cursos where id = ?", String.class, curso);
        String mensaje = "El club tiene cursos planificados o en curso: «" + nombre
                + "» (EN_CURSO). Finalícelos o cancélelos antes de cerrar el club.";

        JsonNode previa = comprobarBloqueo(mensaje);

        assertEquals(1, previa.get("cursosAbiertos").size());
        assertEquals(nombre, previa.get("cursosAbiertos").get(0).get("nombre").asString());
    }

    @Test
    void lasActividadesDeHoyODeFechasPasadasSinRegistrarBloqueanElCierre() {
        LocalDate hoy = LocalDate.now(ZONA);
        actividad("Sensores", hoy.minusDays(3));
        actividad("Motores", hoy);

        comprobarBloqueo("El club tiene actividades de hoy o de fechas pasadas sin registrar (2): «Sensores» ("
                + fecha(hoy.minusDays(3)) + "), «Motores» (" + fecha(hoy)
                + "). Registre su ejecución o cancélelas antes de cerrar el club.");
    }

    @Test
    void unProyectoEnDesarrolloBloqueaElCierre() {
        jdbc.update("""
                insert into proyectos (club_id, institucion_id, docente_id, tipo, titulo, objetivo, fecha_inicio, creado_por)
                values (?, ?, ?, 'PROTOTIPO', 'Seguidor de línea', 'Seguir una línea', current_date - 10, ?)
                """, club, institucion, docenteId, docente.id());

        comprobarBloqueo("El club tiene proyectos en desarrollo (1): «Seguidor de línea». "
                + "Finalícelos o cancélelos antes de cerrar el club.");
    }

    @Test
    void unClubCerradoNoSeCierraOtraVez() {
        assertEquals(200, cerrar(token).estado());

        JsonNode previa = previsualizar(token).json();
        assertFalse(previa.get("puedeCerrar").asBoolean());
        assertEquals(List.of("El club ya está cerrado."), textos(previa.get("bloqueos")));
        assertTrue(previa.get("avisos").isEmpty());
        Respuesta repetido = cerrar(token);
        assertEquals(409, repetido.estado(), repetido.texto());
        assertEquals("El club ya se encuentra en el estado indicado.", repetido.detalle());
        assertEquals(1, contar("""
                select count(*) from auditoria where accion = 'CLUB_ESTADO_CAMBIADO' and entidad_id = ?
                """, club));
    }

    @Test
    void elCierreFinalizaIntegrantesYCancelaSolicitudesYActividadesFuturas() {
        LocalDate hoy = LocalDate.now(ZONA);
        List<Long> inscripciones = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            inscripciones.add(inscribir());
        }
        Long pendiente = solicitud("PENDIENTE");
        Long enRevision = solicitud("EN_REVISION");
        List<Long> retiros = List.of(retiro(inscripciones.get(0)), retiro(inscripciones.get(1)));
        List<Long> futuras = List.of(actividad("Sensores", hoy.plusDays(5)), actividad("Motores", hoy.plusDays(8)));

        JsonNode previa = previsualizar(token).json();
        assertTrue(previa.get("puedeCerrar").asBoolean(), previa.toString());
        assertEquals(3, previa.get("integrantesAFinalizar").asInt());
        assertEquals(2, previa.get("solicitudesInscripcionACancelar").asInt());
        assertEquals(2, previa.get("solicitudesRetiroACancelar").asInt());
        assertTrue(previa.get("bloqueos").isEmpty());
        assertEquals(List.of("3 integrantes activos pasarán a FINALIZADA; su historial se conserva.",
                "2 solicitudes de inscripción abiertas se cancelarán automáticamente.",
                "2 solicitudes de retiro pendientes se cancelarán automáticamente.",
                "2 actividades planificadas para fechas futuras se cancelarán automáticamente.",
                "Si un administrador reabre el club, los integrantes no se reactivan solos: "
                        + "cada estudiante debe volver a inscribirse con una solicitud aprobada."),
                textos(previa.get("avisos")));
        assertEquals("ACTIVO", estadoDelClub());

        Respuesta cierre = cerrar(token);

        assertEquals(200, cierre.estado(), cierre.texto());
        assertEquals("CERRADO", estadoDelClub());
        assertEquals(3, contar("""
                select count(*) from inscripciones where club_id = ? and estado = 'FINALIZADA' and fecha_retiro is not null
                """, club));
        for (Long id : List.of(pendiente, enRevision)) {
            comprobarCancelada("solicitudes_inscripcion", id);
            assertEquals(1, auditorias("SOLICITUD_INSCRIPCION_CANCELADA", id));
        }
        for (Long id : retiros) {
            comprobarCancelada("solicitudes_retiro", id);
            assertEquals(1, auditorias("SOLICITUD_RETIRO_CANCELADA", id));
        }
        for (Long id : futuras) {
            Map<String, Object> actividad = jdbc.queryForMap(
                    "select estado, motivo_cancelacion, cancelada_por from actividades where id = ?", id);
            assertEquals("CANCELADA", actividad.get("estado"));
            assertEquals(OBSERVACION, actividad.get("motivo_cancelacion"));
            assertEquals(responsable.id(), actividad.get("cancelada_por"));
            assertEquals(1, auditorias("ACTIVIDAD_CANCELADA", id));
        }
        assertEquals("estado: 'ACTIVO' -> 'CERRADO', motivo registrado, integrantes finalizados=3, "
                + "solicitudes de inscripción canceladas=2, solicitudes de retiro canceladas=2", jdbc.queryForObject("""
                select detalle from auditoria where accion = 'CLUB_ESTADO_CAMBIADO' and entidad_id = ?
                """, String.class, club));
    }

    @Test
    void enUnPeriodoTerminadoLaSalidaUsaLaFechaDeFinDelPeriodoYLosAvisosVanEnSingular() {
        LocalDate hoy = LocalDate.now(ZONA);
        Long inscripcion = inscribir();
        solicitud("PENDIENTE");
        retiro(inscripcion);
        actividad("Sensores", hoy.plusDays(5));
        LocalDate fin = hoy.minusDays(7);
        jdbc.update("update periodos_academicos set fecha_fin = ? where id = ?", fin, periodo);

        JsonNode previa = previsualizar(token).json();

        assertEquals(fin.toString(), previa.get("fechaSalida").asString());
        assertEquals(List.of("1 integrante activo pasará a FINALIZADA; su historial se conserva.",
                "1 solicitud de inscripción abierta se cancelará automáticamente.",
                "1 solicitud de retiro pendiente se cancelará automáticamente.",
                "1 actividad planificada para una fecha futura se cancelará automáticamente."),
                textos(previa.get("avisos")).subList(0, 4));
        Respuesta cierre = cerrar(token);
        assertEquals(200, cierre.estado(), cierre.texto());
        assertEquals(fin, jdbc.queryForObject("select fecha_retiro from inscripciones where id = ?", LocalDate.class,
                inscripcion));
    }

    @Test
    void unResponsableDeOtraInstitucionYUnDocenteNoCierranElClub() {
        inscribir();
        String ajeno = api.token(datos.usuario("RESP_INSTITUCIONAL", datos.institucion()).usuario(),
                DatosDePrueba.CLAVE);
        String delDocente = api.token(docente.usuario(), DatosDePrueba.CLAVE);

        for (String sesion : List.of(ajeno, delDocente)) {
            assertEquals(403, previsualizar(sesion).estado());
            assertEquals(403, cerrar(sesion).estado());
        }

        assertEquals("No tiene permisos sobre esta institución.", cerrar(ajeno).detalle());
        assertEquals("ACTIVO", estadoDelClub());
        assertEquals(1, contar("select count(*) from inscripciones where club_id = ? and estado = 'ACTIVA'", club));
        assertEquals(0, auditorias("CLUB_ESTADO_CAMBIADO", club));
    }

    @Test
    void laVistaPreviaDelCierreDeUnClubInexistenteResponde404() {
        Respuesta respuesta = api.get("/api/clubes/" + Long.MAX_VALUE + "/cierre", token);

        assertEquals(404, respuesta.estado(), respuesta.texto());
        assertEquals("Club no encontrado.", respuesta.detalle());
    }

    private JsonNode comprobarBloqueo(String mensaje) {
        Long inscripcion = inscribir();
        Long solicitud = solicitud("PENDIENTE");

        Respuesta respuesta = previsualizar(token);
        assertEquals(200, respuesta.estado(), respuesta.texto());
        JsonNode previa = respuesta.json();
        assertFalse(previa.get("puedeCerrar").asBoolean());
        assertEquals(List.of(mensaje), textos(previa.get("bloqueos")));
        assertTrue(previa.get("avisos").isEmpty());

        Respuesta cierre = cerrar(token);
        assertEquals(409, cierre.estado(), cierre.texto());
        assertEquals(mensaje, cierre.detalle());
        assertEquals("ACTIVO", estadoDelClub());
        assertEquals("ACTIVA", jdbc.queryForObject("select estado from inscripciones where id = ?", String.class,
                inscripcion));
        assertEquals("PENDIENTE", jdbc.queryForObject("select estado from solicitudes_inscripcion where id = ?",
                String.class, solicitud));
        assertEquals(0, auditorias("CLUB_ESTADO_CAMBIADO", club));
        return previa;
    }

    private void comprobarCancelada(String tabla, Long id) {
        Map<String, Object> fila = jdbc.queryForMap(
                "select estado, resuelto_por, observacion_resolucion from " + tabla + " where id = ?", id);
        assertEquals("CANCELADA", fila.get("estado"));
        assertEquals(responsable.id(), fila.get("resuelto_por"));
        assertEquals(OBSERVACION, fila.get("observacion_resolucion"));
    }

    private Respuesta previsualizar(String sesion) {
        return api.get("/api/clubes/" + club + "/cierre", sesion);
    }

    private Respuesta cerrar(String sesion) {
        return api.patch("/api/clubes/" + club + "/estado", sesion, CERRAR);
    }

    private Long inscribir() {
        return datos.inscripcion(datos.estudianteAutorizado(institucion), club, institucion, periodo);
    }

    private Long solicitud(String estado) {
        Long estudiante = datos.estudianteAutorizado(institucion);
        if ("EN_REVISION".equals(estado)) {
            return datos.solicitudEnRevision(estudiante, institucion, club, null, docente.id(), responsable.id());
        }
        return jdbc.queryForObject("""
                insert into solicitudes_inscripcion (estudiante_id, institucion_id, club_id, nivel, motivacion,
                    solicitado_por)
                values (?, ?, ?, 'PRINCIPIANTE', 'Quiere aprender robótica en el club', ?) returning id
                """, Long.class, estudiante, institucion, club, docente.id());
    }

    private Long retiro(Long inscripcion) {
        return jdbc.queryForObject("""
                insert into solicitudes_retiro (inscripcion_id, institucion_id, motivo, solicitado_por)
                values (?, ?, 'Cambio de horario escolar', ?) returning id
                """, Long.class, inscripcion, institucion, docente.id());
    }

    private Long actividad(String tema, LocalDate fecha) {
        return jdbc.queryForObject("""
                insert into actividades (club_id, institucion_id, responsable_id, fecha, hora_inicio, hora_fin, tema,
                    objetivo, creado_por)
                values (?, ?, ?, ?, '10:00', '11:00', ?, 'Medir distancias', ?) returning id
                """, Long.class, club, institucion, docenteId, fecha, tema, docente.id());
    }

    private String estadoDelClub() {
        return jdbc.queryForObject("select estado from clubes where id = ?", String.class, club);
    }

    private long auditorias(String accion, Long entidad) {
        return contar("select count(*) from auditoria where accion = ? and entidad_id = ?", accion, entidad);
    }

    private long contar(String sql, Object... argumentos) {
        return jdbc.queryForObject(sql, Long.class, argumentos);
    }

    private static String fecha(LocalDate fecha) {
        return String.format("%02d/%02d/%d", fecha.getDayOfMonth(), fecha.getMonthValue(), fecha.getYear());
    }

    private static List<String> textos(JsonNode lista) {
        List<String> textos = new ArrayList<>();
        lista.forEach(nodo -> textos.add(nodo.asString()));
        return textos;
    }
}
