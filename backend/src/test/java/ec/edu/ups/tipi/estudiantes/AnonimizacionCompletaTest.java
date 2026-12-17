package ec.edu.ups.tipi.estudiantes;

import ec.edu.ups.tipi.apoyo.ClienteApi;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.DatosDePrueba.Cuenta;
import ec.edu.ups.tipi.apoyo.Respuesta;
import ec.edu.ups.tipi.estudiantes.EscenarioDeAnonimizacion.Datos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static ec.edu.ups.tipi.estudiantes.EscenarioDeAnonimizacion.TEXTO_RETIRADO;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AnonimizacionCompletaTest {

    private static final String MOTIVO = "Solicitud del representante legal";
    private static final String ARCHIVO_ELIMINADO =
            "El archivo se eliminó al anonimizar a un estudiante que aparecía en la fotografía.";
    private static final List<String> NOMBRE_PLEGADO = List.of("valentina", "quinonez");

    @LocalServerPort
    private int puerto;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder codificador;

    @Autowired
    private PlatformTransactionManager transacciones;

    @Value("${tipi.storage.directorio}")
    private String directorio;

    private DatosDePrueba datos;
    private ClienteApi api;
    private EscenarioDeAnonimizacion escenarios;

    @BeforeEach
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
        escenarios = new EscenarioDeAnonimizacion(datos, transacciones);
    }

    @Test
    void eliminaSusFotografiasRetiraSusTextosYCambiaSuNombrePorSuCodigoSinAlterarLasCifras() throws Exception {
        Datos e = escenarios.crear(false, false);
        Cuenta admin = datos.usuario("ADMIN", null);
        Cuenta coordinador = datos.usuario("COORDINADOR", null);
        Cuenta consulta = datos.usuario("CONSULTA", null);
        Cuenta responsable = datos.usuario("RESP_INSTITUCIONAL", e.institucion());
        Map<String, String> tokens = new LinkedHashMap<>();
        tokens.put("ADMIN", token(admin));
        tokens.put("DOCENTE", token(e.docente()));
        tokens.put("COORDINADOR", token(coordinador));

        Map<String, String> antes = vistas(e, tokens);
        for (String rol : List.of("ADMIN", "DOCENTE")) {
            assertTrue(antes.entrySet().stream().anyMatch(v -> v.getKey().startsWith(rol) && nombra(v.getValue())),
                    "Sin anonimizar, las respuestas de " + rol + " nombran al estudiante");
        }
        String publicasAntes = cifras(api.get("/api/publico/estadisticas", null));
        String panelAntes = cifras(api.get("/api/panel/resumen", tokens.get("ADMIN")));
        String panelDeLaInstitucionAntes = cifras(api.get("/api/panel/resumen", token(responsable)));

        Respuesta anonimizacion = api.post("/api/estudiantes/" + e.estudiante() + "/anonimizar", token(responsable),
                Map.of("motivo", MOTIVO));
        assertEquals(200, anonimizacion.estado(), anonimizacion.texto());
        JsonNode cifras = anonimizacion.json();
        assertTrue(cifras.get("estudiante").get("anonimizado").asBoolean());
        assertEquals(2, cifras.get("fotografiasEliminadas").asInt());
        assertEquals(2, cifras.get("documentosDeAutorizacionEliminados").asInt());
        assertTrue(cifras.get("textosPropiosRetirados").asInt() >= 3);
        assertTrue(cifras.get("textosCompartidosCorregidos").asInt() >= 8);
        assertEquals(0, cifras.get("textosPorRevisar").size());

        assertFalse(Files.exists(e.fotoPropia().archivo()));
        assertFalse(Files.exists(e.fotoCompartida().archivo()));
        assertTrue(Files.exists(e.documento().archivo()));
        assertFalse(Files.exists(e.autorizacion()));
        assertFalse(Files.exists(e.usoDeImagen()));

        Map<String, Object> foto = jdbc.queryForMap("""
                select estado, archivo_ruta, archivo_nombre, archivo_hash, archivo_eliminado_en, titulo, descripcion
                from evidencias where id = ?
                """, e.fotoPropia().id());
        assertEquals("ACTIVA", foto.get("estado"));
        assertNull(foto.get("archivo_ruta"));
        assertEquals("fotografia-eliminada.png", foto.get("archivo_nombre"));
        assertNotNull(foto.get("archivo_hash"));
        assertNotNull(foto.get("archivo_eliminado_en"));
        assertEquals(e.codigo() + " con el robot", foto.get("titulo"));
        assertEquals(e.codigo() + " arma el robot", foto.get("descripcion"));
        assertEquals("fotografia-eliminada.jpg", texto("select archivo_nombre from evidencias where id = ?",
                e.fotoCompartida().id()));
        assertEquals(e.codigo() + " y Mateo Cedeño en la feria",
                texto("select descripcion from evidencias where id = ?", e.fotoCompartida().id()));
        assertEquals("informe-" + e.codigo() + ".pdf",
                texto("select archivo_nombre from evidencias where id = ?", e.documento().id()));
        assertEquals(e.documento().ruta(), texto("select archivo_ruta from evidencias where id = ?",
                e.documento().id()));

        Map<String, Object> asistencia = jdbc.queryForMap(
                "select observacion, motivo_correccion from asistencias where id = ?", e.asistencia());
        assertEquals(TEXTO_RETIRADO, asistencia.get("observacion"));
        assertEquals(TEXTO_RETIRADO, asistencia.get("motivo_correccion"));
        for (Map<String, Object> correccion : jdbc.queryForList("""
                select observacion_anterior, observacion_nueva, motivo from asistencia_correcciones
                where asistencia_id = ?
                """, e.asistencia())) {
            assertEquals(TEXTO_RETIRADO, correccion.get("observacion_anterior"));
            assertEquals(TEXTO_RETIRADO, correccion.get("observacion_nueva"));
            assertEquals(TEXTO_RETIRADO, correccion.get("motivo"));
        }
        assertEquals(1L, jdbc.queryForObject("select count(*) from asistencia_correcciones where asistencia_id = ?",
                Long.class, e.asistencia()));
        assertEquals("Trabajó con " + e.codigo(),
                texto("select observacion from asistencias where id = ?", e.asistenciaCompanero()));
        Map<String, Object> avance = jdbc.queryForMap("select resultados, logros, dificultades from avances where id = ?",
                e.avancePropio());
        assertEquals(TEXTO_RETIRADO, avance.get("resultados"));
        assertEquals(TEXTO_RETIRADO, avance.get("logros"));
        assertNull(avance.get("dificultades"));
        assertEquals(e.codigo() + " y Mateo Cedeño ganaron la prueba",
                texto("select resultados from avances where id = ?", e.avanceDelClub()));
        assertEquals("Prototipo diseñado por " + e.codigo() + " con apoyo de Mateo Cedeño",
                texto("select descripcion from proyectos where id = ?", e.proyecto()));
        assertEquals(e.codigo() + " lideró el equipo junto a Mateo Cedeño.",
                texto("select observaciones from actividades where id = ?", e.actividad()));
        assertEquals("Cierre tras el egreso de " + e.codigo(),
                texto("select motivo from club_cambios_estado where club_id = ? and estado_nuevo = 'CERRADO'",
                        e.club()));
        assertEquals(e.codigo() + " y Mateo Cedeño cambiaron de horario", texto("""
                select h.motivo from curso_cambios_estado h join cursos c on c.id = h.curso_id
                where c.club_id = ? and h.estado_nuevo = 'CANCELADO'
                """, e.club()));

        Map<String, String> despues = vistas(e, tokens);
        for (Map.Entry<String, String> vista : despues.entrySet()) {
            assertFalse(nombra(vista.getValue()), "Tras anonimizar, " + vista.getKey() + " ya no nombra al estudiante");
        }
        assertTrue(despues.get("ADMIN proyecto").contains("Mateo Cedeño"));

        for (String rol : List.of("ADMIN", "DOCENTE")) {
            JsonNode evidencia = api.get("/api/evidencias/" + e.fotoPropia().id(), tokens.get(rol)).json();
            assertFalse(evidencia.get("descargable").asBoolean(), rol);
            assertEquals(ARCHIVO_ELIMINADO, evidencia.get("motivoNoDescargable").asString(), rol);
            assertTrue(evidencia.get("descargaUrl") == null || evidencia.get("descargaUrl").isNull(), rol);
            assertNotNull(evidencia.get("archivoEliminadoEn").asString(), rol);
            Respuesta descarga = api.get("/api/evidencias/" + e.fotoPropia().id() + "/archivo", tokens.get(rol));
            assertEquals(410, descarga.estado(), rol);
            assertTrue(descarga.tipoContenido().contains("application/problem+json"), rol);
            assertTrue(descarga.detalle().startsWith(ARCHIVO_ELIMINADO), rol);
            assertEquals(200, api.get("/api/evidencias/" + e.documento().id() + "/archivo", tokens.get(rol)).estado(),
                    rol);
        }
        JsonNode vistaMinima = api.get("/api/evidencias/" + e.fotoCompartida().id(), tokens.get("COORDINADOR")).json();
        assertEquals(ARCHIVO_ELIMINADO, vistaMinima.get("motivoNoDescargable").asString());

        assertEquals(publicasAntes, cifras(api.get("/api/publico/estadisticas", null)));
        assertEquals(panelAntes, cifras(api.get("/api/panel/resumen", tokens.get("ADMIN"))));
        assertEquals(panelDeLaInstitucionAntes, cifras(api.get("/api/panel/resumen", token(responsable))));

        for (Cuenta lector : List.of(admin, consulta)) {
            Respuesta auditoria = api.get("/api/auditoria?accion=ESTUDIANTE_ANONIMIZADO&entidadId=" + e.estudiante(),
                    token(lector));
            assertEquals(200, auditoria.estado(), auditoria.texto());
            String detalle = auditoria.json().get("contenido").get(0).get("detalle").asString();
            assertFalse(detalle.contains(MOTIVO), lector.rol());
            assertTrue(detalle.contains("fotografías eliminadas=2"), detalle);
            assertTrue(detalle.contains("textos por revisar=0"), detalle);
            assertFalse(nombra(detalle), lector.rol());
        }

        Respuesta repetida = api.post("/api/estudiantes/" + e.estudiante() + "/anonimizar", token(responsable),
                Map.of("motivo", MOTIVO));
        assertEquals(409, repetida.estado());
    }

    @Test
    void noReemplazaElNombreQueTambienCubreAOtraPersonaNiElNombreDePilaSoloYLoDejaPorRevisar() {
        Datos e = escenarios.crear(true, false);
        Cuenta admin = datos.usuario("ADMIN", null);

        Respuesta anonimizacion = api.post("/api/estudiantes/" + e.estudiante() + "/anonimizar", token(admin),
                Map.of("motivo", MOTIVO));
        assertEquals(200, anonimizacion.estado(), anonimizacion.texto());

        List<String> porRevisar = new ArrayList<>();
        anonimizacion.json().get("textosPorRevisar").forEach(t -> porRevisar.add(
                t.get("tabla").asString() + "#" + t.get("id").asLong() + "." + t.get("columna").asString()));
        assertTrue(porRevisar.contains("actividades#" + e.actividad() + ".observaciones"), porRevisar.toString());
        assertTrue(porRevisar.contains("evidencias#" + e.fotoPropia().id() + ".titulo"), porRevisar.toString());
        assertEquals("Valentina Quiñónez lideró el equipo junto a Mateo Cedeño.",
                texto("select observaciones from actividades where id = ?", e.actividad()));
        assertEquals("Trabajó con " + e.codigo() + " y luego con Valentina",
                texto("select observacion from asistencias where id = ?", e.asistenciaCompanero()));
        assertEquals("Prototipo diseñado por " + e.codigo() + " con apoyo de Mateo Cedeño",
                texto("select descripcion from proyectos where id = ?", e.proyecto()));
        assertEquals(TEXTO_RETIRADO, texto("select observacion from asistencias where id = ?", e.asistencia()));

        Respuesta auditoria = api.get("/api/auditoria?accion=ESTUDIANTE_ANONIMIZADO&entidadId=" + e.estudiante(),
                token(admin));
        String detalle = auditoria.json().get("contenido").get(0).get("detalle").asString();
        assertTrue(detalle.contains("actividades#" + e.actividad() + ".observaciones"), detalle);
    }

    @Test
    void soloElAdministradorYElResponsableDeSuInstitucionAnonimizanYElRechazoNoCambiaNada() {
        Datos e = escenarios.crear(false, false);
        Long otraInstitucion = datos.institucion();
        List<Cuenta> sinPermiso = List.of(e.docente(), datos.usuario("COORDINADOR", null),
                datos.usuario("CONSULTA", null), datos.usuario("RESP_INSTITUCIONAL", otraInstitucion));
        for (Cuenta cuenta : sinPermiso) {
            Respuesta respuesta = api.post("/api/estudiantes/" + e.estudiante() + "/anonimizar", token(cuenta),
                    Map.of("motivo", MOTIVO));
            assertEquals(403, respuesta.estado(), cuenta.rol() + ": " + respuesta.texto());
        }
        comprobarSinCambios(e);
    }

    @Test
    void conUnaSolicitudAbiertaOUnMotivoConSuNombreNoEliminaArchivosNiCambiaTextos() {
        Datos e = escenarios.crear(false, true);
        Cuenta admin = datos.usuario("ADMIN", null);

        Respuesta conSolicitud = api.post("/api/estudiantes/" + e.estudiante() + "/anonimizar", token(admin),
                Map.of("motivo", MOTIVO));
        assertEquals(409, conSolicitud.estado(), conSolicitud.texto());
        comprobarSinCambios(e);

        jdbc.update("""
                update solicitudes_inscripcion set estado = 'CANCELADA', fecha_resolucion = now(), resuelto_por = 1,
                    observacion_resolucion = 'Cancelada por la familia'
                where estudiante_id = ?
                """, e.estudiante());
        Respuesta conNombre = api.post("/api/estudiantes/" + e.estudiante() + "/anonimizar", token(admin),
                Map.of("motivo", "La familia de Quiñónez pidió retirar sus datos"));
        assertEquals(400, conNombre.estado(), conNombre.texto());
        assertTrue(conNombre.detalle().contains("no debe incluir"), conNombre.detalle());
        comprobarSinCambios(e);
    }

    private void comprobarSinCambios(Datos e) {
        assertTrue(Files.exists(e.fotoPropia().archivo()));
        assertTrue(Files.exists(e.fotoCompartida().archivo()));
        assertTrue(Files.exists(e.autorizacion()));
        assertFalse(jdbc.queryForObject("select anonimizado from estudiantes where id = ?", Boolean.class,
                e.estudiante()));
        assertEquals(e.fotoPropia().ruta(), texto("select archivo_ruta from evidencias where id = ?",
                e.fotoPropia().id()));
        assertEquals("Llegó a tiempo", texto("select observacion from asistencias where id = ?", e.asistencia()));
        assertEquals("Valentina armó el sensor ultrasónico",
                texto("select resultados from avances where id = ?", e.avancePropio()));
        assertEquals("Valentina Quiñónez lideró el equipo junto a Mateo Cedeño.",
                texto("select observaciones from actividades where id = ?", e.actividad()));
    }

    private Map<String, String> vistas(Datos e, Map<String, String> tokens) {
        Map<String, String> vistas = new LinkedHashMap<>();
        for (Map.Entry<String, String> token : tokens.entrySet()) {
            String rol = token.getKey();
            Map<String, String> rutas = new LinkedHashMap<>();
            rutas.put("foto propia", "/api/evidencias/" + e.fotoPropia().id());
            rutas.put("foto compartida", "/api/evidencias/" + e.fotoCompartida().id());
            rutas.put("documento", "/api/evidencias/" + e.documento().id());
            rutas.put("evidencias de la sesión", "/api/actividades/" + e.actividad() + "/evidencias");
            rutas.put("actividad", "/api/actividades/" + e.actividad());
            rutas.put("asistencia", "/api/actividades/" + e.actividad() + "/asistencia");
            rutas.put("correcciones", "/api/actividades/" + e.actividad() + "/asistencia/correcciones");
            rutas.put("avance propio", "/api/avances/" + e.avancePropio());
            rutas.put("avance del club", "/api/avances/" + e.avanceDelClub());
            rutas.put("proyecto", "/api/proyectos/" + e.proyecto());
            rutas.put("historial del club", "/api/clubes/" + e.club() + "/historial-estado");
            for (Map.Entry<String, String> ruta : rutas.entrySet()) {
                Respuesta respuesta = api.get(ruta.getValue(), token.getValue());
                if (!"COORDINADOR".equals(rol)) {
                    assertEquals(200, respuesta.estado(), rol + " / " + ruta.getKey() + ": " + respuesta.texto());
                }
                if (respuesta.estado() == 200) {
                    vistas.put(rol + " " + ruta.getKey(), respuesta.texto());
                }
            }
        }
        return vistas;
    }

    private static String cifras(Respuesta respuesta) {
        assertEquals(200, respuesta.estado(), respuesta.texto());
        JsonNode cifras = respuesta.json();
        if (cifras instanceof ObjectNode objeto) {
            objeto.remove("generadoEn");
        }
        return cifras.toString();
    }

    private static boolean nombra(String texto) {
        String plegado = BuscadorDeNombre.plegar(texto);
        return NOMBRE_PLEGADO.stream().anyMatch(plegado::contains);
    }

    private String texto(String sql, Long id) {
        return jdbc.queryForObject(sql, String.class, id);
    }

    private String token(Cuenta cuenta) {
        return api.token(cuenta.usuario(), DatosDePrueba.CLAVE);
    }
}
