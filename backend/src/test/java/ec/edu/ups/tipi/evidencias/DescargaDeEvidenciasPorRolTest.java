package ec.edu.ups.tipi.evidencias;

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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DescargaDeEvidenciasPorRolTest {

    private static final String MOTIVO_DEL_ROL =
            "Su rol permite consultar los datos de la evidencia, pero no abrir ni descargar su archivo.";
    private static final String MOTIVO_DEL_ENLACE = "La evidencia es un enlace y no tiene un archivo.";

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
    private Escenario escenario;

    @BeforeEach
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
        escenario = crearEscenario();
    }

    @Test
    void coordinadorYConsultaRecibenProhibidoAlPedirElArchivoYNoSeRegistraLaDescarga() {
        for (Cuenta cuenta : List.of(escenario.coordinador(), escenario.consulta())) {
            String token = token(cuenta);
            for (Long evidencia : List.of(escenario.documento(), escenario.fotografia())) {
                long antes = descargasRegistradas(evidencia);
                Respuesta respuesta = api.get("/api/evidencias/" + evidencia + "/archivo", token);
                String caso = cuenta.rol() + " / evidencia " + evidencia;
                assertEquals(403, respuesta.estado(), caso);
                assertTrue(respuesta.tipoContenido().contains("application/problem+json"), caso);
                assertFalse(respuesta.texto().startsWith("%PDF"), caso);
                assertFalse(respuesta.detalle().isBlank(), caso);
                assertEquals(antes, descargasRegistradas(evidencia), caso);
            }
        }
    }

    @Test
    void coordinadorYConsultaVenElDetalleSinRutaDeArchivoYConElMotivoDelRol() {
        for (Cuenta cuenta : List.of(escenario.coordinador(), escenario.consulta())) {
            String token = token(cuenta);
            for (Long evidencia : List.of(escenario.documento(), escenario.fotografia())) {
                Respuesta respuesta = api.get("/api/evidencias/" + evidencia, token);
                String caso = cuenta.rol() + " / evidencia " + evidencia;
                assertEquals(200, respuesta.estado(), caso);
                comprobarSinDescarga(respuesta.json(), caso);
                comprobarSinDatosPersonales(respuesta.texto(), caso);
            }
            JsonNode foto = api.get("/api/evidencias/" + escenario.fotografia(), token).json();
            comprobarEstudianteEnVistaMinima(foto, cuenta.rol());
        }
    }

    @Test
    void coordinadorYConsultaVenLaSesionYElListadoSinEnlacesDeDescarga() {
        for (Cuenta cuenta : List.of(escenario.coordinador(), escenario.consulta())) {
            String token = token(cuenta);
            Respuesta sesion = api.get("/api/actividades/" + escenario.actividad() + "/evidencias", token);
            assertEquals(200, sesion.estado(), cuenta.rol());
            comprobarSinDatosPersonales(sesion.texto(), cuenta.rol());
            comprobarListaSinDescargas(sesion.json().get("evidencias"), cuenta.rol() + " / sesión");

            Respuesta listado = api.get("/api/evidencias?actividadId=" + escenario.actividad() + "&tamano=50", token);
            assertEquals(200, listado.estado(), cuenta.rol());
            comprobarSinDatosPersonales(listado.texto(), cuenta.rol());
            comprobarListaSinDescargas(listado.json().get("contenido"), cuenta.rol() + " / listado");
        }
    }

    @Test
    void losRolesConGestionDescarganElArchivoEnteroYQuedaRegistrado() {
        Map<Long, byte[]> archivos = Map.of(escenario.documento(), escenario.contenidoDocumento(),
                escenario.fotografia(), escenario.contenidoFotografia());
        for (Cuenta cuenta : List.of(escenario.admin(), escenario.responsable(), escenario.docente())) {
            String token = token(cuenta);
            for (Map.Entry<Long, byte[]> archivo : archivos.entrySet()) {
                Long evidencia = archivo.getKey();
                String caso = cuenta.rol() + " / evidencia " + evidencia;

                JsonNode detalle = api.get("/api/evidencias/" + evidencia, token).json();
                assertTrue(detalle.get("descargable").asBoolean(), caso);
                assertEquals("/api/evidencias/" + evidencia + "/archivo", texto(detalle, "descargaUrl"), caso);
                assertNull(texto(detalle, "motivoNoDescargable"), caso);

                long antes = descargasRegistradas(evidencia);
                Respuesta respuesta = api.get("/api/evidencias/" + evidencia + "/archivo", token);
                assertEquals(200, respuesta.estado(), caso);
                assertArrayEquals(archivo.getValue(), respuesta.cuerpo(), caso);
                assertEquals(antes + 1, descargasRegistradas(evidencia), caso);
                assertEquals(cuenta.id(), jdbc.queryForObject("""
                        select usuario_id from auditoria where entidad = 'EVIDENCIA' and entidad_id = ?
                            and accion = 'EVIDENCIA_DESCARGADA'
                        order by id desc limit 1
                        """, Long.class, evidencia), caso);
            }
        }
    }

    @Test
    void unaEvidenciaDeTipoEnlaceSeVeIgualParaElCoordinadorQueParaElAdministrador() {
        JsonNode administrador = api.get("/api/evidencias/" + escenario.enlace(), token(escenario.admin())).json();
        for (Cuenta cuenta : List.of(escenario.coordinador(), escenario.consulta())) {
            Respuesta respuesta = api.get("/api/evidencias/" + escenario.enlace(), token(cuenta));
            assertEquals(200, respuesta.estado(), cuenta.rol());
            JsonNode enlace = respuesta.json();
            assertFalse(enlace.get("descargable").asBoolean(), cuenta.rol());
            assertEquals(MOTIVO_DEL_ENLACE, texto(enlace, "motivoNoDescargable"), cuenta.rol());
            assertNull(texto(enlace, "descargaUrl"), cuenta.rol());
            for (String campo : List.of("url", "descargable", "motivoNoDescargable", "descargaUrl", "titulo", "tipo")) {
                assertEquals(texto(administrador, campo), texto(enlace, campo), cuenta.rol() + " / " + campo);
            }
        }
    }

    @Test
    void unDocenteDeOtraInstitucionNoDescargaElArchivo() {
        Long otraInstitucion = datos.institucion();
        Cuenta ajeno = datos.usuario("DOCENTE", otraInstitucion);
        datos.docente(otraInstitucion, ajeno.id());
        String token = token(ajeno);
        for (Long evidencia : List.of(escenario.documento(), escenario.fotografia())) {
            long antes = descargasRegistradas(evidencia);
            Respuesta respuesta = api.get("/api/evidencias/" + evidencia + "/archivo", token);
            assertTrue(respuesta.estado() == 403 || respuesta.estado() == 404, "evidencia " + evidencia
                    + ": " + respuesta.estado());
            assertFalse(respuesta.texto().startsWith("%PDF"));
            assertEquals(antes, descargasRegistradas(evidencia));
        }
    }

    private void comprobarListaSinDescargas(JsonNode evidencias, String caso) {
        assertNotNull(evidencias, caso);
        int conArchivo = 0;
        for (JsonNode evidencia : evidencias) {
            long id = evidencia.get("id").asLong();
            if (id == escenario.enlace()) {
                assertEquals(MOTIVO_DEL_ENLACE, texto(evidencia, "motivoNoDescargable"), caso);
                assertNull(texto(evidencia, "descargaUrl"), caso);
                continue;
            }
            conArchivo++;
            comprobarSinDescarga(evidencia, caso + " / " + id);
            if (id == escenario.fotografia()) {
                comprobarEstudianteEnVistaMinima(evidencia, caso);
            }
        }
        assertEquals(2, conArchivo, caso);
    }

    private void comprobarSinDescarga(JsonNode evidencia, String caso) {
        assertFalse(evidencia.get("descargable").asBoolean(), caso);
        assertNull(texto(evidencia, "descargaUrl"), caso);
        assertEquals(MOTIVO_DEL_ROL, texto(evidencia, "motivoNoDescargable"), caso);
    }

    private void comprobarEstudianteEnVistaMinima(JsonNode fotografia, String caso) {
        JsonNode estudiantes = fotografia.get("estudiantes");
        assertEquals(1, estudiantes.size(), caso);
        JsonNode estudiante = estudiantes.get(0);
        assertEquals(escenario.codigoEstudiante(), texto(estudiante, "estudianteCodigo"), caso);
        assertTrue(estudiante.get("autorizacionImagenVigente").asBoolean(), caso);
        assertNull(texto(estudiante, "estudianteNombres"), caso);
        assertNull(texto(estudiante, "estudianteApellidos"), caso);
    }

    private void comprobarSinDatosPersonales(String texto, String caso) {
        assertFalse(texto.contains(escenario.nombresEstudiante()), caso);
        assertFalse(texto.contains(escenario.apellidosEstudiante()), caso);
    }

    private long descargasRegistradas(Long evidencia) {
        return jdbc.queryForObject("""
                select count(*) from auditoria where entidad = 'EVIDENCIA' and entidad_id = ?
                    and accion = 'EVIDENCIA_DESCARGADA'
                """, Long.class, evidencia);
    }

    private String token(Cuenta cuenta) {
        return api.token(cuenta.usuario(), DatosDePrueba.CLAVE);
    }

    private static String texto(JsonNode nodo, String campo) {
        JsonNode valor = nodo.get(campo);
        return valor == null || valor.isNull() ? null : valor.asString();
    }

    private Escenario crearEscenario() {
        Long institucion = datos.institucion();
        Integer periodo = datos.periodo();
        Cuenta docente = datos.usuario("DOCENTE", institucion);
        Long docenteId = datos.docente(institucion, docente.id());
        Long club = datos.club(institucion, periodo, docenteId, 20);
        String marca = DatosDePrueba.sufijo();
        String letras = soloLetras(marca);
        Long estudiante = jdbc.queryForObject("""
                insert into estudiantes (nombres, apellidos, institucion_id, curso)
                values (?, ?, ?, 'EGB_9') returning id
                """, Long.class, "Nombre " + letras, "Apellido " + letras, institucion);
        datos.autorizarParticipacion(estudiante, true);
        otorgarUsoDeImagen(estudiante);
        datos.inscripcion(estudiante, club, institucion, periodo);
        Long actividad = jdbc.queryForObject("""
                insert into actividades (club_id, institucion_id, responsable_id, fecha, hora_inicio, hora_fin, tema,
                    objetivo, creado_por)
                values (?, ?, ?, current_date - 3, '10:00', '11:00', ?, 'Medir distancias', 1) returning id
                """, Long.class, club, institucion, docenteId, "Sensores " + marca);
        jdbc.update("""
                update actividades set estado = 'EJECUTADA', resumen_ejecucion = 'Sesión completa',
                    ejecutada_por = 1, fecha_registro_ejecucion = now()
                where id = ?
                """, actividad);

        byte[] pdf = ("%PDF-1.4 informe sintetico " + marca).getBytes(StandardCharsets.UTF_8);
        Long documento = evidenciaConArchivo(actividad, club, institucion, "DOCUMENTO", "informe.pdf",
                "application/pdf", ".pdf", pdf, null);
        byte[] png = ("PNG fotografia sintetica " + marca).getBytes(StandardCharsets.UTF_8);
        Long fotografia = evidenciaConArchivo(actividad, club, institucion, "FOTOGRAFIA", "robot.png",
                "image/png", ".png", png, estudiante);
        Long enlace = jdbc.queryForObject("""
                insert into evidencias (actividad_id, club_id, institucion_id, tipo, titulo, descripcion,
                    fecha_evidencia, url, registrado_por)
                values (?, ?, ?, 'ENLACE', ?, 'Video de la sesión', current_date - 3, ?, 1)
                returning id
                """, Long.class, actividad, club, institucion, "Video " + marca,
                "https://videos.prueba.tipi.test/" + marca);

        Map<String, Object> nombre = jdbc.queryForMap(
                "select codigo_interno, nombres, apellidos from estudiantes where id = ?", estudiante);
        return new Escenario(datos.usuario("ADMIN", null), datos.usuario("COORDINADOR", null),
                datos.usuario("CONSULTA", null), datos.usuario("RESP_INSTITUCIONAL", institucion), docente,
                actividad, documento, fotografia, enlace, pdf, png, (String) nombre.get("codigo_interno"),
                (String) nombre.get("nombres"), (String) nombre.get("apellidos"));
    }

    private static String soloLetras(String marca) {
        StringBuilder letras = new StringBuilder();
        for (char caracter : marca.toCharArray()) {
            letras.append(Character.isDigit(caracter) ? (char) ('q' + caracter - '0') : caracter);
        }
        return letras.toString();
    }

    private void otorgarUsoDeImagen(Long estudiante) {
        String ruta = "autorizaciones/b9/" + UUID.randomUUID() + ".pdf";
        byte[] contenido = ("%PDF-1.4 uso de imagen " + ruta).getBytes(StandardCharsets.UTF_8);
        datos.escribir(ruta, contenido);
        jdbc.update("""
                insert into autorizaciones_estudiante (estudiante_id, tipo, estado, fecha_registro, documento_ruta,
                    documento_nombre, documento_tipo, documento_tamano, documento_hash, documento_subido_en,
                    documento_subido_por, registrado_por)
                values (?, 'USO_IMAGEN', 'OTORGADA', current_date - 40, ?, 'uso-de-imagen.pdf', 'application/pdf',
                    ?, ?, now(), 1, 1)
                """, estudiante, ruta, contenido.length, HexFormat.of().formatHex(DatosDePrueba.sha256(contenido)));
    }

    private Long evidenciaConArchivo(Long actividad, Long club, Long institucion, String tipo, String nombre,
                                     String tipoMime, String extension, byte[] contenido, Long estudiante) {
        String ruta = "evidencias/b9/" + UUID.randomUUID() + extension;
        datos.escribir(ruta, contenido);
        return new TransactionTemplate(transacciones).execute(estado -> {
            Long id = jdbc.queryForObject("""
                    insert into evidencias (actividad_id, club_id, institucion_id, tipo, titulo, descripcion,
                        fecha_evidencia, archivo_ruta, archivo_nombre, archivo_tipo, archivo_tamano, archivo_hash,
                        registrado_por)
                    values (?, ?, ?, ?, ?, 'Evidencia de la sesión', current_date - 3, ?, ?, ?, ?, ?, 1)
                    returning id
                    """, Long.class, actividad, club, institucion, tipo, "Evidencia " + nombre, ruta, nombre,
                    tipoMime, contenido.length, DatosDePrueba.sha256Hex(contenido));
            if (estudiante != null) {
                jdbc.update("insert into evidencia_estudiantes (evidencia_id, estudiante_id) values (?, ?)",
                        id, estudiante);
            }
            return id;
        });
    }

    private record Escenario(Cuenta admin, Cuenta coordinador, Cuenta consulta, Cuenta responsable, Cuenta docente,
                             Long actividad, Long documento, Long fotografia, Long enlace,
                             byte[] contenidoDocumento, byte[] contenidoFotografia, String codigoEstudiante,
                             String nombresEstudiante, String apellidosEstudiante) {
    }
}
