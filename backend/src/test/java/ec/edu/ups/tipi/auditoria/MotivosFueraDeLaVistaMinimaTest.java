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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MotivosFueraDeLaVistaMinimaTest {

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
    void lasCorreccionesDeAsistenciaNoLlevanMotivoEnLaVistaMinima() {
        Long institucion = datos.institucion();
        Integer periodo = datos.periodo();
        Cuenta docente = datos.usuario("DOCENTE", institucion);
        Long docenteId = datos.docente(institucion, docente.id());
        Long club = datos.club(institucion, periodo, docenteId, 20);
        Long estudiante = datos.estudianteAutorizado(institucion);
        datos.inscripcion(estudiante, club, institucion, periodo);
        Long actividad = actividadEjecutada(club, institucion, docenteId);
        String marca = "Lucrecia " + DatosDePrueba.sufijo();
        String tokenDocente = token(docente);
        exito(api.put("/api/actividades/" + actividad + "/asistencia", tokenDocente,
                Map.of("registros", List.of(Map.of("estudianteId", estudiante, "estado", "PRESENTE")))));
        exito(api.put("/api/actividades/" + actividad + "/asistencia", tokenDocente,
                Map.of("registros", List.of(Map.of("estudianteId", estudiante, "estado", "AUSENTE")),
                        "motivoCorreccion", "Corrección pedida por " + marca)));

        String ruta = "/api/actividades/" + actividad + "/asistencia/correcciones";
        for (String rol : List.of("COORDINADOR", "CONSULTA")) {
            Respuesta respuesta = api.get(ruta, token(datos.usuario(rol, null)));
            assertEquals(200, respuesta.estado(), rol + ": " + respuesta.texto());
            JsonNode correccion = respuesta.json().get(0);
            assertFalse(correccion.has("motivo"), rol + ": " + respuesta.texto());
            assertFalse(respuesta.texto().contains(marca), rol + ": " + respuesta.texto());
            assertEquals("PRESENTE", correccion.get("estadoAnterior").asString());
            assertEquals("AUSENTE", correccion.get("estadoNuevo").asString());
            assertTrue(correccion.has("fecha") && correccion.has("corregidoPorNombre"), respuesta.texto());
        }
        Map<String, String> conMotivo = new LinkedHashMap<>();
        conMotivo.put("ADMIN", token(datos.usuario("ADMIN", null)));
        conMotivo.put("RESP_INSTITUCIONAL", token(datos.usuario("RESP_INSTITUCIONAL", institucion)));
        conMotivo.put("DOCENTE", tokenDocente);
        conMotivo.forEach((rol, token) -> {
            Respuesta respuesta = api.get(ruta, token);
            assertEquals(200, respuesta.estado(), rol + ": " + respuesta.texto());
            assertEquals("Corrección pedida por " + marca, respuesta.json().get(0).get("motivo").asString(), rol);
        });
    }

    @Test
    void losMotivosDeCancelacionAnulacionYReprogramacionNoLleganALaVistaMinima() {
        Long institucion = datos.institucion();
        Integer periodo = datos.periodo();
        Cuenta docente = datos.usuario("DOCENTE", institucion);
        Long docenteId = datos.docente(institucion, docente.id());
        Long club = datos.club(institucion, periodo, docenteId, 20);
        Cuenta admin = datos.usuario("ADMIN", null);
        String tokenAdmin = token(admin);
        String marca = "Leonor " + DatosDePrueba.sufijo();

        Long cancelada = actividadPlanificada(club, institucion, docenteId, 5);
        Long reprogramada = actividadPlanificada(club, institucion, docenteId, 8);
        jdbc.update("""
                with contexto as (
                    select set_config('tipi.motivo_reprogramacion', ?, true),
                           set_config('tipi.usuario_id', ?, true))
                update actividades set fecha = fecha + 1 from contexto where id = ?
                """, "Reprogramada por la cita de " + marca, String.valueOf(admin.id()), reprogramada);
        Long proyecto = jdbc.queryForObject("""
                insert into proyectos (club_id, institucion_id, docente_id, tipo, titulo, objetivo, fecha_inicio,
                    creado_por)
                values (?, ?, ?, 'PROTOTIPO', ?, 'Seguir una línea', current_date - 10, 1) returning id
                """, Long.class, club, institucion, docenteId, "Proyecto " + DatosDePrueba.sufijo());
        Long avance = jdbc.queryForObject("""
                insert into avances (club_id, institucion_id, alcance, fecha, resultados, registrado_por)
                values (?, ?, 'CLUB', current_date - 2, 'Resultados de la sesión', 1) returning id
                """, Long.class, club, institucion);

        exito(api.patch("/api/actividades/" + cancelada + "/cancelacion", tokenAdmin,
                Map.of("motivo", "Cancelada por el duelo de " + marca)));
        exito(api.post("/api/proyectos/" + proyecto + "/cancelacion", tokenAdmin,
                Map.of("motivo", "Cancelado por el retiro de " + marca)));
        exito(api.post("/api/avances/" + avance + "/anulacion", tokenAdmin,
                Map.of("motivo", "Anulado porque nombraba a " + marca)));

        Map<String, String> rutas = new LinkedHashMap<>();
        rutas.put("actividad", "/api/actividades/" + cancelada);
        rutas.put("lista de actividades", "/api/actividades?clubId=" + club + "&tamano=50");
        rutas.put("reprogramaciones", "/api/actividades/" + reprogramada + "/reprogramaciones");
        rutas.put("seguimiento", "/api/seguimiento/clubes/" + club);
        rutas.put("proyecto", "/api/proyectos/" + proyecto);
        rutas.put("avance", "/api/avances/" + avance);

        for (String rol : List.of("COORDINADOR", "CONSULTA")) {
            String token = token(datos.usuario(rol, null));
            rutas.forEach((nombre, ruta) -> {
                Respuesta respuesta = api.get(ruta, token);
                assertEquals(200, respuesta.estado(), rol + " / " + nombre + ": " + respuesta.texto());
                assertFalse(respuesta.texto().contains(marca), rol + " / " + nombre + ": " + respuesta.texto());
            });
        }
        Map<String, String> tokens = Map.of("ADMIN", tokenAdmin, "DOCENTE", token(docente),
                "RESP_INSTITUCIONAL", token(datos.usuario("RESP_INSTITUCIONAL", institucion)));
        tokens.forEach((rol, token) -> rutas.forEach((nombre, ruta) -> {
            Respuesta respuesta = api.get(ruta, token);
            assertEquals(200, respuesta.estado(), rol + " / " + nombre + ": " + respuesta.texto());
            assertTrue(respuesta.texto().contains(marca), rol + " / " + nombre + ": " + respuesta.texto());
        }));
    }

    private Long actividadEjecutada(Long club, Long institucion, Long docente) {
        Long actividad = jdbc.queryForObject("""
                insert into actividades (club_id, institucion_id, responsable_id, fecha, hora_inicio, hora_fin, tema,
                    objetivo, creado_por)
                values (?, ?, ?, current_date - 2, '10:00', '11:00', 'Sensores', 'Medir distancias', 1) returning id
                """, Long.class, club, institucion, docente);
        jdbc.update("""
                update actividades set estado = 'EJECUTADA', resumen_ejecucion = 'Sesión completa',
                    ejecutada_por = 1, fecha_registro_ejecucion = now()
                where id = ?
                """, actividad);
        return actividad;
    }

    private Long actividadPlanificada(Long club, Long institucion, Long docente, int dias) {
        return jdbc.queryForObject("""
                insert into actividades (club_id, institucion_id, responsable_id, fecha, hora_inicio, hora_fin, tema,
                    objetivo, creado_por)
                values (?, ?, ?, current_date + ?, '10:00', '11:00', 'Motores', 'Armar motores', 1) returning id
                """, Long.class, club, institucion, docente, dias);
    }

    private String token(Cuenta cuenta) {
        return api.token(cuenta.usuario(), DatosDePrueba.CLAVE);
    }

    private static void exito(Respuesta respuesta) {
        assertTrue(respuesta.exitosa(), respuesta.estado() + ": " + respuesta.texto());
    }
}
