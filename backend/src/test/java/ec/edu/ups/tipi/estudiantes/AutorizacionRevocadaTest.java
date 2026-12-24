package ec.edu.ups.tipi.estudiantes;

import ec.edu.ups.tipi.apoyo.ClienteApi;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.Respuesta;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AutorizacionRevocadaTest {

    private static final String EXIGE_DOCUMENTO_NUEVO =
            "Para otorgar nuevamente una autorización revocada, cargue un documento firmado nuevo.";
    private static final String DOCUMENTO_REPETIDO =
            "Ese documento es el de la autorización revocada. Cargue uno firmado después de la revocación.";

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
    private Long estudiante;
    private String token;

    @BeforeEach
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
        Long institucion = datos.institucion();
        estudiante = datos.estudiante(institucion);
        token = api.token(datos.usuario("RESP_INSTITUCIONAL", institucion).usuario(), DatosDePrueba.CLAVE);
    }

    @ParameterizedTest(name = "{0} pasando por {1}")
    @CsvSource({
            "PARTICIPACION, ''",
            "PARTICIPACION, PENDIENTE",
            "PARTICIPACION, NO_OTORGADA",
            "PARTICIPACION, PENDIENTE NO_OTORGADA PENDIENTE",
            "USO_IMAGEN, ''",
            "USO_IMAGEN, PENDIENTE",
            "USO_IMAGEN, NO_OTORGADA",
            "USO_IMAGEN, NO_OTORGADA PENDIENTE NO_OTORGADA"
    })
    void trasUnaRevocacionSoloSeOtorgaConUnDocumentoNuevo(TipoAutorizacion tipo, String intermedios) {
        otorgarYRevocar(tipo, Formato.PDF.generar());
        for (String intermedio : intermedios.isEmpty() ? new String[0] : intermedios.split(" ")) {
            assertThat(cambiar(tipo, intermedio).estado()).isEqualTo(200);
        }
        Map<String, Object> antes = fila(tipo);

        comprobarConflicto(cambiar(tipo, "OTORGADA"), EXIGE_DOCUMENTO_NUEVO);
        assertThat(fila(tipo)).isEqualTo(antes);

        assertThat(cargar(tipo, Formato.PDF, Formato.PDF.generar()).estado()).isEqualTo(200);
        assertThat(cambiar(tipo, "OTORGADA").estado()).isEqualTo(200);
        assertThat(fila(tipo)).containsEntry("estado", "OTORGADA");
    }

    @ParameterizedTest(name = "{0} en {1} pasando por {2}")
    @CsvSource({
            "PARTICIPACION, PDF, ''",
            "PARTICIPACION, JPG, ''",
            "PARTICIPACION, PDF, PENDIENTE",
            "PARTICIPACION, JPG, NO_OTORGADA",
            "USO_IMAGEN, PDF, ''",
            "USO_IMAGEN, JPG, ''",
            "USO_IMAGEN, PDF, NO_OTORGADA",
            "USO_IMAGEN, JPG, PENDIENTE"
    })
    void elDocumentoDeLaAutorizacionRevocadaNoSeVuelveACargar(TipoAutorizacion tipo, Formato formato,
                                                              String intermedio) {
        byte[] documento = formato.generar();
        otorgarYRevocar(tipo, formato, documento);
        if (!intermedio.isEmpty()) {
            assertThat(cambiar(tipo, intermedio).estado()).isEqualTo(200);
        }

        comprobarQueNoSeCarga(tipo, formato, documento);
        comprobarConflicto(cambiar(tipo, "OTORGADA"), EXIGE_DOCUMENTO_NUEVO);
    }

    @ParameterizedTest
    @EnumSource(Formato.class)
    void elArchivoDescargadoDelSistemaTampocoValeComoNuevo(Formato formato) {
        otorgarYRevocar(TipoAutorizacion.PARTICIPACION, formato, formato.generar());
        Respuesta descarga = api.get(ruta(TipoAutorizacion.PARTICIPACION) + "/documento", token);
        assertThat(descarga.estado()).isEqualTo(200);

        comprobarQueNoSeCarga(TipoAutorizacion.PARTICIPACION, formato, descarga.cuerpo());
    }

    @ParameterizedTest
    @EnumSource(Formato.class)
    void unaSegundaRevocacionVuelveAExigirOtroDocumento(Formato formato) {
        TipoAutorizacion tipo = TipoAutorizacion.PARTICIPACION;
        otorgarYRevocar(tipo, formato, formato.generar());

        byte[] segundo = formato.generar();
        assertThat(cargar(tipo, formato, segundo).estado()).isEqualTo(200);
        assertThat(cargar(tipo, formato, segundo).estado()).isEqualTo(200);
        assertThat(cambiar(tipo, "OTORGADA").estado()).isEqualTo(200);
        assertThat(cambiar(tipo, "OTORGADA").estado()).isEqualTo(200);
        assertThat(cambiar(tipo, "REVOCADA").estado()).isEqualTo(200);

        assertThat(cambiar(tipo, "PENDIENTE").estado()).isEqualTo(200);
        comprobarConflicto(cambiar(tipo, "OTORGADA"), EXIGE_DOCUMENTO_NUEVO);
        comprobarQueNoSeCarga(tipo, formato, segundo);

        assertThat(cargar(tipo, formato, formato.generar()).estado()).isEqualTo(200);
        assertThat(cambiar(tipo, "OTORGADA").estado()).isEqualTo(200);
    }

    @Test
    void unaAutorizacionYaOtorgadaConElDocumentoRevocadoNoSeGuardaOtraVezComoOtorgada() {
        TipoAutorizacion tipo = TipoAutorizacion.PARTICIPACION;
        otorgarYRevocar(tipo, Formato.PDF.generar());
        jdbc.update("update autorizaciones_estudiante set estado = 'OTORGADA' where estudiante_id = ? and tipo = ?",
                estudiante, tipo.name());

        comprobarConflicto(cambiar(tipo, "OTORGADA"), EXIGE_DOCUMENTO_NUEVO);
        assertThat(cambiar(tipo, "REVOCADA").estado()).isEqualTo(200);
    }

    @ParameterizedTest
    @EnumSource(TipoAutorizacion.class)
    void unaAutorizacionSinRevocacionesConservaSuComportamiento(TipoAutorizacion tipo) {
        byte[] documento = Formato.JPG.generar();
        assertThat(cambiar(tipo, "OTORGADA").detalle())
                .isEqualTo("Cargue primero el documento firmado por el representante legal.");
        assertThat(cargar(tipo, Formato.JPG, documento).estado()).isEqualTo(200);
        assertThat(cambiar(tipo, "NO_OTORGADA").estado()).isEqualTo(200);
        assertThat(cambiar(tipo, "PENDIENTE").estado()).isEqualTo(200);
        assertThat(cargar(tipo, Formato.JPG, documento).estado()).isEqualTo(200);
        assertThat(cambiar(tipo, "OTORGADA").estado()).isEqualTo(200);
        assertThat(cargar(tipo, Formato.JPG, documento).estado()).isEqualTo(200);
        assertThat(cambiar(tipo, "OTORGADA").estado()).isEqualTo(200);
        assertThat(fila(tipo)).containsEntry("estado", "OTORGADA").containsEntry("revocado_en", null);
    }

    private void otorgarYRevocar(TipoAutorizacion tipo, byte[] pdf) {
        otorgarYRevocar(tipo, Formato.PDF, pdf);
    }

    private void otorgarYRevocar(TipoAutorizacion tipo, Formato formato, byte[] documento) {
        assertThat(cargar(tipo, formato, documento).estado()).isEqualTo(200);
        assertThat(cambiar(tipo, "OTORGADA").estado()).isEqualTo(200);
        assertThat(cambiar(tipo, "REVOCADA").estado()).isEqualTo(200);
    }

    private void comprobarQueNoSeCarga(TipoAutorizacion tipo, Formato formato, byte[] documento) {
        Map<String, Object> antes = fila(tipo);
        long archivos = archivosGuardados();
        long cargas = cargasAuditadas();

        comprobarConflicto(cargar(tipo, formato, documento), DOCUMENTO_REPETIDO);

        assertThat(fila(tipo)).isEqualTo(antes);
        assertThat(datos.almacenamiento().resolve((String) antes.get("documento_ruta"))).isRegularFile();
        assertThat(archivosGuardados()).isEqualTo(archivos);
        assertThat(cargasAuditadas()).isEqualTo(cargas);
    }

    private static void comprobarConflicto(Respuesta respuesta, String detalle) {
        assertThat(respuesta.estado()).as(respuesta.texto()).isEqualTo(409);
        assertThat(respuesta.detalle()).isEqualTo(detalle);
    }

    private Respuesta cargar(TipoAutorizacion tipo, Formato formato, byte[] documento) {
        return api.multipart(ruta(tipo) + "/documento", token, Map.of(), "autorizacion." + formato.extension,
                formato.mime, documento);
    }

    private Respuesta cambiar(TipoAutorizacion tipo, String estado) {
        Map<String, Object> cuerpo = new HashMap<>();
        cuerpo.put("estado", estado);
        cuerpo.put("fechaRegistro", LocalDate.now().minusDays(1).toString());
        cuerpo.put("observacion", "Registro sintético");
        cuerpo.put("representante", Map.of("nombres", "María José", "apellidos", "Pérez Loor",
                "cedula", "0926687856", "parentesco", "MADRE", "telefono", "0991234567"));
        return api.put(ruta(tipo), token, cuerpo);
    }

    private String ruta(TipoAutorizacion tipo) {
        return "/api/estudiantes/" + estudiante + "/autorizaciones/" + tipo;
    }

    private Map<String, Object> fila(TipoAutorizacion tipo) {
        return jdbc.queryForMap("select * from autorizaciones_estudiante where estudiante_id = ? and tipo = ?",
                estudiante, tipo.name());
    }

    private long cargasAuditadas() {
        return jdbc.queryForObject("select count(*) from auditoria where accion = 'AUTORIZACION_DOCUMENTO_CARGADO' "
                + "and entidad = 'ESTUDIANTE' and entidad_id = ?", Long.class, estudiante);
    }

    private long archivosGuardados() {
        try (Stream<Path> archivos = Files.walk(datos.almacenamiento().resolve("autorizaciones"))) {
            return archivos.filter(Files::isRegularFile).count();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private enum Formato {
        PDF("pdf", "application/pdf") {
            @Override
            byte[] crear() throws IOException {
                try (PDDocument documento = new PDDocument();
                     ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
                    documento.addPage(new PDPage(PDRectangle.A4));
                    documento.getDocumentInformation().setTitle(UUID.randomUUID().toString());
                    documento.save(salida);
                    return salida.toByteArray();
                }
            }
        },
        JPG("jpg", "image/jpeg") {
            @Override
            byte[] crear() throws IOException {
                BufferedImage imagen = new BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB);
                Random azar = new Random(UUID.randomUUID().getMostSignificantBits());
                for (int x = 0; x < imagen.getWidth(); x++) {
                    for (int y = 0; y < imagen.getHeight(); y++) {
                        imagen.setRGB(x, y, azar.nextInt(0x1000000));
                    }
                }
                ByteArrayOutputStream salida = new ByteArrayOutputStream();
                ImageIO.write(imagen, "jpeg", salida);
                return salida.toByteArray();
            }
        };

        private final String extension;
        private final String mime;

        Formato(String extension, String mime) {
            this.extension = extension;
            this.mime = mime;
        }

        abstract byte[] crear() throws IOException;

        byte[] generar() {
            try {
                return crear();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}
