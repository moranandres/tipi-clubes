package ec.edu.ups.tipi.auditoria;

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

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuditoriaSinMotivosLibresTest {

    private static final SecureRandom AZAR = new SecureRandom();
    private static final List<String> CON_MOTIVO = List.of("ASISTENCIA_CORREGIDA", "EVIDENCIA_RETIRADA",
            "ACTIVIDAD_CANCELADA", "PROYECTO_CANCELADO", "AVANCE_ANULADO", "CLUB_ESTADO_CAMBIADO",
            "CURSO_ESTADO_CAMBIADO");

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

    @Test
    void losMotivosYTitulosLibresNoSeGuardanEnLaAuditoria() {
        Long institucion = datos.institucion();
        Integer periodo = datos.periodo();
        Cuenta admin = datos.usuario("ADMIN", null);
        Cuenta docente = datos.usuario("DOCENTE", institucion);
        Long docenteId = datos.docente(institucion, docente.id());
        Long club = datos.club(institucion, periodo, docenteId, 20);
        Long estudiante = datos.estudianteAutorizado(institucion);
        datos.inscripcion(estudiante, club, institucion, periodo);
        Long curso = datos.curso(club, institucion, 10);
        Long clubSuspendido = datos.club(institucion, periodo, docenteId, 20);
        String token = api.token(admin.usuario(), DatosDePrueba.CLAVE);
        String marca = "Lucrecia " + DatosDePrueba.sufijo();

        Long ejecutada = jdbc.queryForObject("""
                insert into actividades (club_id, institucion_id, responsable_id, fecha, hora_inicio, hora_fin, tema,
                    objetivo, creado_por)
                values (?, ?, ?, current_date - 2, '10:00', '11:00', ?, 'Medir distancias', 1) returning id
                """, Long.class, club, institucion, docenteId, "Tema de " + marca);
        jdbc.update("""
                update actividades set estado = 'EJECUTADA', resumen_ejecucion = 'Sesión completa',
                    ejecutada_por = 1, fecha_registro_ejecucion = now()
                where id = ?
                """, ejecutada);
        Long planificada = jdbc.queryForObject("""
                insert into actividades (club_id, institucion_id, responsable_id, fecha, hora_inicio, hora_fin, tema,
                    objetivo, creado_por)
                values (?, ?, ?, current_date + 5, '10:00', '11:00', 'Taller de motores', 'Armar motores', 1)
                returning id
                """, Long.class, club, institucion, docenteId);
        Long enlace = jdbc.queryForObject("""
                insert into evidencias (actividad_id, club_id, institucion_id, tipo, titulo, descripcion,
                    fecha_evidencia, url, registrado_por)
                values (?, ?, ?, 'ENLACE', 'Video de la sesión', 'Video del taller', current_date - 2,
                    'https://videos.prueba.tipi.test/sesion', 1) returning id
                """, Long.class, ejecutada, club, institucion);
        Long proyecto = jdbc.queryForObject("""
                insert into proyectos (club_id, institucion_id, docente_id, tipo, titulo, objetivo, fecha_inicio,
                    creado_por)
                values (?, ?, ?, 'PROTOTIPO', ?, 'Seguir una línea', current_date - 10, 1) returning id
                """, Long.class, club, institucion, docenteId, "Proyecto " + DatosDePrueba.sufijo());
        Long avance = jdbc.queryForObject("""
                insert into avances (club_id, institucion_id, alcance, fecha, resultados, registrado_por)
                values (?, ?, 'CLUB', current_date - 2, 'Resultados de la sesión', 1) returning id
                """, Long.class, club, institucion);

        exito(api.put("/api/actividades/" + ejecutada + "/asistencia", token,
                Map.of("registros", List.of(Map.of("estudianteId", estudiante, "estado", "PRESENTE")))));
        exito(api.put("/api/actividades/" + ejecutada + "/asistencia", token,
                Map.of("registros", List.of(Map.of("estudianteId", estudiante, "estado", "AUSENTE")),
                        "motivoCorreccion", "Corrección de " + marca)));
        exito(api.post("/api/evidencias/" + enlace + "/retiro", token, Map.of("motivo", "Retiro de " + marca)));
        exito(api.patch("/api/actividades/" + planificada + "/cancelacion", token,
                Map.of("motivo", "Cancelación de " + marca)));
        exito(api.post("/api/proyectos/" + proyecto + "/cancelacion", token,
                Map.of("motivo", "Cancelación de " + marca)));
        exito(api.post("/api/avances/" + avance + "/anulacion", token, Map.of("motivo", "Anulación de " + marca)));
        exito(api.patch("/api/clubes/" + clubSuspendido + "/estado", token,
                Map.of("estado", "SUSPENDIDO", "motivo", "Suspensión por " + marca)));
        exito(api.patch("/api/cursos/" + curso + "/estado", token,
                Map.of("estado", "CANCELADO", "motivo", "Cancelación por " + marca)));
        exito(api.multipart("/api/actividades/" + ejecutada + "/evidencias", token,
                Map.of("tipo", "ENLACE", "titulo", "Video del taller", "descripcion", "Grabación de la sesión",
                        "url", "https://videos.prueba.tipi.test/" + marca.replace(' ', '-')),
                "vacio.txt", "text/plain", new byte[0]));

        Respuesta auditoria = api.get("/api/auditoria?usuario=" + admin.usuario() + "&tamano=100", token);
        assertEquals(200, auditoria.estado(), auditoria.texto());
        Set<String> acciones = new HashSet<>();
        for (JsonNode registro : auditoria.json().get("contenido")) {
            String detalle = registro.get("detalle").asString();
            acciones.add(registro.get("accion").asString());
            assertFalse(detalle.contains(marca), registro.get("accion").asString() + ": " + detalle);
        }
        assertTrue(acciones.containsAll(CON_MOTIVO), acciones.toString());
        assertTrue(acciones.contains("EVIDENCIA_REGISTRADA"), acciones.toString());
        for (JsonNode registro : auditoria.json().get("contenido")) {
            if ("EVIDENCIA_REGISTRADA".equals(registro.get("accion").asString())) {
                String detalle = registro.get("detalle").asString();
                assertTrue(detalle.contains("url registrada"), detalle);
                assertFalse(detalle.contains("https://"), detalle);
            }
        }
        for (JsonNode registro : auditoria.json().get("contenido")) {
            if (CON_MOTIVO.contains(registro.get("accion").asString())) {
                assertTrue(registro.get("detalle").asString().contains("motivo registrado"),
                        registro.get("accion").asString());
            }
        }
    }

    @Test
    void consultaVeReservadosLosMotivosLibresDeRegistrosAnterioresYElAdministradorLosConserva() {
        String marca = "Lucrecia " + DatosDePrueba.sufijo();
        long entidad = 900_000_000L + AZAR.nextInt(90_000_000);
        jdbc.update("""
                insert into auditoria (identificador, accion, entidad, entidad_id, detalle) values
                    ('registro_antiguo', 'ESTUDIANTE_ANONIMIZADO', 'ESTUDIANTE', ?, ?),
                    ('registro_antiguo', 'ACTIVIDAD_REPROGRAMADA', 'ACTIVIDAD', ?, ?),
                    ('registro_antiguo', 'ASISTENCIA_CORREGIDA', 'ASISTENCIA', ?, ?),
                    ('registro_antiguo', 'CLUB_ESTADO_CAMBIADO', 'CLUB', ?, ?)
                """,
                entidad, "codigo=EST-000001; motivo: 'Pedido de " + marca + "'; autorizaciones depuradas=1; "
                        + "documentos de autorización eliminados=1; PDF de certificados eliminados=0",
                entidad, "fecha: '2026-01-01' -> '2026-01-02'; motivo de la reprogramación=Lluvia sobre " + marca,
                entidad, "actividadId=1, estudianteId=2; estado: 'PRESENTE' -> 'AUSENTE'; motivo=Error de " + marca,
                entidad, "estado: 'ACTIVO' -> 'SUSPENDIDO', motivo=Viaje de " + marca);

        Cuenta consulta = datos.usuario("CONSULTA", null);
        Cuenta admin = datos.usuario("ADMIN", null);
        List<String> deConsulta = detalles(consulta, entidad);
        List<String> delAdministrador = detalles(admin, entidad);
        assertEquals(4, deConsulta.size());
        assertEquals(4, delAdministrador.size());
        for (String detalle : deConsulta) {
            assertFalse(detalle.contains(marca), detalle);
            assertTrue(detalle.contains("(reservado)"), detalle);
        }
        assertTrue(deConsulta.stream().anyMatch(d -> d.startsWith("codigo=EST-000001; motivo: (reservado); "
                + "autorizaciones depuradas=1")), deConsulta.toString());
        for (String detalle : delAdministrador) {
            assertTrue(detalle.contains(marca), detalle);
        }
    }

    private List<String> detalles(Cuenta cuenta, long entidad) {
        Respuesta respuesta = api.get("/api/auditoria?entidadId=" + entidad + "&tamano=50",
                api.token(cuenta.usuario(), DatosDePrueba.CLAVE));
        assertEquals(200, respuesta.estado(), respuesta.texto());
        List<String> detalles = new ArrayList<>();
        respuesta.json().get("contenido").forEach(r -> detalles.add(r.get("detalle").asString()));
        return detalles;
    }

    private static void exito(Respuesta respuesta) {
        assertTrue(respuesta.exitosa(), respuesta.estado() + ": " + respuesta.texto());
    }
}
