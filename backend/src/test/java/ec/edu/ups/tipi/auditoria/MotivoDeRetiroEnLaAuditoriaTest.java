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

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MotivoDeRetiroEnLaAuditoriaTest {

    private static final String ACCION = "EVIDENCIA_RETIRADA";
    private static final String MOTIVO_RESERVADO = "motivo=(reservado)";
    private static final String MOTIVO_REGISTRADO = "motivo registrado";
    private static final List<String> CAMPOS_DEL_REGISTRO =
            List.of("id", "fecha", "usuarioId", "identificador", "accion", "entidad", "entidadId", "ip");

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
    private Escenario escenario;

    @BeforeEach
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
        escenario = crearEscenario();
    }

    @Test
    void elAdministradorLeeQueElMotivoDelRetiroQuedoRegistradoSinGuardarSuTexto() {
        String motivo = "Se retiró porque aparece " + escenario.estudianteInventado();
        retirar(escenario.fotografia(), motivo);

        JsonNode registro = registroDelRetiro(escenario.fotografia(), escenario.admin());
        assertEquals(detalleGuardado(escenario.fotografia()), texto(registro, "detalle"));
        assertTrue(texto(registro, "detalle").endsWith("; " + MOTIVO_REGISTRADO));
        assertFalse(texto(registro, "detalle").contains(motivo));
        assertTrue(texto(registro, "detalle").contains("sha256=" + escenario.huellaFotografia()));
    }

    @Test
    void consultaLeeElRetiroSinElMotivoYConservaActividadTipoYHuella() {
        String motivo = "Se retiró porque aparece " + escenario.estudianteInventado();
        retirar(escenario.fotografia(), motivo);

        JsonNode delAdministrador = registroDelRetiro(escenario.fotografia(), escenario.admin());
        Respuesta respuesta = lecturaDelRetiro(escenario.fotografia(), escenario.consulta());
        assertEquals(200, respuesta.estado(), respuesta.texto());
        JsonNode registro = unicoRegistro(respuesta);

        assertEquals("actividadId=" + escenario.actividad() + "; tipo=FOTOGRAFIA; sha256="
                + escenario.huellaFotografia() + "; archivo eliminado del repositorio; " + MOTIVO_REGISTRADO,
                texto(registro, "detalle"));
        for (String campo : CAMPOS_DEL_REGISTRO) {
            assertEquals(texto(delAdministrador, campo), texto(registro, campo), campo);
        }
        assertFalse(respuesta.texto().contains(escenario.nombres()));
        assertFalse(respuesta.texto().contains(escenario.apellidos()));
        assertTrue(detalleGuardado(escenario.fotografia()).endsWith("; " + MOTIVO_REGISTRADO));
        assertFalse(detalleGuardado(escenario.fotografia()).contains(motivo));
    }

    @Test
    void unMotivoConPuntoYComaEIgualNoSeGuardaEnLaAuditoria() {
        String motivo = "Aparece " + escenario.estudianteInventado() + "; tipo=FOTOGRAFIA; nota=revisar=" +
                escenario.apellidos();
        retirar(escenario.enlace(), motivo);

        JsonNode delAdministrador = registroDelRetiro(escenario.enlace(), escenario.admin());
        assertEquals("actividadId=" + escenario.actividad() + "; tipo=ENLACE; " + MOTIVO_REGISTRADO,
                texto(delAdministrador, "detalle"));

        Respuesta respuesta = lecturaDelRetiro(escenario.enlace(), escenario.consulta());
        assertEquals(200, respuesta.estado(), respuesta.texto());
        assertEquals("actividadId=" + escenario.actividad() + "; tipo=ENLACE; " + MOTIVO_REGISTRADO,
                texto(unicoRegistro(respuesta), "detalle"));
        assertFalse(respuesta.texto().contains(escenario.nombres()));
        assertFalse(respuesta.texto().contains(escenario.apellidos()));
        assertFalse(respuesta.texto().contains("revisar"));
    }

    @Test
    void unRegistroAntiguoConElMotivoEnOtraPosicionQuedaReservadoDesdeElMotivoParaConsulta() {
        String antiguo = "tipo=DOCUMENTO; comentario=sin motivo=registrado; motivo=Aparece "
                + escenario.estudianteInventado() + "; actividadId=" + escenario.actividad();
        Long entidadId = registroAntiguo(ACCION, "EVIDENCIA", antiguo);

        JsonNode delAdministrador = unicoRegistro(api.get(rutaDelRetiro(entidadId), token(escenario.admin())));
        assertEquals(antiguo, texto(delAdministrador, "detalle"));

        Respuesta respuesta = api.get(rutaDelRetiro(entidadId), token(escenario.consulta()));
        assertEquals(200, respuesta.estado(), respuesta.texto());
        assertEquals("tipo=DOCUMENTO; comentario=sin motivo=registrado; " + MOTIVO_RESERVADO,
                texto(unicoRegistro(respuesta), "detalle"));
        assertFalse(respuesta.texto().contains(escenario.nombres()));
    }

    @Test
    void losRegistrosAntiguosDeAccionesConMotivoQuedanReservadosYLosDeOtrasAccionesSeLeenSinCambios() {
        String detalle = "actividadId=" + escenario.actividad() + "; motivo=Lluvia en la sede "
                + escenario.apellidos();
        Long cancelada = registroAntiguo("ACTIVIDAD_CANCELADA", "ACTIVIDAD", detalle);
        Respuesta respuesta = api.get("/api/auditoria?accion=ACTIVIDAD_CANCELADA&entidadId=" + cancelada,
                token(escenario.consulta()));
        assertEquals(200, respuesta.estado(), respuesta.texto());
        assertEquals("actividadId=" + escenario.actividad() + "; " + MOTIVO_RESERVADO,
                texto(unicoRegistro(respuesta), "detalle"));

        Long ejecutada = registroAntiguo("ACTIVIDAD_EJECUTADA", "ACTIVIDAD", detalle);
        Respuesta otra = api.get("/api/auditoria?accion=ACTIVIDAD_EJECUTADA&entidadId=" + ejecutada,
                token(escenario.consulta()));
        assertEquals(200, otra.estado(), otra.texto());
        assertEquals(detalle, texto(unicoRegistro(otra), "detalle"));
    }

    @Test
    void coordinadorResponsableYDocenteRecibenProhibidoAlLeerLaAuditoriaDelRetiro() {
        retirar(escenario.fotografia(), "Se retiró porque aparece " + escenario.estudianteInventado());
        for (Cuenta cuenta : List.of(escenario.coordinador(), escenario.responsable(), escenario.docente())) {
            Respuesta respuesta = lecturaDelRetiro(escenario.fotografia(), cuenta);
            assertEquals(403, respuesta.estado(), cuenta.rol());
            assertFalse(respuesta.texto().contains(escenario.nombres()), cuenta.rol());
            assertFalse(respuesta.texto().contains(escenario.huellaFotografia()), cuenta.rol());
        }
    }

    private void retirar(Long evidencia, String motivo) {
        Respuesta respuesta = api.post("/api/evidencias/" + evidencia + "/retiro", token(escenario.docente()),
                Map.of("motivo", motivo));
        assertEquals(200, respuesta.estado(), respuesta.texto());
    }

    private JsonNode registroDelRetiro(Long evidencia, Cuenta cuenta) {
        Respuesta respuesta = lecturaDelRetiro(evidencia, cuenta);
        assertEquals(200, respuesta.estado(), respuesta.texto());
        return unicoRegistro(respuesta);
    }

    private Respuesta lecturaDelRetiro(Long evidencia, Cuenta cuenta) {
        return api.get(rutaDelRetiro(evidencia), token(cuenta));
    }

    private static String rutaDelRetiro(Long entidadId) {
        return "/api/auditoria?accion=" + ACCION + "&entidadId=" + entidadId;
    }

    private static JsonNode unicoRegistro(Respuesta respuesta) {
        JsonNode contenido = respuesta.json().get("contenido");
        assertNotNull(contenido, respuesta.texto());
        assertEquals(1, contenido.size(), respuesta.texto());
        return contenido.get(0);
    }

    private String detalleGuardado(Long evidencia) {
        return jdbc.queryForObject("""
                select detalle from auditoria where accion = ? and entidad = 'EVIDENCIA' and entidad_id = ?
                """, String.class, ACCION, evidencia);
    }

    private Long registroAntiguo(String accion, String entidad, String detalle) {
        Long entidadId = jdbc.queryForObject("select coalesce(max(id), 0) + 1000000 from auditoria", Long.class);
        jdbc.update("""
                insert into auditoria (usuario_id, identificador, accion, entidad, entidad_id, detalle, fecha)
                values (?, ?, ?, ?, ?, ?, now() - interval '400 days')
                """, escenario.docente().id(), escenario.docente().usuario(), accion, entidad, entidadId, detalle);
        return entidadId;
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
        Long actividad = jdbc.queryForObject("""
                insert into actividades (club_id, institucion_id, responsable_id, fecha, hora_inicio, hora_fin, tema,
                    objetivo, creado_por)
                values (?, ?, ?, current_date - 2, '10:00', '11:00', ?, 'Armar el robot', 1) returning id
                """, Long.class, club, institucion, docenteId, "Robots " + marca);
        jdbc.update("""
                update actividades set estado = 'EJECUTADA', resumen_ejecucion = 'Sesión completa',
                    ejecutada_por = 1, fecha_registro_ejecucion = now()
                where id = ?
                """, actividad);

        byte[] png = ("PNG fotografia del retiro " + marca).getBytes(StandardCharsets.UTF_8);
        String ruta = "evidencias/b12c/" + UUID.randomUUID() + ".png";
        datos.escribir(ruta, png);
        String huella = DatosDePrueba.sha256Hex(png);
        Long fotografia = jdbc.queryForObject("""
                insert into evidencias (actividad_id, club_id, institucion_id, tipo, titulo, descripcion,
                    fecha_evidencia, archivo_ruta, archivo_nombre, archivo_tipo, archivo_tamano, archivo_hash,
                    sin_estudiantes_identificables, registrado_por)
                values (?, ?, ?, 'FOTOGRAFIA', ?, 'Foto del taller', current_date - 2, ?, 'taller.png',
                    'image/png', ?, ?, true, 1)
                returning id
                """, Long.class, actividad, club, institucion, "Foto " + marca, ruta, png.length, huella);
        Long enlace = jdbc.queryForObject("""
                insert into evidencias (actividad_id, club_id, institucion_id, tipo, titulo, descripcion,
                    fecha_evidencia, url, registrado_por)
                values (?, ?, ?, 'ENLACE', ?, 'Video del taller', current_date - 2, ?, 1)
                returning id
                """, Long.class, actividad, club, institucion, "Video " + marca,
                "https://videos.prueba.tipi.test/" + marca);

        return new Escenario(datos.usuario("ADMIN", null), datos.usuario("COORDINADOR", null),
                datos.usuario("CONSULTA", null), datos.usuario("RESP_INSTITUCIONAL", institucion), docente,
                actividad, fotografia, enlace, huella, "Valentina " + letras, "Quiroz " + letras);
    }

    private static String soloLetras(String marca) {
        StringBuilder letras = new StringBuilder();
        for (char caracter : marca.toCharArray()) {
            letras.append(Character.isDigit(caracter) ? (char) ('q' + caracter - '0') : caracter);
        }
        return letras.toString();
    }

    private record Escenario(Cuenta admin, Cuenta coordinador, Cuenta consulta, Cuenta responsable, Cuenta docente,
                             Long actividad, Long fotografia, Long enlace, String huellaFotografia, String nombres,
                             String apellidos) {

        String estudianteInventado() {
            return nombres + " " + apellidos;
        }
    }
}
