package ec.edu.ups.tipi.certificados;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import ec.edu.ups.tipi.apoyo.ClienteApi;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.DatosDePrueba.Cuenta;
import ec.edu.ups.tipi.apoyo.Respuesta;
import ec.edu.ups.tipi.apoyo.ResultadosB7;
import ec.edu.ups.tipi.correo.AvisoCorreoRepository;
import ec.edu.ups.tipi.correo.TipoAviso;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class CertificadoAlteradoTest {

    private static final String HUELLA_HEX = "^[0-9a-f]{64}$";
    private static final Path COMPROBAR_ARCHIVO = Paths.get("..", "web", "src", "components", "verificacion",
            "ComprobarArchivo.tsx");
    private static final List<List<Object>> FILAS = new ArrayList<>();
    private static final String ESTADO_RECHAZO_BD = "23TP1";
    private static final Duration ESPERA_DEL_AVISO = Duration.ofSeconds(30);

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
    private Cuenta admin;
    private String tokenAdmin;

    @BeforeEach
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
        admin = datos.usuario("ADMIN", null);
        tokenAdmin = api.token(admin.usuario(), DatosDePrueba.CLAVE);
        when(remitente.createMimeMessage()).thenAnswer(i -> new MimeMessage(Session.getInstance(new Properties())));
        doReturn(0L).when(historial).countByTipoAndEstadoAndFechaAfter(eq(TipoAviso.CERTIFICADO_ALTERADO), any(),
                any());
        doReturn(0L).when(historial).countByTipoAndEstadoAndFechaAfter(eq(TipoAviso.CERTIFICADO_SIN_ARCHIVO), any(),
                any());
        clearInvocations(remitente);
    }

    @AfterAll
    static void escribirResultados() {
        List<List<Object>> filas;
        synchronized (FILAS) {
            filas = new ArrayList<>(FILAS);
        }
        filas.sort(Comparator.comparing(fila -> (Integer) fila.get(0)));
        ResultadosB7.escribir("certificados.csv",
                List.of("caso", "variante", "control", "esperado", "obtenido", "resultado"), filas);
    }

    @Test
    void elCertificadoOriginalVerificaYNoExponeDatosPersonales() throws Exception {
        Emitido emitido = emitir(true);
        byte[] pdf = descargar(emitido);
        Respuesta verificacion = api.get("/api/publico/certificados/" + emitido.codigo(), null);
        assertEquals(200, verificacion.estado(), verificacion.texto());
        JsonNode cuerpo = verificacion.json();
        String huella = cuerpo.get("archivoHash").asString();

        anotar(1, "Original", "Huella SHA-256 del PDF descargado igual a archivoHash", "coincide",
                DatosDePrueba.sha256Hex(pdf).equals(huella) ? "coincide" : "no coincide");
        anotar(1, "Original", "Campo valido de la verificación pública", "true",
                String.valueOf(cuerpo.get("valido").asBoolean()));
        anotar(1, "Original", "Formato de archivoHash", "hexadecimal minúsculo de 64",
                huella.matches(HUELLA_HEX) ? "hexadecimal minúsculo de 64" : huella);

        Set<String> campos = new HashSet<>(cuerpo.propertyNames());
        Set<String> esperados = Set.of("codigoVerificacion", "valido", "estado", "tipo", "titulo",
                "institucionNombre", "fechaEmision", "fechaAnulacion", "archivoHash", "mensaje");
        anotar(1, "Original", "Campos de la verificación pública", "sin datos personales",
                esperados.containsAll(campos) ? "sin datos personales" : "campos extra: " + campos);
        String texto = verificacion.texto();
        boolean exponeDatos = texto.contains(emitido.nombres()) || texto.contains(emitido.apellidos())
                || texto.contains(emitido.cedulaRepresentante()) || texto.toLowerCase(Locale.ROOT).contains("cedula");
        anotar(1, "Original", "Nombre, apellidos y cédula en la respuesta", "ausentes",
                exponeDatos ? "presentes" : "ausentes");

        String componente = Files.readString(COMPROBAR_ARCHIVO, StandardCharsets.UTF_8);
        boolean mismoFormato = componente.contains("crypto.subtle.digest(\"SHA-256\"")
                && componente.contains("padStart(2, \"0\")")
                && componente.contains("huella.toLowerCase()")
                && DatosDePrueba.sha256Hex(pdf).equals(huella.toLowerCase(Locale.ROOT));
        anotar(1, "Original", "Huella calculada como ComprobarArchivo.tsx (SHA-256, hex minúsculo)", "igual",
                mismoFormato ? "igual" : "distinto");

        String enlace = leerQr(pdf);
        anotar(1, "Original", "Enlace del código QR decodificado con ZXing",
                baseFrontend + "/verificar?codigo=" + emitido.codigo(), enlace);

        String textoPdf = textoDelPdf(pdf);
        anotar(1, "Original", "El PDF muestra el código de verificación", "sí",
                textoPdf.contains(emitido.codigo()) ? "sí" : "no");
    }

    @Test
    void lasSeisAlteracionesDelPdfNoPasanLaVerificacion() throws Exception {
        Emitido primero = emitir(false);
        Emitido segundo = emitir(false);
        byte[] original = descargar(primero);
        byte[] otro = descargar(segundo);
        String huellaRegistrada = api.get("/api/publico/certificados/" + primero.codigo(), null)
                .json().get("archivoHash").asString();
        assertEquals(DatosDePrueba.sha256Hex(original), huellaRegistrada);

        Map<String, byte[]> variantes = new LinkedHashMap<>();
        variantes.put("Un byte cambiado", unByteCambiado(original));
        variantes.put("Bytes agregados al final (actualización incremental)", actualizacionIncremental(original));
        variantes.put("Texto editado con PDFBox", textoEditado(original));
        variantes.put("PDF reguardado con PDFBox sin cambios visibles", reguardado(original));
        variantes.put("Archivo truncado", Arrays.copyOf(original, original.length / 2));
        variantes.put("Otro certificado válido presentado con el código del primero", otro);

        int detectadas = 0;
        for (Map.Entry<String, byte[]> variante : variantes.entrySet()) {
            byte[] bytes = variante.getValue();
            assertFalse(Arrays.equals(original, bytes), variante.getKey());
            boolean pasa = DatosDePrueba.sha256Hex(bytes).equals(huellaRegistrada);
            if (!pasa) {
                detectadas++;
            }
            anotar(2, variante.getKey(), "Huella SHA-256 frente a archivoHash de " + primero.codigo(),
                    "no pasa", pasa ? "pasa" : "no pasa");
        }

        byte[] incremental = variantes.get("Bytes agregados al final (actualización incremental)");
        try (PDDocument documento = Loader.loadPDF(incremental)) {
            anotar(2, "Bytes agregados al final (actualización incremental)",
                    "Un lector de PDF lo sigue abriendo con el mismo texto", "sí",
                    documento.getNumberOfPages() == 1 && textoDelPdf(incremental).equals(textoDelPdf(original))
                            ? "sí" : "no");
        }
        anotar(2, "Todas", "Porcentaje de alteraciones detectadas", "100.0",
                String.format(Locale.ROOT, "%.1f", 100.0 * detectadas / variantes.size()));
    }

    @Test
    void unPdfAlteradoEnDiscoNoSeEntregaYQuedaEnElLogYEnLaAuditoria(CapturedOutput salida) throws Exception {
        Emitido emitido = emitir(true);
        byte[] original = descargar(emitido);
        long descargasAntes = auditoria(emitido.id(), "CERTIFICADO_DESCARGADO");
        String ipDeLaDescarga = jdbc.queryForObject("""
                select ip from auditoria where entidad = 'CERTIFICADO' and entidad_id = ?
                    and accion = 'CERTIFICADO_DESCARGADO' and usuario_id = ?
                order by id desc limit 1
                """, String.class, emitido.id(), admin.id());
        String ruta = jdbc.queryForObject("select archivo_ruta from certificados where id = ?", String.class,
                emitido.id());
        Path archivo = datos.almacenamiento().resolve(ruta);
        assertArrayEquals(original, Files.readAllBytes(archivo));
        byte[] alterado = unByteCambiado(original);
        Files.write(archivo, alterado);

        int inicioLog = salida.getAll().length();
        Respuesta descarga = api.get("/api/certificados/" + emitido.id() + "/pdf", tokenAdmin);
        String log = salida.getAll().substring(inicioLog);

        String variante = "PDF alterado en el almacenamiento";
        anotar(3, variante, "Descarga autenticada como ADMIN", "500", String.valueOf(descarga.estado()));
        anotar(3, variante, "Mensaje al usuario", "huella no coincide",
                descarga.detalle().contains("no coincide con su huella registrada") ? "huella no coincide"
                        : descarga.detalle());
        anotar(3, variante, "Línea ERROR en el log con el id del certificado", "sí",
                log.contains("El PDF del certificado " + emitido.id() + " no coincide con su huella registrada")
                        ? "sí" : "no");
        anotar(3, variante, "Bytes entregados al cliente", "ninguno del PDF",
                descarga.texto().startsWith("%PDF") ? "PDF entregado" : "ninguno del PDF");
        anotar(3, variante, "Nuevos registros CERTIFICADO_DESCARGADO en auditoría", "0",
                String.valueOf(auditoria(emitido.id(), "CERTIFICADO_DESCARGADO") - descargasAntes));
        anotar(3, variante, "Registro en auditoría del intento con huella distinta", "se registra",
                auditoriaDeHuella(emitido.id()) == 0 ? "no se registra" : "se registra");

        List<Map<String, Object>> intentos = registrosDeHuella(emitido.id());
        anotar(3, variante, "Registros del intento en auditoría", "1", String.valueOf(intentos.size()));
        Map<String, Object> intento = intentos.get(0);
        anotar(3, variante, "Acción del registro del intento", "CERTIFICADO_HUELLA_ALTERADA",
                String.valueOf(intento.get("accion")));
        anotar(3, variante, "usuario_id del registro", String.valueOf(admin.id()),
                String.valueOf(intento.get("usuario_id")));
        anotar(3, variante, "Identificador del registro", admin.usuario(), String.valueOf(intento.get("identificador")));
        Object ip = intento.get("ip");
        anotar(3, variante, "IP del registro", "no nula", ip == null ? "nula" : "no nula");
        anotar(3, variante, "IP igual a la de CERTIFICADO_DESCARGADO del mismo ADMIN", ipDeLaDescarga,
                String.valueOf(ip));

        String detalle = String.valueOf(intento.get("detalle"));
        String codigoInterno = jdbc.queryForObject("select codigo_interno from estudiantes where id = ?",
                String.class, emitido.estudianteId());
        String esperado = "codigo=" + codigoInterno + ", verificacion=" + emitido.codigo()
                + ", huellaRegistrada=" + DatosDePrueba.sha256Hex(original)
                + ", huellaCalculada=" + DatosDePrueba.sha256Hex(alterado)
                + ", tamanoRegistrado=" + original.length + ", tamanoLeido=" + alterado.length;
        anotar(3, variante, "Detalle con el código EST-, las dos huellas y los dos tamaños", esperado, detalle);
        anotar(3, variante, "Huella registrada y huella calculada en el detalle", "distintas",
                detalle.contains("huellaRegistrada=" + DatosDePrueba.sha256Hex(alterado)) ? "iguales" : "distintas");
        boolean exponeDatos = detalle.contains(emitido.nombres()) || detalle.contains(emitido.apellidos())
                || detalle.contains(emitido.cedulaRepresentante());
        anotar(3, variante, "Nombres, apellidos y cédula del representante en el detalle", "ausentes",
                exponeDatos ? "presentes" : "ausentes");
        anotar(3, variante, "Ruta del almacenamiento en el detalle", "ausente",
                detalle.contains(ruta) || detalle.contains(datos.almacenamiento().toString()) ? "presente" : "ausente");

        Map<String, Object> aviso = esperarAvisos(emitido.id(), 1).get(0);
        boolean correoEnviado = "ENVIADO".equals(aviso.get("estado")) && seEnvioCorreo();
        anotar(3, variante, "Aviso por correo a los administradores", "se envía",
                correoEnviado ? "se envía" : "no se envía (" + aviso.get("estado") + ")");

        clearInvocations(remitente);
        String segundo = "Segundo intento sobre el mismo PDF alterado";
        Respuesta repeticion = api.get("/api/certificados/" + emitido.id() + "/pdf", tokenAdmin);
        anotar(3, segundo, "Descarga autenticada como ADMIN", "500", String.valueOf(repeticion.estado()));
        Map<String, Object> repetido = esperarAvisos(emitido.id(), 2).get(1);
        boolean omitido = "OMITIDO".equals(repetido.get("estado"))
                && "Este certificado ya se avisó por correo.".equals(repetido.get("mensaje_error"))
                && !seEnvioCorreo();
        anotar(3, segundo, "Un solo aviso por certificado", "el segundo intento queda OMITIDO",
                omitido ? "el segundo intento queda OMITIDO"
                        : repetido.get("estado") + ", " + repetido.get("mensaje_error") + ", correo "
                          + (seEnvioCorreo() ? "enviado" : "no enviado"));
        long huellasAlteradas = auditoria(emitido.id(), "CERTIFICADO_HUELLA_ALTERADA");
        anotar(3, segundo, "Registros CERTIFICADO_HUELLA_ALTERADA tras los dos intentos", "2",
                String.valueOf(huellasAlteradas));

        Files.write(archivo, original);
        anotar(3, "PDF restaurado", "Descarga después de restaurar el archivo original", "200",
                String.valueOf(api.get("/api/certificados/" + emitido.id() + "/pdf", tokenAdmin).estado()));
        anotar(3, "PDF restaurado", "Nuevos registros CERTIFICADO_HUELLA_ALTERADA tras la descarga correcta", "0",
                String.valueOf(auditoria(emitido.id(), "CERTIFICADO_HUELLA_ALTERADA") - huellasAlteradas));
    }

    @Test
    void unPdfBorradoDelAlmacenamientoSeExplicaAlUsuarioYSeAvisaUnaSolaVezPorCorreo() throws Exception {
        Emitido emitido = emitir(true);
        byte[] original = descargar(emitido);
        String ruta = jdbc.queryForObject("select archivo_ruta from certificados where id = ?", String.class,
                emitido.id());
        Path archivo = datos.almacenamiento().resolve(ruta);
        Files.delete(archivo);

        String variante = "PDF borrado del almacenamiento";
        Respuesta descarga = api.get("/api/certificados/" + emitido.id() + "/pdf", tokenAdmin);
        anotar(3, variante, "Descarga autenticada como ADMIN", "404", String.valueOf(descarga.estado()));
        anotar(3, variante, "Mensaje al usuario", "PDF no disponible en el servidor",
                descarga.detalle().contains("El PDF del certificado " + emitido.codigo()
                        + " no está disponible en el servidor") ? "PDF no disponible en el servidor"
                        : descarga.detalle());
        Map<String, Object> primero = esperarAvisos(emitido.id(), 1).get(0);
        boolean primeroEnviado = "ENVIADO".equals(primero.get("estado")) && seEnvioCorreo();

        clearInvocations(remitente);
        api.get("/api/certificados/" + emitido.id() + "/pdf", tokenAdmin);
        Map<String, Object> segundo = esperarAvisos(emitido.id(), 2).get(1);
        boolean segundoOmitido = "OMITIDO".equals(segundo.get("estado")) && !seEnvioCorreo();
        String tipos = String.join(",", jdbc.queryForList(
                "select tipo from avisos_correo where certificado_id = ? order by id", String.class, emitido.id()));
        anotar(3, variante, "Aviso por correo del PDF que falta", "se envía una sola vez",
                primeroEnviado && segundoOmitido && "CERTIFICADO_SIN_ARCHIVO,CERTIFICADO_SIN_ARCHIVO".equals(tipos)
                        ? "se envía una sola vez"
                        : primero.get("estado") + " y " + segundo.get("estado") + " (" + tipos + ")");

        Files.write(archivo, original);
        anotar(3, "PDF restaurado tras el borrado", "Descarga después de restaurar el archivo original", "200",
                String.valueOf(api.get("/api/certificados/" + emitido.id() + "/pdf", tokenAdmin).estado()));
    }

    @Test
    void lasAlteracionesDirectasEnLaBaseSonRechazadasPorElDisparador() {
        Emitido emitido = emitir(false);
        Emitido otro = emitir(false);
        Long id = emitido.id();

        rechazoEnBase(4, "UPDATE archivo_hash", id,
                "update certificados set archivo_hash = ? where id = ?", "f".repeat(64), id);
        rechazoEnBase(4, "UPDATE titulo", id,
                "update certificados set titulo = ? where id = ?", "Título alterado por fuera del sistema", id);
        rechazoEnBase(4, "UPDATE estudiante_id", id,
                "update certificados set estudiante_id = ? where id = ?", otro.estudianteId(), id);
        rechazoEnBase(4, "UPDATE codigo_verificacion", id,
                "update certificados set codigo_verificacion = ? where id = ?",
                DatosDePrueba.codigoVerificacion(), id);
        rechazoEnBase(4, "DELETE", id, "delete from certificados where id = ?", id);

        Respuesta verificacion = api.get("/api/publico/certificados/" + emitido.codigo(), null);
        anotar(4, "Después de los intentos", "Verificación pública del certificado", "válido",
                verificacion.json().get("valido").asBoolean() ? "válido" : "no válido");
    }

    @Test
    void unCodigoAlteradoNoEncuentraOtroCertificadoYLasVariantesDeEscrituraSeNormalizan() {
        Emitido emitido = emitir(false);
        String codigo = emitido.codigo();

        String unCaracter = cambiarUnCaracter(codigo);
        assertEquals(0, jdbc.queryForObject("select count(*) from certificados where codigo_verificacion = ?",
                Long.class, unCaracter));
        anotar(5, "Un carácter cambiado (" + unCaracter + ")", "GET /api/publico/certificados/{codigo}", "404",
                String.valueOf(api.get("/api/publico/certificados/" + unCaracter, null).estado()));
        anotar(5, "Formato inválido (TIPI-12)", "GET /api/publico/certificados/{codigo}", "400",
                String.valueOf(api.get("/api/publico/certificados/TIPI-12", null).estado()));
        anotar(5, "Prefijo distinto (ABCD-" + codigo.substring(5) + ")", "GET /api/publico/certificados/{codigo}",
                "400", String.valueOf(api.get("/api/publico/certificados/ABCD-" + codigo.substring(5), null).estado()));

        String forzado = codigoConCerosYUnos();
        Long certificadoForzado = certificadoConCodigo(forzado);
        assertNotNull(certificadoForzado);
        String variante = forzado.toLowerCase(Locale.ROOT).replace('-', ' ').replace('0', 'o').replace('1', 'l');
        Respuesta normalizada = api.get("/api/publico/certificados/" + variante.replace(" ", "%20"), null);
        anotar(5, "Minúsculas, espacios, O por 0 y L por 1 (" + variante + ")",
                "GET /api/publico/certificados/{codigo}", "200 " + forzado,
                normalizada.estado() + " " + (normalizada.exitosa()
                        ? normalizada.json().get("codigoVerificacion").asString() : normalizada.detalle()));
        String sinGuiones = forzado.replace("-", "");
        Respuesta compacta = api.get("/api/publico/certificados/" + sinGuiones, null);
        anotar(5, "Sin guiones (" + sinGuiones + ")", "GET /api/publico/certificados/{codigo}", "200 " + forzado,
                compacta.estado() + " " + (compacta.exitosa()
                        ? compacta.json().get("codigoVerificacion").asString() : compacta.detalle()));
    }

    @Test
    void unCertificadoAnuladoYaNoEsValidoNiSeDescargaNiSeModifica() {
        Emitido emitido = emitir(false);
        Respuesta anulacion = api.patch("/api/certificados/" + emitido.id() + "/anulacion", tokenAdmin,
                Map.of("motivo", "Emitido por error en la prueba de alteraciones"));
        anotar(6, "Anulación", "PATCH /api/certificados/{id}/anulacion", "200", String.valueOf(anulacion.estado()));

        JsonNode verificacion = api.get("/api/publico/certificados/" + emitido.codigo(), null).json();
        anotar(6, "Anulado", "Campo valido de la verificación pública", "false",
                String.valueOf(verificacion.get("valido").asBoolean()));
        JsonNode huella = verificacion.get("archivoHash");
        anotar(6, "Anulado", "Campo archivoHash de la verificación pública", "null",
                huella == null || huella.isNull() ? "null" : huella.asString());
        anotar(6, "Anulado", "GET /api/certificados/{id}/pdf como ADMIN", "409",
                String.valueOf(api.get("/api/certificados/" + emitido.id() + "/pdf", tokenAdmin).estado()));
        anotar(6, "Anulado", "Segunda anulación", "409", String.valueOf(api.patch(
                "/api/certificados/" + emitido.id() + "/anulacion", tokenAdmin,
                Map.of("motivo", "Intento repetido de anulación del certificado")).estado()));

        rechazoEnBase(6, "UPDATE de un anulado para volverlo EMITIDO", emitido.id(), """
                update certificados set estado = 'EMITIDO', anulado_por = null, fecha_anulacion = null,
                    motivo_anulacion = null
                where id = ?
                """, emitido.id());
        rechazoEnBase(6, "UPDATE del motivo de un anulado", emitido.id(),
                "update certificados set motivo_anulacion = ? where id = ?", "Motivo reescrito por fuera del sistema",
                emitido.id());
        rechazoEnBase(6, "DELETE de un anulado", emitido.id(), "delete from certificados where id = ?",
                emitido.id());
    }

    private Emitido emitir(boolean conRepresentante) {
        Long institucion = datos.institucion();
        Integer periodo = datos.periodo();
        Cuenta cuentaDocente = datos.usuario("DOCENTE", institucion);
        Long docente = datos.docente(institucion, cuentaDocente.id());
        Long club = datos.club(institucion, periodo, docente, 20);
        Long estudiante = datos.estudiante(institucion);
        datos.autorizarParticipacion(estudiante, conRepresentante);
        datos.inscripcion(estudiante, club, institucion, periodo);
        Long inscripcionCurso = inscripcionCursoAprobada(estudiante, club, institucion);

        Respuesta emision = api.post("/api/certificados", tokenAdmin,
                Map.of("tipo", "APROBACION_CURSO", "inscripcionCursoId", inscripcionCurso));
        assertEquals(201, emision.estado(), emision.texto());
        JsonNode certificado = emision.json();
        Map<String, Object> estudianteBd = jdbc.queryForMap("select nombres, apellidos from estudiantes where id = ?",
                estudiante);
        String cedula = jdbc.queryForObject("""
                select coalesce(representante_cedula, '') from autorizaciones_estudiante
                where estudiante_id = ? and tipo = 'PARTICIPACION'
                """, String.class, estudiante);
        return new Emitido(certificado.get("id").asLong(), certificado.get("codigoVerificacion").asString(),
                estudiante, (String) estudianteBd.get("nombres"), (String) estudianteBd.get("apellidos"),
                cedula.isEmpty() ? "sin-cedula-" + UUID.randomUUID() : cedula);
    }

    private Long inscripcionCursoAprobada(Long estudiante, Long club, Long institucion) {
        Long curso = jdbc.queryForObject("""
                insert into cursos (club_id, institucion_id, nombre, nivel, modalidad, lugar, fecha_inicio, fecha_fin,
                    cupo_maximo, estado)
                values (?, ?, ?, 'PRINCIPIANTE', 'PRESENCIAL', 'Laboratorio', current_date - 25, current_date - 1,
                    10, 'PLANIFICADO') returning id
                """, Long.class, club, institucion, "Programación de robots " + DatosDePrueba.sufijo());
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

    private Long certificadoConCodigo(String codigo) {
        Long institucion = datos.institucion();
        Integer periodo = datos.periodo();
        Long docente = datos.docente(institucion, datos.usuario("DOCENTE", institucion).id());
        Long club = datos.club(institucion, periodo, docente, 20);
        Long estudiante = datos.estudianteAutorizado(institucion);
        datos.inscripcion(estudiante, club, institucion, periodo);
        Long inscripcionCurso = inscripcionCursoAprobada(estudiante, club, institucion);
        String ruta = "certificados/b7/" + UUID.randomUUID() + ".pdf";
        byte[] contenido = ("%PDF-1.4 certificado sintetico " + codigo).getBytes(StandardCharsets.UTF_8);
        datos.escribir(ruta, contenido);
        return jdbc.queryForObject("""
                insert into certificados (codigo_verificacion, estudiante_id, institucion_id, club_id, tipo,
                    inscripcion_curso_id, titulo, fecha_emision, emitido_por, archivo_ruta, archivo_hash, archivo_tamano)
                values (?, ?, ?, ?, 'PARTICIPACION_CURSO', ?, 'Participación en el curso de robótica',
                    (now() at time zone 'America/Guayaquil')::date, 1, ?, ?, ?)
                returning id
                """, Long.class, codigo, estudiante, institucion, club, inscripcionCurso, ruta,
                DatosDePrueba.sha256Hex(contenido), contenido.length);
    }

    private String codigoConCerosYUnos() {
        for (int intento = 0; intento < 50; intento++) {
            String azar = DatosDePrueba.codigoVerificacion();
            String codigo = "TIPI-0" + azar.substring(6, 9) + "-1" + azar.substring(11, 14) + "-" + azar.substring(15);
            Long existentes = jdbc.queryForObject("select count(*) from certificados where codigo_verificacion = ?",
                    Long.class, codigo);
            if (existentes == 0) {
                return codigo;
            }
        }
        throw new IllegalStateException("No se encontró un código de verificación libre");
    }

    private String cambiarUnCaracter(String codigo) {
        char[] letras = codigo.toCharArray();
        int posicion = letras.length - 1;
        letras[posicion] = letras[posicion] == '7' ? '8' : '7';
        return new String(letras);
    }

    private void rechazoEnBase(int caso, String intento, Long id, String sql, Object... argumentos) {
        Map<String, Object> antes = jdbc.queryForMap("select * from certificados where id = ?", id);
        String estado;
        try {
            jdbc.update(sql, argumentos);
            estado = "aceptado";
        } catch (DataAccessException e) {
            estado = estadoSql(e);
        }
        Map<String, Object> despues = jdbc.queryForMap("select * from certificados where id = ?", id);
        anotar(caso, intento, "SQLState devuelto por PostgreSQL", ESTADO_RECHAZO_BD, estado);
        anotar(caso, intento, "Fila del certificado después del intento", "sin cambios",
                antes.equals(despues) ? "sin cambios" : "modificada");
    }

    private static String estadoSql(Throwable error) {
        for (Throwable causa = error; causa != null; causa = causa.getCause()) {
            if (causa instanceof SQLException sql && sql.getSQLState() != null) {
                return sql.getSQLState();
            }
        }
        return "sin SQLState";
    }

    private byte[] descargar(Emitido emitido) {
        Respuesta descarga = api.get("/api/certificados/" + emitido.id() + "/pdf", tokenAdmin);
        assertEquals(200, descarga.estado(), descarga.texto());
        assertTrue(descarga.texto().startsWith("%PDF"));
        return descarga.cuerpo();
    }

    private long auditoria(Long certificado, String accion) {
        return jdbc.queryForObject("""
                select count(*) from auditoria where entidad = 'CERTIFICADO' and entidad_id = ? and accion = ?
                """, Long.class, certificado, accion);
    }

    private long auditoriaDeHuella(Long certificado) {
        return jdbc.queryForObject("""
                select count(*) from auditoria where entidad = 'CERTIFICADO' and entidad_id = ?
                    and accion not in ('CERTIFICADO_EMITIDO', 'CERTIFICADO_DESCARGADO',
                        'CORREO_AVISO_CERTIFICADO_ENVIADO', 'CORREO_AVISO_CERTIFICADO_FALLIDO')
                """, Long.class, certificado);
    }

    private List<Map<String, Object>> registrosDeHuella(Long certificado) {
        return jdbc.queryForList("""
                select accion, usuario_id, identificador, ip, detalle from auditoria
                where entidad = 'CERTIFICADO' and entidad_id = ?
                    and accion not in ('CERTIFICADO_EMITIDO', 'CERTIFICADO_DESCARGADO',
                        'CORREO_AVISO_CERTIFICADO_ENVIADO', 'CORREO_AVISO_CERTIFICADO_FALLIDO')
                order by id
                """, certificado);
    }

    private List<Map<String, Object>> esperarAvisos(Long certificado, int cantidad) throws InterruptedException {
        Instant limite = Instant.now().plus(ESPERA_DEL_AVISO);
        while (Instant.now().isBefore(limite)) {
            List<Map<String, Object>> filas = jdbc.queryForList(
                    "select estado, mensaje_error from avisos_correo where certificado_id = ? order by id", certificado);
            if (filas.size() >= cantidad) {
                return filas;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("No se registraron " + cantidad + " avisos por correo del certificado " + certificado
                + " en " + ESPERA_DEL_AVISO.toSeconds() + " segundos");
    }

    private boolean seEnvioCorreo() {
        return mockingDetails(remitente).getInvocations().stream()
                .anyMatch(invocacion -> invocacion.getMethod().getName().equals("send"));
    }

    private static byte[] unByteCambiado(byte[] original) {
        byte[] copia = original.clone();
        int posicion = copia.length / 2;
        copia[posicion] = (byte) (copia[posicion] ^ 0x01);
        return copia;
    }

    private static byte[] actualizacionIncremental(byte[] original) {
        byte[] agregado = "\n% actualizacion incremental sin objetos nuevos\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);
        byte[] resultado = Arrays.copyOf(original, original.length + agregado.length);
        System.arraycopy(agregado, 0, resultado, original.length, agregado.length);
        return resultado;
    }

    private static byte[] textoEditado(byte[] original) {
        return transformar(original, documento -> {
            PDPage pagina = documento.getPage(0);
            try (PDPageContentStream lienzo = new PDPageContentStream(documento, pagina,
                    PDPageContentStream.AppendMode.APPEND, true, true)) {
                lienzo.beginText();
                lienzo.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 18);
                lienzo.newLineAtOffset(60, 60);
                lienzo.showText("Nombre del estudiante alterado");
                lienzo.endText();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return documento;
        });
    }

    private static byte[] reguardado(byte[] original) {
        return transformar(original, UnaryOperator.identity());
    }

    private static byte[] transformar(byte[] original, UnaryOperator<PDDocument> cambio) {
        try (PDDocument documento = Loader.loadPDF(original);
             ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            cambio.apply(documento).save(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String textoDelPdf(byte[] pdf) throws IOException {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(documento);
        }
    }

    private static String leerQr(byte[] pdf) throws Exception {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            BufferedImage imagen = new PDFRenderer(documento).renderImageWithDPI(0, 300);
            int[] pixeles = imagen.getRGB(0, 0, imagen.getWidth(), imagen.getHeight(), null, 0, imagen.getWidth());
            BinaryBitmap mapa = new BinaryBitmap(new HybridBinarizer(
                    new RGBLuminanceSource(imagen.getWidth(), imagen.getHeight(), pixeles)));
            Result resultado = new QRCodeReader().decode(mapa, Map.of(DecodeHintType.TRY_HARDER, Boolean.TRUE));
            return resultado.getText();
        }
    }

    private void anotar(int caso, String variante, String control, String esperado, String obtenido) {
        boolean pasa = esperado.equals(obtenido);
        synchronized (FILAS) {
            FILAS.add(List.of(caso, variante, control, esperado, obtenido, pasa ? "PASA" : "FALLA"));
        }
        assertEquals(esperado, obtenido, variante + " / " + control);
    }

    private record Emitido(Long id, String codigo, Long estudianteId, String nombres, String apellidos,
                           String cedulaRepresentante) {
    }
}
