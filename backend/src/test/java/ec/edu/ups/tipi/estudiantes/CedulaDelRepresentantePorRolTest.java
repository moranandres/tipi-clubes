package ec.edu.ups.tipi.estudiantes;

import ec.edu.ups.tipi.apoyo.ClienteApi;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.Respuesta;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionJavaScript;
import org.apache.pdfbox.pdmodel.interactive.action.PDPageAdditionalActions;
import org.apache.pdfbox.cos.COSName;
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

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CedulaDelRepresentantePorRolTest {

    private static final String MARCA_EXIF = "UBICACION-PRIVADA-TIPI";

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
    private String docente;
    private String responsable;
    private String admin;

    @BeforeEach
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
        institucion = datos.institucion();
        docente = api.token(datos.usuario("DOCENTE", institucion).usuario(), DatosDePrueba.CLAVE);
        responsable = api.token(datos.usuario("RESP_INSTITUCIONAL", institucion).usuario(), DatosDePrueba.CLAVE);
        admin = api.token(datos.usuario("ADMIN", null).usuario(), DatosDePrueba.CLAVE);
    }

    @Test
    void elDocenteVeSoloLosUltimosCuatroDigitosDeLaCedula() {
        Long estudiante = datos.estudiante(institucion);
        datos.autorizarParticipacion(estudiante, true);
        String cedula = cedulaGuardada(estudiante);
        String enmascarada = "******" + cedula.substring(6);

        assertThat(representanteDeLaFicha(docente, estudiante).get("cedula").asString()).isEqualTo(enmascarada);
        assertThat(representanteDelListado(docente, estudiante).get("cedula").asString()).isEqualTo(enmascarada);
        assertThat(api.get("/api/estudiantes/" + estudiante + "/autorizaciones", docente).texto())
                .doesNotContain(cedula);
        assertThat(api.get("/api/autorizaciones?estudianteId=" + estudiante, docente).texto()).doesNotContain(cedula);

        assertThat(representanteDeLaFicha(responsable, estudiante).get("cedula").asString()).isEqualTo(cedula);
        assertThat(representanteDelListado(responsable, estudiante).get("cedula").asString()).isEqualTo(cedula);
        assertThat(representanteDeLaFicha(admin, estudiante).get("cedula").asString()).isEqualTo(cedula);
        assertThat(representanteDelListado(admin, estudiante).get("cedula").asString()).isEqualTo(cedula);
        JsonNode completo = representanteDeLaFicha(docente, estudiante);
        assertThat(completo.get("telefono").asString()).startsWith("09");
        assertThat(completo.get("correo").asString()).startsWith("representante.");
    }

    @Test
    void elDocenteEditaSinCedulaYSeConservaLaGuardada() {
        Long estudiante = datos.estudiante(institucion);
        datos.autorizarParticipacion(estudiante, true);
        String cedula = cedulaGuardada(estudiante);

        for (String vacia : new String[]{null, "", "   "}) {
            Respuesta respuesta = api.put(ruta(estudiante, "PARTICIPACION"), docente,
                    cuerpo("OTORGADA", vacia, "0987654321"));
            assertThat(respuesta.estado()).isEqualTo(200);
            assertThat(respuesta.json().get("representante").get("cedula").asString())
                    .isEqualTo("******" + cedula.substring(6));
            assertThat(cedulaGuardada(estudiante)).isEqualTo(cedula);
        }
        assertThat(jdbc.queryForObject("select representante_telefono from autorizaciones_estudiante "
                + "where estudiante_id = ? and tipo = 'PARTICIPACION'", String.class, estudiante))
                .isEqualTo("0987654321");

        String nueva = DatosDePrueba.cedula();
        Respuesta cambio = api.put(ruta(estudiante, "PARTICIPACION"), docente, cuerpo("OTORGADA", nueva, "0987654321"));
        assertThat(cambio.estado()).isEqualTo(200);
        assertThat(cedulaGuardada(estudiante)).isEqualTo(nueva);
    }

    @Test
    void sinRepresentanteAnteriorLaCedulaSigueSiendoObligatoria() {
        Long estudiante = datos.estudiante(institucion);

        for (String token : new String[]{docente, responsable}) {
            Respuesta respuesta = api.put(ruta(estudiante, "USO_IMAGEN"), token, cuerpo("PENDIENTE", "", "0987654321"));
            assertThat(respuesta.estado()).isEqualTo(400);
            assertThat(respuesta.detalle()).isEqualTo("La cédula del representante es obligatoria.");
        }
    }

    @Test
    void unaCedulaConAsteriscosSeRechaza() {
        Long estudiante = datos.estudiante(institucion);
        datos.autorizarParticipacion(estudiante, true);
        String cedula = cedulaGuardada(estudiante);

        Respuesta respuesta = api.put(ruta(estudiante, "PARTICIPACION"), docente,
                cuerpo("OTORGADA", "******" + cedula.substring(6), "0987654321"));

        assertThat(respuesta.estado()).isEqualTo(400);
        assertThat(respuesta.json().get("errores").has("representante.cedula")).isTrue();
        assertThat(cedulaGuardada(estudiante)).isEqualTo(cedula);
    }

    @Test
    void elDocumentoDeUnaAutorizacionPasaPorElSaneamiento() throws IOException {
        Long estudiante = datos.estudiante(institucion);
        String documento = ruta(estudiante, "PARTICIPACION") + "/documento";

        Respuesta conCodigo = api.multipart(documento, responsable, Map.of(), "autorizacion.pdf", "application/pdf",
                pdfConAccionAlAbrirLaPagina());
        assertThat(conCodigo.estado()).isEqualTo(400);
        assertThat(conCodigo.detalle()).contains("JavaScript");
        assertThat(jdbc.queryForObject("select count(*) from autorizaciones_estudiante where estudiante_id = ? "
                + "and documento_ruta is not null", Long.class, estudiante)).isZero();

        Respuesta simple = api.multipart(documento, responsable, Map.of(), "autorizacion.pdf", "application/pdf",
                pdfSimple());
        assertThat(simple.estado()).isEqualTo(200);
        assertThat(simple.json().get("documentoTipo").asString()).isEqualTo("application/pdf");

        byte[] foto = jpegConExif();
        assertThat(new String(foto, StandardCharsets.ISO_8859_1)).contains(MARCA_EXIF);
        Respuesta imagen = api.multipart(ruta(estudiante, "USO_IMAGEN") + "/documento", docente, Map.of(),
                "autorizacion.jpg", "image/jpeg", foto);
        assertThat(imagen.estado()).isEqualTo(200);
        String guardada = jdbc.queryForObject("select documento_ruta from autorizaciones_estudiante "
                + "where estudiante_id = ? and tipo = 'USO_IMAGEN'", String.class, estudiante);
        byte[] contenido = Files.readAllBytes(datos.almacenamiento().resolve(guardada));
        assertThat(new String(contenido, StandardCharsets.ISO_8859_1)).doesNotContain(MARCA_EXIF).doesNotContain("Exif");
        assertThat(ImageIO.read(new java.io.ByteArrayInputStream(contenido)).getWidth()).isEqualTo(64);
    }

    private JsonNode representanteDeLaFicha(String token, Long estudiante) {
        Respuesta respuesta = api.get("/api/estudiantes/" + estudiante + "/autorizaciones", token);
        assertThat(respuesta.estado()).isEqualTo(200);
        for (JsonNode autorizacion : respuesta.json()) {
            if ("PARTICIPACION".equals(autorizacion.get("tipo").asString())) {
                return autorizacion.get("representante");
            }
        }
        throw new AssertionError("Sin autorización de participación");
    }

    private JsonNode representanteDelListado(String token, Long estudiante) {
        Respuesta respuesta = api.get("/api/autorizaciones?estudianteId=" + estudiante, token);
        assertThat(respuesta.estado()).isEqualTo(200);
        return respuesta.json().get("contenido").get(0).get("representante");
    }

    private String cedulaGuardada(Long estudiante) {
        return jdbc.queryForObject("select representante_cedula from autorizaciones_estudiante "
                + "where estudiante_id = ? and tipo = 'PARTICIPACION'", String.class, estudiante);
    }

    private static String ruta(Long estudiante, String tipo) {
        return "/api/estudiantes/" + estudiante + "/autorizaciones/" + tipo;
    }

    private static Map<String, Object> cuerpo(String estado, String cedula, String telefono) {
        Map<String, Object> representante = new HashMap<>();
        representante.put("nombres", "María José");
        representante.put("apellidos", "Pérez Loor");
        representante.put("cedula", cedula);
        representante.put("parentesco", "MADRE");
        representante.put("telefono", telefono);
        Map<String, Object> cuerpo = new HashMap<>();
        cuerpo.put("estado", estado);
        cuerpo.put("fechaRegistro", LocalDate.now().minusDays(1).toString());
        cuerpo.put("representante", representante);
        return cuerpo;
    }

    private static byte[] pdfSimple() throws IOException {
        try (PDDocument documento = new PDDocument(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            documento.addPage(new PDPage(PDRectangle.A4));
            documento.save(salida);
            return salida.toByteArray();
        }
    }

    private static byte[] pdfConAccionAlAbrirLaPagina() throws IOException {
        try (PDDocument documento = new PDDocument(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            PDPage pagina = new PDPage(PDRectangle.A4);
            PDPageAdditionalActions acciones = new PDPageAdditionalActions();
            acciones.getCOSObject().setItem(COSName.O, new PDActionJavaScript("app.alert('TIPI');").getCOSObject());
            pagina.setActions(acciones);
            documento.addPage(pagina);
            documento.save(salida);
            return salida.toByteArray();
        }
    }

    private static byte[] jpegConExif() throws IOException {
        BufferedImage imagen = new BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = imagen.createGraphics();
        g.setColor(Color.ORANGE);
        g.fillRect(0, 0, 64, 48);
        g.dispose();
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        ImageIO.write(imagen, "jpeg", jpeg);
        byte[] original = jpeg.toByteArray();
        byte[] carga = ("Exif\0\0" + MARCA_EXIF).getBytes(StandardCharsets.ISO_8859_1);
        int largo = carga.length + 2;
        ByteArrayOutputStream conExif = new ByteArrayOutputStream();
        conExif.write(original, 0, 2);
        conExif.write(0xFF);
        conExif.write(0xE1);
        conExif.write((largo >> 8) & 0xFF);
        conExif.write(largo & 0xFF);
        conExif.write(carga);
        conExif.write(original, 2, original.length - 2);
        return conExif.toByteArray();
    }
}
