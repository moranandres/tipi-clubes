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
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class HistorialDeEstadoTest {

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
    private Long club;
    private Long curso;
    private Cuenta responsable;
    private Cuenta docente;
    private String marca;

    @BeforeEach
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
        institucion = datos.institucion();
        Integer periodo = datos.periodo();
        docente = datos.usuario("DOCENTE", institucion);
        Long docenteId = datos.docente(institucion, docente.id());
        club = datos.club(institucion, periodo, docenteId, 20);
        curso = datos.curso(club, institucion, 10);
        responsable = datos.usuario("RESP_INSTITUCIONAL", institucion);
        marca = "Ximena " + DatosDePrueba.sufijo();
    }

    @Test
    void elCambioDeEstadoDeClubYCursoDejaSuMotivoEnElHistorialYNoEnLaAuditoria() {
        String token = token(responsable);
        exito(api.patch("/api/clubes/" + club + "/estado", token,
                Map.of("estado", "SUSPENDIDO", "motivo", "Pausa por el viaje de " + marca)));
        exito(api.patch("/api/clubes/" + club + "/estado", token, Map.of("estado", "ACTIVO")));
        exito(api.patch("/api/cursos/" + curso + "/estado", token,
                Map.of("estado", "CANCELADO", "motivo", "Cancelado por la mudanza de " + marca)));

        JsonNode delClub = historial("/api/clubes/" + club, token(datos.usuario("ADMIN", null)));
        assertEquals(2, delClub.size(), delClub.toString());
        assertEquals("ACTIVO", delClub.get(0).get("estadoAnterior").asString());
        assertEquals("SUSPENDIDO", delClub.get(0).get("estadoNuevo").asString());
        assertEquals("Pausa por el viaje de " + marca, delClub.get(0).get("motivo").asString());
        assertTrue(delClub.get(0).get("registradoPorNombre").asString().length() > 0);
        assertTrue(delClub.get(1).get("motivo").isNull(), delClub.toString());
        assertEquals("ACTIVO", delClub.get(1).get("estadoNuevo").asString());

        JsonNode delCurso = historial("/api/cursos/" + curso, token);
        assertEquals(2, delCurso.size(), delCurso.toString());
        assertEquals("PLANIFICADO", delCurso.get(0).get("estadoAnterior").asString());
        assertTrue(delCurso.get(0).get("registradoPorNombre").isNull(), delCurso.toString());
        assertEquals("EN_CURSO", delCurso.get(1).get("estadoAnterior").asString());
        assertEquals("CANCELADO", delCurso.get(1).get("estadoNuevo").asString());
        assertEquals("Cancelado por la mudanza de " + marca, delCurso.get(1).get("motivo").asString());

        assertEquals(responsable.id(), jdbc.queryForObject("""
                select registrado_por from club_cambios_estado where club_id = ? and estado_nuevo = 'SUSPENDIDO'
                """, Long.class, club));

        for (String accion : List.of("CLUB_ESTADO_CAMBIADO", "CURSO_ESTADO_CAMBIADO")) {
            List<String> detalles = jdbc.queryForList(
                    "select detalle from auditoria where accion = ? and entidad_id in (?, ?)", String.class,
                    accion, club, curso);
            assertFalse(detalles.isEmpty(), accion);
            for (String detalle : detalles) {
                assertFalse(detalle.contains(marca), detalle);
            }
            assertTrue(detalles.stream().anyMatch(d -> d.contains("motivo registrado")), detalles.toString());
        }
    }

    @Test
    void laVistaMinimaNoRecibeElMotivoYLaInstitucionYElDocenteSi() {
        exito(api.patch("/api/clubes/" + club + "/estado", token(responsable),
                Map.of("estado", "SUSPENDIDO", "motivo", "Pausa por el viaje de " + marca)));
        exito(api.patch("/api/cursos/" + curso + "/estado", token(responsable),
                Map.of("estado", "CANCELADO", "motivo", "Cancelado por la mudanza de " + marca)));

        for (String rol : List.of("COORDINADOR", "CONSULTA")) {
            String token = token(datos.usuario(rol, null));
            for (String recurso : List.of("/api/clubes/" + club, "/api/cursos/" + curso)) {
                Respuesta respuesta = api.get(recurso + "/historial-estado", token);
                assertEquals(200, respuesta.estado(), rol + ": " + respuesta.texto());
                assertFalse(respuesta.texto().contains(marca), rol + ": " + respuesta.texto());
                JsonNode cambio = respuesta.json().get(respuesta.json().size() - 1);
                assertFalse(cambio.has("motivo"), rol + ": " + respuesta.texto());
                assertFalse(cambio.has("registradoPorNombre"), rol + ": " + respuesta.texto());
                assertTrue(cambio.has("estadoNuevo") && cambio.has("fecha"), respuesta.texto());
            }
        }
        for (Cuenta cuenta : List.of(responsable, docente, datos.usuario("ADMIN", null))) {
            String token = token(cuenta);
            assertEquals("Pausa por el viaje de " + marca,
                    historial("/api/clubes/" + club, token).get(0).get("motivo").asString());
            assertEquals("Cancelado por la mudanza de " + marca,
                    historial("/api/cursos/" + curso, token).get(1).get("motivo").asString());
        }
    }

    @Test
    void elDocenteYElResponsableDeOtraInstitucionNoConsultanElHistorial() {
        exito(api.patch("/api/clubes/" + club + "/estado", token(responsable),
                Map.of("estado", "SUSPENDIDO", "motivo", "Pausa por el viaje de " + marca)));
        Long otra = datos.institucion();
        Cuenta docenteAjeno = datos.usuario("DOCENTE", otra);
        datos.docente(otra, docenteAjeno.id());
        Cuenta docenteSinClub = datos.usuario("DOCENTE", institucion);
        datos.docente(institucion, docenteSinClub.id());
        for (Cuenta cuenta : List.of(docenteAjeno, datos.usuario("RESP_INSTITUCIONAL", otra), docenteSinClub)) {
            String token = token(cuenta);
            for (String recurso : List.of("/api/clubes/" + club, "/api/cursos/" + curso)) {
                Respuesta respuesta = api.get(recurso + "/historial-estado", token);
                assertEquals(403, respuesta.estado(), cuenta.rol() + " " + recurso + ": " + respuesta.texto());
                assertFalse(respuesta.texto().contains(marca), respuesta.texto());
            }
        }
    }

    @Test
    void laBaseExigeElMotivoYNoAdmiteRegistrosManualesNiCambiosNiBorrados() {
        DataAccessException sinMotivo = assertThrows(DataAccessException.class,
                () -> jdbc.update("update clubes set estado = 'SUSPENDIDO' where id = ?", club));
        assertTrue(sinMotivo.getMessage().contains("necesita un motivo"), sinMotivo.getMessage());
        assertThrows(DataAccessException.class,
                () -> jdbc.update("update cursos set estado = 'CANCELADO' where id = ?", curso));

        jdbc.update("""
                with contexto as (select set_config('tipi.motivo_cambio_estado', 'Mantenimiento del laboratorio', true))
                update clubes set estado = 'SUSPENDIDO' from contexto where id = ?
                """, club);
        jdbc.update("""
                with contexto as (select set_config('tipi.motivo_cambio_estado', 'Sin estudiantes', true))
                update cursos set estado = 'CANCELADO' from contexto where id = ?
                """, curso);
        assertEquals(1L, jdbc.queryForObject("select count(*) from club_cambios_estado where club_id = ?",
                Long.class, club));
        assertEquals(2L, jdbc.queryForObject("select count(*) from curso_cambios_estado where curso_id = ?",
                Long.class, curso));

        for (String tabla : List.of("club_cambios_estado", "curso_cambios_estado")) {
            String columna = tabla.startsWith("club") ? "club_id" : "curso_id";
            Long id = tabla.startsWith("club") ? club : curso;
            DataAccessException cambio = assertThrows(DataAccessException.class,
                    () -> jdbc.update("update " + tabla + " set motivo = 'Otro' where " + columna + " = ?", id));
            assertTrue(cambio.getMessage().contains("no se modifica"), cambio.getMessage());
            DataAccessException borrado = assertThrows(DataAccessException.class,
                    () -> jdbc.update("delete from " + tabla + " where " + columna + " = ?", id));
            assertTrue(borrado.getMessage().contains("no se elimina"), borrado.getMessage());
        }
        DataAccessException manual = assertThrows(DataAccessException.class, () -> jdbc.update("""
                insert into club_cambios_estado (club_id, estado_anterior, estado_nuevo, motivo)
                values (?, 'SUSPENDIDO', 'ACTIVO', 'Inventado')
                """, club));
        assertTrue(manual.getMessage().contains("no se inserta a mano"), manual.getMessage());
        assertEquals("Mantenimiento del laboratorio", jdbc.queryForObject(
                "select motivo from club_cambios_estado where club_id = ?", String.class, club));
    }

    @Test
    void elServicioPideElMotivoAntesQueLaBase() {
        Respuesta respuesta = api.patch("/api/clubes/" + club + "/estado", token(responsable),
                Map.of("estado", "SUSPENDIDO"));
        assertEquals(400, respuesta.estado(), respuesta.texto());
        assertEquals(0L, jdbc.queryForObject("select count(*) from club_cambios_estado where club_id = ?",
                Long.class, club));
    }

    private JsonNode historial(String recurso, String token) {
        Respuesta respuesta = api.get(recurso + "/historial-estado", token);
        assertEquals(200, respuesta.estado(), respuesta.texto());
        return respuesta.json();
    }

    private String token(Cuenta cuenta) {
        return api.token(cuenta.usuario(), DatosDePrueba.CLAVE);
    }

    private static void exito(Respuesta respuesta) {
        assertTrue(respuesta.exitosa(), respuesta.estado() + ": " + respuesta.texto());
    }
}
