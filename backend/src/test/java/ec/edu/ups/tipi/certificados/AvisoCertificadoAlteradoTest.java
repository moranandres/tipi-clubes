package ec.edu.ups.tipi.certificados;

import ec.edu.ups.tipi.apoyo.ClienteApi;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.DatosDePrueba.Cuenta;
import ec.edu.ups.tipi.apoyo.Respuesta;
import ec.edu.ups.tipi.correo.AvisoCorreoRepository;
import ec.edu.ups.tipi.correo.TipoAviso;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class AvisoCertificadoAlteradoTest {

    private static final String MENSAJE_HUELLA = "El archivo del certificado no coincide con su huella registrada. "
            + "Informe al Administrador del sistema.";
    private static final Duration ESPERA_MAXIMA = Duration.ofSeconds(30);

    @LocalServerPort
    private int puerto;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder codificador;

    @Value("${tipi.storage.directorio}")
    private String directorio;

    @Value("${tipi.frontend.base-url}")
    private String baseFrontend;

    @MockitoBean
    private JavaMailSender remitente;

    @MockitoSpyBean
    private AvisoCorreoRepository historial;

    private DatosDePrueba datos;
    private ClienteApi api;
    private String tokenAdmin;

    @BeforeEach
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
        Cuenta admin = datos.usuario("ADMIN", null);
        tokenAdmin = api.token(admin.usuario(), DatosDePrueba.CLAVE);
        when(remitente.createMimeMessage()).thenAnswer(i -> new MimeMessage(Session.getInstance(new Properties())));
        doReturn(0L).when(historial).countByTipoAndEstadoAndFechaAfter(eq(TipoAviso.CERTIFICADO_ALTERADO), any(),
                any());
        doReturn(0L).when(historial).countByTipoAndEstadoAndFechaAfter(eq(TipoAviso.CERTIFICADO_SIN_ARCHIVO), any(),
                any());
        clearInvocations(remitente);
    }

    @Test
    void unPdfAlteradoAvisaUnaSolaVezALosAdministradoresSinDatosPersonalesNiRutaNiHuellas() throws Exception {
        Emitido emitido = emitir();
        byte[] original = descargar(emitido);
        Path archivo = archivoDe(emitido);
        byte[] alterado = original.clone();
        alterado[alterado.length / 2] = (byte) (alterado[alterado.length / 2] ^ 0x01);
        Files.write(archivo, alterado);

        Respuesta primera = api.get("/api/certificados/" + emitido.id() + "/pdf", tokenAdmin);

        assertThat(primera.estado()).isEqualTo(500);
        assertThat(primera.detalle()).isEqualTo(MENSAJE_HUELLA);
        Map<String, Object> aviso = esperarAvisos(emitido.id(), 1).get(0);
        assertThat(aviso).containsEntry("tipo", "CERTIFICADO_ALTERADO").containsEntry("estado", "ENVIADO")
                .containsEntry("certificado_id", emitido.id());
        assertThat(aviso.get("respaldo_id")).isNull();
        assertThat(aviso.get("solicitado_por")).isNull();

        ArgumentCaptor<MimeMessage> enviados = ArgumentCaptor.forClass(MimeMessage.class);
        verify(remitente, atLeastOnce()).send(enviados.capture());
        assertThat(enviados.getAllValues()).hasSize(((Number) aviso.get("enviados")).intValue());
        MimeMessage correo = enviados.getAllValues().get(0);
        assertThat(correo.getSubject()).isEqualTo("TIPI 3.0: se detectó un certificado alterado");
        List<String> cuerpos = cuerpos(correo);
        assertThat(cuerpos).hasSize(2);
        String enlace = baseFrontend + "/portal/auditoria?entidad=CERTIFICADO&accion=CERTIFICADO_HUELLA_ALTERADA"
                + "&registro=" + emitido.id();
        String texto = cuerpos.get(0);
        String html = cuerpos.get(1);
        assertThat(texto).contains(emitido.codigo(), emitido.institucion(), "Se detectó un certificado alterado",
                "huella SHA-256 registrada", "el sistema no lo entregó", enlace, "Tamaño registrado",
                "Tamaño leído", "restaure un respaldo verificado");
        assertThat(html).contains(emitido.codigo(), enlace.replace("&", "&amp;"));
        String ruta = jdbc.queryForObject("select archivo_ruta from certificados where id = ?", String.class,
                emitido.id());
        for (String cuerpo : cuerpos) {
            assertThat(cuerpo).doesNotContain(emitido.nombres(), emitido.apellidos(), emitido.codigoInterno(),
                    "EST-", ruta, datos.almacenamiento().toString(), DatosDePrueba.sha256Hex(original),
                    DatosDePrueba.sha256Hex(alterado));
            assertThat(cuerpo).doesNotContainPattern("[0-9a-f]{64}");
            if (!emitido.cedula().isEmpty()) {
                assertThat(cuerpo).doesNotContain(emitido.cedula());
            }
        }
        assertThat(esperarAcciones(emitido.id(), "CORREO_AVISO_CERTIFICADO_ENVIADO", 1)).singleElement()
                .satisfies(fila -> {
                    assertThat(fila).containsEntry("identificador", "sistema");
                    assertThat(fila.get("usuario_id")).isNull();
                    assertThat((String) fila.get("detalle")).startsWith("tipo=CERTIFICADO_ALTERADO, destinatarios=");
                });

        clearInvocations(remitente);
        Respuesta segunda = api.get("/api/certificados/" + emitido.id() + "/pdf", tokenAdmin);

        assertThat(segunda.estado()).isEqualTo(500);
        assertThat(segunda.detalle()).isEqualTo(MENSAJE_HUELLA);
        Map<String, Object> repetido = esperarAvisos(emitido.id(), 2).get(1);
        assertThat(repetido).containsEntry("estado", "OMITIDO").containsEntry("enviados", 0)
                .containsEntry("mensaje_error", "Este certificado ya se avisó por correo.");
        verify(remitente, never()).send(any(MimeMessage.class));
        assertThat(accionesDelCertificado(emitido.id(), "CERTIFICADO_HUELLA_ALTERADA")).hasSize(2);
        assertThat(accionesDelCertificado(emitido.id(), "CORREO_AVISO_CERTIFICADO_ENVIADO")).hasSize(1);

        Files.write(archivo, original);
        assertThat(api.get("/api/certificados/" + emitido.id() + "/pdf", tokenAdmin).estado()).isEqualTo(200);
        assertThat(avisosDe(emitido.id())).hasSize(2);
        verify(remitente, never()).send(any(MimeMessage.class));
    }

    @Test
    void unPdfBorradoRespondeUn404QueLoExplicaQuedaEnLaAuditoriaYAvisaUnaSolaVez(CapturedOutput salida)
            throws Exception {
        Emitido emitido = emitir();
        byte[] original = descargar(emitido);
        long descargasAntes = accionesDelCertificado(emitido.id(), "CERTIFICADO_DESCARGADO").size();
        Path archivo = archivoDe(emitido);
        Files.delete(archivo);

        int inicioLog = salida.getAll().length();
        Respuesta descarga = api.get("/api/certificados/" + emitido.id() + "/pdf", tokenAdmin);
        String log = salida.getAll().substring(inicioLog);

        assertThat(descarga.estado()).isEqualTo(404);
        assertThat(descarga.detalle()).isEqualTo(mensajeInexistente(emitido));
        assertThat(log).contains("El PDF del certificado " + emitido.id() + " no se pudo abrir: ARCHIVO_INEXISTENTE");
        String ruta = jdbc.queryForObject("select archivo_ruta from certificados where id = ?", String.class,
                emitido.id());
        assertThat(accionesDelCertificado(emitido.id(), "CERTIFICADO_ARCHIVO_NO_DISPONIBLE")).singleElement()
                .satisfies(fila -> {
                    String detalle = (String) fila.get("detalle");
                    assertThat(detalle).isEqualTo("codigo=" + emitido.codigoInterno() + ", verificacion="
                            + emitido.codigo() + ", motivo=ARCHIVO_INEXISTENTE");
                    assertThat(detalle).doesNotContain(ruta, emitido.nombres(), emitido.apellidos());
                    assertThat(fila.get("usuario_id")).isNotNull();
                });
        assertThat(accionesDelCertificado(emitido.id(), "CERTIFICADO_DESCARGADO")).hasSize((int) descargasAntes);
        assertThat(accionesDelCertificado(emitido.id(), "CERTIFICADO_HUELLA_ALTERADA")).isEmpty();

        Map<String, Object> aviso = esperarAvisos(emitido.id(), 1).get(0);
        assertThat(aviso).containsEntry("tipo", "CERTIFICADO_SIN_ARCHIVO").containsEntry("estado", "ENVIADO")
                .containsEntry("certificado_id", emitido.id());
        assertThat(aviso.get("respaldo_id")).isNull();
        assertThat(aviso.get("solicitado_por")).isNull();
        ArgumentCaptor<MimeMessage> enviados = ArgumentCaptor.forClass(MimeMessage.class);
        verify(remitente, atLeastOnce()).send(enviados.capture());
        assertThat(enviados.getAllValues()).hasSize(((Number) aviso.get("enviados")).intValue());
        MimeMessage correo = enviados.getAllValues().get(0);
        assertThat(correo.getSubject()).isEqualTo("TIPI 3.0: falta el PDF de un certificado");
        List<String> cuerpos = cuerpos(correo);
        assertThat(cuerpos).hasSize(2);
        String enlace = baseFrontend + "/portal/auditoria?entidad=CERTIFICADO&accion=CERTIFICADO_ARCHIVO_NO_DISPONIBLE"
                + "&registro=" + emitido.id();
        String texto = cuerpos.get(0);
        String html = cuerpos.get(1);
        assertThat(texto).contains(emitido.codigo(), emitido.institucion(), "Falta el PDF de un certificado",
                "ya no está en el servidor de archivos", "no pudo entregarlo", "Usuario que intentó descargarlo",
                "restaure un respaldo verificado", "anule el certificado con un motivo y emita uno nuevo", enlace);
        assertThat(texto).doesNotContain("Tamaño registrado", "huella SHA-256");
        assertThat(html).contains(emitido.codigo(), enlace.replace("&", "&amp;"));
        for (String cuerpo : cuerpos) {
            assertThat(cuerpo).doesNotContain(emitido.nombres(), emitido.apellidos(), emitido.codigoInterno(),
                    "EST-", ruta, datos.almacenamiento().toString(), DatosDePrueba.sha256Hex(original));
            assertThat(cuerpo).doesNotContainPattern("[0-9a-f]{64}");
            if (!emitido.cedula().isEmpty()) {
                assertThat(cuerpo).doesNotContain(emitido.cedula());
            }
        }
        assertThat(esperarAcciones(emitido.id(), "CORREO_AVISO_CERTIFICADO_ENVIADO", 1)).singleElement()
                .satisfies(fila -> {
                    assertThat(fila).containsEntry("identificador", "sistema");
                    assertThat(fila.get("usuario_id")).isNull();
                    assertThat((String) fila.get("detalle")).startsWith("tipo=CERTIFICADO_SIN_ARCHIVO, destinatarios=");
                });

        clearInvocations(remitente);
        Respuesta segunda = api.get("/api/certificados/" + emitido.id() + "/pdf", tokenAdmin);

        assertThat(segunda.estado()).isEqualTo(404);
        assertThat(segunda.detalle()).isEqualTo(mensajeInexistente(emitido));
        Map<String, Object> repetido = esperarAvisos(emitido.id(), 2).get(1);
        assertThat(repetido).containsEntry("tipo", "CERTIFICADO_SIN_ARCHIVO").containsEntry("estado", "OMITIDO")
                .containsEntry("enviados", 0)
                .containsEntry("mensaje_error", "Este certificado ya se avisó por correo.");
        verify(remitente, never()).send(any(MimeMessage.class));
        assertThat(accionesDelCertificado(emitido.id(), "CERTIFICADO_ARCHIVO_NO_DISPONIBLE")).hasSize(2);
        assertThat(accionesDelCertificado(emitido.id(), "CORREO_AVISO_CERTIFICADO_ENVIADO")).hasSize(1);

        Files.write(archivo, original);
        assertThat(api.get("/api/certificados/" + emitido.id() + "/pdf", tokenAdmin).estado()).isEqualTo(200);
        assertThat(accionesDelCertificado(emitido.id(), "CERTIFICADO_ARCHIVO_NO_DISPONIBLE")).hasSize(2);
        assertThat(avisosDe(emitido.id())).hasSize(2);
        verify(remitente, never()).send(any(MimeMessage.class));
    }

    @Test
    void unDocenteDeOtraInstitucionNoLlegaAAbrirElPdfNiDejaRegistrosDeArchivoNiAvisos() throws Exception {
        Emitido emitido = emitir();
        byte[] original = descargar(emitido);
        Path archivo = archivoDe(emitido);
        Files.delete(archivo);
        Long otraInstitucion = datos.institucion();
        Cuenta ajeno = datos.usuario("DOCENTE", otraInstitucion);
        datos.docente(otraInstitucion, ajeno.id());
        String tokenAjeno = api.token(ajeno.usuario(), DatosDePrueba.CLAVE);

        Respuesta descarga = api.get("/api/certificados/" + emitido.id() + "/pdf", tokenAjeno);

        assertThat(descarga.estado()).isIn(403, 404);
        assertThat(accionesDelCertificado(emitido.id(), "CERTIFICADO_ARCHIVO_NO_DISPONIBLE")).isEmpty();
        assertThat(accionesDelCertificado(emitido.id(), "CERTIFICADO_HUELLA_ALTERADA")).isEmpty();
        assertThat(avisosDe(emitido.id())).isEmpty();
        verify(remitente, never()).send(any(MimeMessage.class));

        Files.write(archivo, original);
    }

    private Emitido emitir() {
        Long institucion = datos.institucion();
        Integer periodo = datos.periodo();
        Cuenta cuentaDocente = datos.usuario("DOCENTE", institucion);
        Long docente = datos.docente(institucion, cuentaDocente.id());
        Long club = datos.club(institucion, periodo, docente, 20);
        Long estudiante = datos.estudiante(institucion);
        datos.autorizarParticipacion(estudiante, true);
        datos.inscripcion(estudiante, club, institucion, periodo);
        Long inscripcionCurso = inscripcionCursoAprobada(estudiante, club, institucion);

        Respuesta emision = api.post("/api/certificados", tokenAdmin,
                Map.of("tipo", "APROBACION_CURSO", "inscripcionCursoId", inscripcionCurso));
        assertThat(emision.estado()).as(emision.texto()).isEqualTo(201);
        JsonNode certificado = emision.json();
        Map<String, Object> estudianteBd = jdbc.queryForMap(
                "select nombres, apellidos, codigo_interno from estudiantes where id = ?", estudiante);
        String cedula = jdbc.queryForObject("""
                select coalesce(representante_cedula, '') from autorizaciones_estudiante
                where estudiante_id = ? and tipo = 'PARTICIPACION'
                """, String.class, estudiante);
        String nombreInstitucion = jdbc.queryForObject("select nombre from instituciones where id = ?",
                String.class, institucion);
        return new Emitido(certificado.get("id").asLong(), certificado.get("codigoVerificacion").asString(),
                (String) estudianteBd.get("nombres"), (String) estudianteBd.get("apellidos"),
                (String) estudianteBd.get("codigo_interno"), cedula, nombreInstitucion);
    }

    private Long inscripcionCursoAprobada(Long estudiante, Long club, Long institucion) {
        Long curso = jdbc.queryForObject("""
                insert into cursos (club_id, institucion_id, nombre, nivel, modalidad, lugar, fecha_inicio, fecha_fin,
                    cupo_maximo, estado)
                values (?, ?, ?, 'PRINCIPIANTE', 'PRESENCIAL', 'Laboratorio', current_date - 25, current_date - 1,
                    10, 'PLANIFICADO') returning id
                """, Long.class, club, institucion, "Robótica educativa " + DatosDePrueba.sufijo());
        jdbc.update("""
                insert into horarios (curso_id, dia_semana, hora_inicio, hora_fin, tipo_sesion)
                values (?, 3, '15:00', '16:00', 'PRESENCIAL')
                """, curso);
        jdbc.update("update cursos set estado = 'EN_CURSO' where id = ?", curso);
        Long inscripcionCurso = jdbc.queryForObject("""
                insert into inscripciones_curso (estudiante_id, curso_id, club_id, fecha_ingreso)
                values (?, ?, ?, current_date - 25) returning id
                """, Long.class, estudiante, curso, club);
        jdbc.update("update cursos set estado = 'FINALIZADO' where id = ?", curso);
        jdbc.update("""
                update inscripciones_curso set estado = 'FINALIZADA', fecha_fin = current_date - 1, resultado = 'APROBADO'
                where id = ?
                """, inscripcionCurso);
        return inscripcionCurso;
    }

    private byte[] descargar(Emitido emitido) {
        Respuesta descarga = api.get("/api/certificados/" + emitido.id() + "/pdf", tokenAdmin);
        assertThat(descarga.estado()).as(descarga.texto()).isEqualTo(200);
        assertThat(descarga.texto()).startsWith("%PDF");
        return descarga.cuerpo();
    }

    private static String mensajeInexistente(Emitido emitido) {
        return "El PDF del certificado " + emitido.codigo() + " no está disponible en el servidor. El certificado "
                + "sigue registrado y su código puede verificarse públicamente. Informe al Administrador del "
                + "sistema.";
    }

    private Path archivoDe(Emitido emitido) {
        String ruta = jdbc.queryForObject("select archivo_ruta from certificados where id = ?", String.class,
                emitido.id());
        return datos.almacenamiento().resolve(ruta);
    }

    private List<Map<String, Object>> avisosDe(Long certificado) {
        return jdbc.queryForList("select * from avisos_correo where certificado_id = ? order by id", certificado);
    }

    private List<Map<String, Object>> esperarAvisos(Long certificado, int cantidad) throws InterruptedException {
        Instant limite = Instant.now().plus(ESPERA_MAXIMA);
        while (Instant.now().isBefore(limite)) {
            List<Map<String, Object>> filas = avisosDe(certificado);
            if (filas.size() >= cantidad) {
                return filas;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("No se registraron " + cantidad + " avisos por correo del certificado " + certificado
                + " en " + ESPERA_MAXIMA.toSeconds() + " segundos");
    }

    private List<Map<String, Object>> esperarAcciones(Long certificado, String accion, int cantidad)
            throws InterruptedException {
        Instant limite = Instant.now().plus(ESPERA_MAXIMA);
        while (Instant.now().isBefore(limite)) {
            List<Map<String, Object>> filas = accionesDelCertificado(certificado, accion);
            if (filas.size() >= cantidad) {
                return filas;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("No se registraron " + cantidad + " filas " + accion + " en la auditoría del certificado "
                + certificado + " en " + ESPERA_MAXIMA.toSeconds() + " segundos");
    }

    private List<Map<String, Object>> accionesDelCertificado(Long certificado, String accion) {
        return jdbc.queryForList("""
                select usuario_id, identificador, detalle from auditoria
                where entidad = 'CERTIFICADO' and entidad_id = ? and accion = ?
                order by id
                """, certificado, accion);
    }

    private static List<String> cuerpos(Part parte) throws Exception {
        List<String> encontrados = new ArrayList<>();
        Object contenido = parte.getContent();
        if (contenido instanceof Multipart partes) {
            for (int i = 0; i < partes.getCount(); i++) {
                encontrados.addAll(cuerpos(partes.getBodyPart(i)));
            }
        } else if (contenido instanceof String texto) {
            encontrados.add(texto);
        }
        return encontrados;
    }

    private record Emitido(Long id, String codigo, String nombres, String apellidos, String codigoInterno,
                           String cedula, String institucion) {
    }
}
