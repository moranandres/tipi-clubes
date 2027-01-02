package ec.edu.ups.tipi.instituciones;

import ec.edu.ups.tipi.apoyo.ClienteApi;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.DatosDePrueba.Cuenta;
import ec.edu.ups.tipi.apoyo.Respuesta;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionJavaScript;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DocumentosDeAdhesionTest {

    private static final LocalDate HOY = LocalDate.now(ZoneId.of("America/Guayaquil"));
    private static final int LIMITE = 5 * 1024 * 1024;
    private static final String NOMBRE = "convenio-firmado.pdf";
    private static final String NO_EXISTE = "Documento de respaldo no encontrado.";
    private static final Set<String> VISTA_MINIMA = Set.of("id", "tipo", "referencia", "fechaDocumento",
            "fechaRegistro", "retirado");
    private static final Set<String> RESERVADOS = Set.of("archivoNombre", "archivoTipo", "archivoTamano",
            "archivoHash", "registradoPor", "motivoRetiro", "retiradoPor", "fechaRetiro");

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
    private Long otra;
    private String admin;
    private String responsable;
    private String responsableAjeno;
    private String docente;
    private Map<String, String> supervision;

    @BeforeEach
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
        institucion = datos.institucion();
        otra = datos.institucion();
        admin = token("ADMIN", null);
        responsable = token("RESP_INSTITUCIONAL", institucion);
        responsableAjeno = token("RESP_INSTITUCIONAL", otra);
        docente = token("DOCENTE", institucion);
        supervision = Map.of("COORDINADOR", token("COORDINADOR", null), "CONSULTA", token("CONSULTA", null));
    }

    @Test
    @DisplayName("GP-RF-09: el Administrador adjunta un documento y queda con sus datos, su huella y su ubicación")
    void elAdministradorAdjuntaUnDocumento() throws Exception {
        byte[] contenido = pdf();
        HttpResponse<String> respuesta = enviarConCabeceras(campos(), contenido);

        assertThat(respuesta.statusCode()).isEqualTo(201);
        JsonNode creado = ClienteApi.leer(respuesta.body());
        assertThat(respuesta.headers().firstValue("Location").orElseThrow())
                .endsWith(ruta(institucion) + "/" + creado.get("id").asLong());
        assertThat(creado.get("tipo").asString()).isEqualTo("CONVENIO");
        assertThat(creado.get("referencia").asString()).isEqualTo("Convenio N.º 012-2026");
        assertThat(creado.get("fechaDocumento").asString()).isEqualTo(HOY.toString());
        assertThat(creado.get("retirado").asBoolean()).isFalse();
        assertThat(creado.get("archivoNombre").asString()).isEqualTo(NOMBRE);
        assertThat(creado.get("archivoHash").asString()).isEqualTo(DatosDePrueba.sha256Hex(contenido));
        assertThat(creado.get("registradoPor").asString()).isNotBlank();
        assertThat(rutaGuardada(creado.get("id").asLong())).startsWith("adhesiones/");
    }

    @Test
    void unaInstitucionAdmiteVariosDocumentosEnCualquierEstadoDeAdhesion() {
        for (String estado : List.of("PENDIENTE", "SUSPENDIDA", "RETIRADA", "ADHERIDA")) {
            jdbc.update("update instituciones set estado_adhesion = ?, fecha_adhesion = current_date where id = ?",
                    estado, institucion);
            assertThat(cargar(campos("tipo", "ACTA", "referencia", "Acta " + estado), pdf()).estado())
                    .as(estado).isEqualTo(201);
        }
        assertThat(listar(admin, institucion)).hasSize(4);
    }

    @Test
    void seAdmitenLosCincoTiposYLosTresFormatos() {
        for (String tipo : List.of("CONVENIO", "CARTA_COMPROMISO", "ACTA", "OFICIO", "OTRO")) {
            assertThat(cargar(campos("tipo", tipo), pdf()).estado()).as(tipo).isEqualTo(201);
        }
        for (String formato : List.of("png", "jpg")) {
            Respuesta respuesta = api.multipart(ruta(institucion), admin, campos(), "acta." + formato,
                    "image/" + formato, imagen(formato));
            assertThat(respuesta.estado()).as(formato).isEqualTo(201);
        }
    }

    @Test
    void elAdministradorYElResponsableDescarganElArchivoEnteroConSusCabeceras() throws Exception {
        byte[] contenido = pdf();
        long documento = registrar(contenido);

        for (String token : List.of(admin, responsable)) {
            HttpResponse<byte[]> descarga = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                    URI.create("http://127.0.0.1:" + puerto + archivo(institucion, documento)))
                    .header("Authorization", "Bearer " + token).build(), HttpResponse.BodyHandlers.ofByteArray());
            assertThat(descarga.statusCode()).isEqualTo(200);
            assertThat(descarga.body()).isEqualTo(contenido);
            assertThat(descarga.headers().firstValue("Content-Type")).contains("application/pdf");
            assertThat(descarga.headers().firstValue("Content-Disposition").orElseThrow())
                    .startsWith("attachment").contains(NOMBRE);
            assertThat(descarga.headers().firstValue("X-Content-Type-Options")).contains("nosniff");
            assertThat(descarga.headers().firstValue("Content-Security-Policy")).contains("default-src 'none'; sandbox");
            assertThat(descarga.headers().firstValue("Cache-Control").orElseThrow()).contains("no-store");
        }
    }

    @Test
    void soloElAdministradorAdjuntaYRetira() {
        long documento = registrar(pdf());
        Map<String, String> otros = new HashMap<>(supervision);
        otros.put("RESP_INSTITUCIONAL", responsable);
        otros.put("DOCENTE", docente);

        otros.forEach((rol, token) -> {
            assertThat(api.multipart(ruta(institucion), token, campos(), NOMBRE, "application/pdf", pdf()).estado())
                    .as("registrar " + rol).isEqualTo(403);
            assertThat(retirar(token, institucion, documento, "Motivo").estado()).as("retirar " + rol).isEqualTo(403);
        });
        assertThat(listar(admin, institucion)).hasSize(1).allMatch(fila -> !fila.get("retirado").asBoolean());
    }

    @Test
    void elDocenteNoListaNiDescarga() {
        long documento = registrar(pdf());

        assertThat(api.get(ruta(institucion), docente).estado()).isEqualTo(403);
        assertThat(api.get(archivo(institucion, documento), docente).estado()).isEqualTo(403);
    }

    @Test
    void elResponsableDeOtraInstitucionRecibeProhibido() {
        long documento = registrar(pdf());

        assertThat(api.get(ruta(institucion), responsableAjeno).estado()).isEqualTo(403);
        assertThat(api.get(archivo(institucion, documento), responsableAjeno).estado()).isEqualTo(403);
        assertThat(api.get(ruta(999_999_999L), responsableAjeno).estado()).isEqualTo(403);
    }

    @Test
    void unDocumentoDeOtraInstitucionNoSeEncuentraEnLaRuta() {
        long documento = registrar(pdf());

        for (Respuesta respuesta : List.of(api.get(archivo(otra, documento), admin),
                api.get(archivo(otra, documento), responsableAjeno), retirar(admin, otra, documento, "Motivo"))) {
            assertThat(respuesta.estado()).isEqualTo(404);
            assertThat(respuesta.detalle()).isEqualTo(NO_EXISTE);
        }
        assertThat(listar(admin, institucion).get(0).get("retirado").asBoolean()).isFalse();
    }

    @Test
    void unaInstitucionQueNoExisteRespondeNoEncontrado() {
        long inexistente = 999_999_999L;

        assertThat(api.get(ruta(inexistente), admin).estado()).isEqualTo(404);
        assertThat(api.multipart(ruta(inexistente), admin, campos(), NOMBRE, "application/pdf", pdf()).detalle())
                .isEqualTo("Institución no encontrada.");
    }

    @Test
    void laCoordinacionYLaConsultaRecibenLaVistaMinima() {
        long retirado = registrar(pdf());
        registrar(pdf());
        retirar(admin, institucion, retirado, "Lo firmó otra persona");

        supervision.forEach((rol, token) -> {
            List<JsonNode> documentos = listar(token, institucion);
            assertThat(documentos).as(rol).hasSize(2);
            for (JsonNode documento : documentos) {
                Set<String> campos = new TreeSet<>(documento.propertyNames());
                campos.removeAll(VISTA_MINIMA);
                assertThat(campos).as(rol).isSubsetOf(RESERVADOS);
                VISTA_MINIMA.forEach(campo -> assertThat(vacio(documento, campo)).as(rol + " " + campo).isFalse());
                RESERVADOS.forEach(campo -> assertThat(vacio(documento, campo)).as(rol + " " + campo).isTrue());
            }
            assertThat(api.get(archivo(institucion, documentos.get(0).get("id").asLong()), token).estado())
                    .as(rol).isEqualTo(403);
        });
    }

    @Test
    void elResponsableVeTodosLosDatosDeLosDocumentosDeSuInstitucion() {
        long retirado = registrar(pdf());
        retirar(admin, institucion, retirado, "Lo firmó otra persona");

        JsonNode documento = listar(responsable, institucion).get(0);

        RESERVADOS.forEach(campo -> assertThat(vacio(documento, campo)).as(campo).isFalse());
        assertThat(documento.get("motivoRetiro").asString()).isEqualTo("Lo firmó otra persona");
    }

    @Test
    void losVigentesVanAntesQueLosRetiradosYLosMasRecientesPrimero() {
        long retirado = registrar(campos("referencia", "Retirado"), pdf());
        registrar(campos("referencia", "Antiguo", "fechaDocumento", HOY.minusDays(40).toString()), pdf());
        registrar(campos("referencia", "Reciente", "fechaDocumento", HOY.minusDays(2).toString()), pdf());
        retirar(admin, institucion, retirado, "Equivocado");

        assertThat(listar(admin, institucion)).extracting(fila -> fila.get("referencia").asString())
                .containsExactly("Reciente", "Antiguo", "Retirado");
    }

    @Test
    void losCamposObligatoriosSeValidanPorSuNombre() {
        assertThat(errores(cargar(Map.of(), pdf()))).isEqualTo(Map.of(
                "tipo", "Indique el tipo: CONVENIO, CARTA_COMPROMISO, ACTA, OFICIO u OTRO",
                "referencia", "Indique la referencia del documento",
                "fechaDocumento", "Indique la fecha del documento"));
        assertThat(errores(cargar(campos("tipo", "CONTRATO"), pdf()))).containsOnlyKeys("tipo");
        assertThat(errores(cargar(campos("referencia", "   "), pdf()))).containsOnlyKeys("referencia");
        assertThat(errores(cargar(campos("referencia", "a".repeat(151)), pdf()))).containsOnlyKeys("referencia");
        assertThat(errores(cargar(campos("fechaDocumento", "31/12/2026"), pdf()))).containsOnlyKeys("fechaDocumento");
        assertThat(cargar(campos("referencia", "a".repeat(150)), pdf()).estado()).isEqualTo(201);
        assertThat(listar(admin, institucion)).hasSize(1);
    }

    @Test
    void laFechaDelDocumentoNoPuedeSerFutura() {
        Respuesta respuesta = cargar(campos("fechaDocumento", HOY.plusDays(1).toString()), pdf());

        assertThat(respuesta.estado()).isEqualTo(400);
        assertThat(respuesta.detalle()).isEqualTo("La fecha del documento no puede ser futura.");
    }

    @Test
    void elArchivoEsObligatorioYSeRevisaComoElDeLasAutorizaciones() {
        assertThat(cargar(campos(), new byte[0]).detalle()).isEqualTo("Debe adjuntar un archivo.");
        assertThat(cargar(campos(), "Documento ficticio".getBytes(StandardCharsets.UTF_8)).estado()).isEqualTo(415);
        Respuesta conCodigo = cargar(campos(), pdfConCodigo());
        assertThat(conCodigo.estado()).isEqualTo(400);
        assertThat(conCodigo.detalle()).contains("JavaScript");
        assertThat(cargar(campos(), Arrays.copyOf(pdf(), LIMITE + 1)).estado()).isEqualTo(413);
        assertThat(listar(admin, institucion)).isEmpty();
    }

    @Test
    void elMismoArchivoNoSeRepiteEntreLosVigentesDeUnaInstitucion() {
        byte[] contenido = pdf();
        long documento = registrar(contenido);

        Respuesta repetido = cargar(campos("referencia", "Otra referencia"), contenido);
        assertThat(repetido.estado()).isEqualTo(409);
        assertThat(repetido.detalle()).isEqualTo("Este archivo ya está registrado como documento de respaldo de la "
                + "institución («Convenio N.º 012-2026»).");
        assertThat(api.multipart(ruta(otra), admin, campos(), NOMBRE, "application/pdf", contenido).estado())
                .isEqualTo(201);

        retirar(admin, institucion, documento, "Referencia equivocada");
        assertThat(cargar(campos("referencia", "Otra referencia"), contenido).estado()).isEqualTo(201);
    }

    @Test
    void alRetirarSeEliminaElArchivoYQuedanSusDatos() {
        byte[] contenido = pdf();
        long documento = registrar(contenido);
        String ruta = rutaGuardada(documento);
        assertThat(datos.almacenamiento().resolve(ruta)).exists();

        Respuesta retiro = retirar(admin, institucion, documento, "  Documento de otra institución  ");

        assertThat(retiro.estado()).isEqualTo(200);
        JsonNode fila = retiro.json();
        assertThat(fila.get("retirado").asBoolean()).isTrue();
        assertThat(fila.get("motivoRetiro").asString()).isEqualTo("Documento de otra institución");
        assertThat(fila.get("archivoHash").asString()).isEqualTo(DatosDePrueba.sha256Hex(contenido));
        assertThat(fila.get("archivoNombre").asString()).isEqualTo(NOMBRE);
        assertThat(vacio(fila, "retiradoPor")).isFalse();
        assertThat(vacio(fila, "fechaRetiro")).isFalse();
        assertThat(Files.exists(datos.almacenamiento().resolve(ruta))).isFalse();
        assertThat(rutaGuardada(documento)).isNull();

        Respuesta descarga = api.get(archivo(institucion, documento), admin);
        assertThat(descarga.estado()).isEqualTo(409);
        assertThat(descarga.detalle()).isEqualTo("El documento fue retirado y su archivo se eliminó.");
    }

    @Test
    void elRetiroExigeUnMotivoYNoSeRepite() {
        long documento = registrar(pdf());

        assertThat(errores(retirar(admin, institucion, documento, "  ")))
                .isEqualTo(Map.of("motivo", "Indique el motivo del retiro"));
        assertThat(errores(retirar(admin, institucion, documento, "a".repeat(501)))).containsOnlyKeys("motivo");
        assertThat(retirar(admin, institucion, documento, "Equivocado").estado()).isEqualTo(200);
        Respuesta segundo = retirar(admin, institucion, documento, "Otra vez");
        assertThat(segundo.estado()).isEqualTo(409);
        assertThat(segundo.detalle()).isEqualTo("El documento ya fue retirado.");
        assertThat(listar(admin, institucion).get(0).get("motivoRetiro").asString()).isEqualTo("Equivocado");
    }

    @Test
    void laAuditoriaNoGuardaLaReferenciaElNombreDelArchivoNiElMotivo() {
        byte[] contenido = pdf();
        String referencia = "Referencia reservada " + DatosDePrueba.sufijo();
        String motivo = "Motivo reservado " + DatosDePrueba.sufijo();
        long documento = registrar(campos("referencia", referencia), contenido);
        api.get(archivo(institucion, documento), responsable);
        retirar(admin, institucion, documento, motivo);

        List<Map<String, Object>> filas = jdbc.queryForList("""
                select accion, detalle from auditoria
                where entidad = 'INSTITUCION' and entidad_id = ? order by id
                """, institucion);
        assertThat(filas).extracting(fila -> fila.get("accion")).containsExactly("INSTITUCION_DOCUMENTO_CARGADO",
                "INSTITUCION_DOCUMENTO_DESCARGADO", "INSTITUCION_DOCUMENTO_RETIRADO");
        String base = "documentoId=" + documento + "; tipo=CONVENIO; formato=application/pdf, tamano="
                + contenido.length + ", sha256=" + DatosDePrueba.sha256Hex(contenido);
        assertThat(filas).extracting(fila -> fila.get("detalle")).containsExactly(base, base,
                base + "; archivo eliminado del repositorio; motivo registrado");
        assertThat(filas.toString()).doesNotContain(referencia, motivo, NOMBRE);
    }

    private String token(String rol, Long institucionId) {
        Cuenta cuenta = datos.usuario(rol, institucionId);
        return api.token(cuenta.usuario(), DatosDePrueba.CLAVE);
    }

    private static String ruta(Long institucionId) {
        return "/api/instituciones/" + institucionId + "/documentos-adhesion";
    }

    private static String archivo(Long institucionId, long documento) {
        return ruta(institucionId) + "/" + documento + "/archivo";
    }

    private static Map<String, String> campos(String... cambios) {
        Map<String, String> campos = new HashMap<>(Map.of("tipo", "CONVENIO", "referencia", "Convenio N.º 012-2026",
                "fechaDocumento", HOY.toString()));
        for (int i = 0; i < cambios.length; i += 2) {
            campos.put(cambios[i], cambios[i + 1]);
        }
        return campos;
    }

    private Respuesta cargar(Map<String, String> campos, byte[] contenido) {
        return api.multipart(ruta(institucion), admin, campos, NOMBRE, "application/pdf", contenido);
    }

    private long registrar(byte[] contenido) {
        return registrar(campos(), contenido);
    }

    private long registrar(Map<String, String> campos, byte[] contenido) {
        Respuesta respuesta = cargar(campos, contenido);
        assertThat(respuesta.estado()).as(respuesta.texto()).isEqualTo(201);
        return respuesta.json().get("id").asLong();
    }

    private Respuesta retirar(String token, Long institucionId, long documento, String motivo) {
        return api.post(ruta(institucionId) + "/" + documento + "/retiro", token, Map.of("motivo", motivo));
    }

    private List<JsonNode> listar(String token, Long institucionId) {
        Respuesta respuesta = api.get(ruta(institucionId), token);
        assertThat(respuesta.estado()).as(respuesta.texto()).isEqualTo(200);
        List<JsonNode> filas = new ArrayList<>();
        respuesta.json().forEach(filas::add);
        return filas;
    }

    private String rutaGuardada(long documento) {
        return jdbc.queryForObject("select archivo_ruta from institucion_documentos_adhesion where id = ?",
                String.class, documento);
    }

    private static boolean vacio(JsonNode fila, String campo) {
        JsonNode valor = fila.get(campo);
        return valor == null || valor.isNull();
    }

    private static Map<String, String> errores(Respuesta respuesta) {
        assertThat(respuesta.estado()).as(respuesta.texto()).isEqualTo(400);
        Map<String, String> errores = new HashMap<>();
        JsonNode nodo = respuesta.json().get("errores");
        nodo.propertyNames().forEach(campo -> errores.put(campo, nodo.get(campo).asString()));
        return errores;
    }

    private HttpResponse<String> enviarConCabeceras(Map<String, String> campos, byte[] contenido) throws Exception {
        String limite = "----tipi" + System.nanoTime();
        ByteArrayOutputStream cuerpo = new ByteArrayOutputStream();
        for (Map.Entry<String, String> campo : campos.entrySet()) {
            cuerpo.write(("--" + limite + "\r\nContent-Disposition: form-data; name=\"" + campo.getKey()
                    + "\"\r\n\r\n" + campo.getValue() + "\r\n").getBytes(StandardCharsets.UTF_8));
        }
        cuerpo.write(("--" + limite + "\r\nContent-Disposition: form-data; name=\"archivo\"; filename=\"" + NOMBRE
                + "\"\r\nContent-Type: application/pdf\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        cuerpo.write(contenido);
        cuerpo.write(("\r\n--" + limite + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + puerto + ruta(institucion)))
                .header("Content-Type", "multipart/form-data; boundary=" + limite)
                .header("Authorization", "Bearer " + admin)
                .POST(HttpRequest.BodyPublishers.ofByteArray(cuerpo.toByteArray())).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static byte[] pdf() {
        return pdf(false);
    }

    private static byte[] pdfConCodigo() {
        return pdf(true);
    }

    private static byte[] pdf(boolean conCodigo) {
        try (PDDocument documento = new PDDocument(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            documento.addPage(new PDPage());
            documento.getDocumentInformation().setTitle("Documento ficticio " + DatosDePrueba.sufijo());
            if (conCodigo) {
                documento.getDocumentCatalog().setOpenAction(new PDActionJavaScript("app.alert('TIPI');"));
            }
            documento.save(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] imagen(String formato) {
        try (ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            ImageIO.write(new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB), formato, salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
