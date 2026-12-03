package ec.edu.ups.tipi.respaldos;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

class GeneradorRespaldoTest {

    private static final String NOMBRE = "tipi-respaldo-20261203-023000.tipibak";
    private static final MetadatosRespaldo METADATOS =
            new MetadatosRespaldo("prueba", "22", "pg_dump (PostgreSQL) 16.4", "16.4");
    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-12-03T07:30:00Z"), ZoneId.of("America/Guayaquil"));
    private static final byte[] CONTENIDO_PDF = "%PDF-1.7 certificado con datos sensibles".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path temporal;

    private Path respaldos;
    private Path archivos;
    private byte[] clave;
    private byte[] volcado;
    private EjecutorPgDump pgDump;
    private GeneradorRespaldo generador;

    @BeforeEach
    void preparar() throws IOException {
        respaldos = Files.createDirectories(temporal.resolve("respaldos"));
        archivos = Files.createDirectories(temporal.resolve("archivos"));
        Files.createDirectories(archivos.resolve("evidencias/2026/11"));
        Files.createDirectories(archivos.resolve("certificados/2026/12"));
        Files.createDirectories(archivos.resolve("autorizaciones/2026/10"));
        Files.write(archivos.resolve("evidencias/2026/11/foto.jpg"), CifradoRespaldoTest.aleatorio(70_000));
        Files.write(archivos.resolve("certificados/2026/12/certificado.pdf"), CONTENIDO_PDF);
        Files.write(archivos.resolve("autorizaciones/2026/10/vacio.pdf"), new byte[0]);
        clave = CifradoRespaldoTest.aleatorio(32);
        byte[] cuerpo = CifradoRespaldoTest.aleatorio((1 << 20) + 300_000);
        volcado = new byte[cuerpo.length + 5];
        System.arraycopy("PGDMP".getBytes(StandardCharsets.US_ASCII), 0, volcado, 0, 5);
        System.arraycopy(cuerpo, 0, volcado, 5, cuerpo.length);
        pgDump = mock(EjecutorPgDump.class);
        generador = new GeneradorRespaldo(respaldos, archivos, pgDump, RELOJ);
    }

    @Test
    void elRespaldoSeDescifraConElLectorYCoincideConSuManifiesto() throws IOException {
        simularVolcado(volcado, null);

        ResultadoRespaldo resultado = generador.generar(NOMBRE, clave, METADATOS);

        Path archivo = respaldos.resolve(NOMBRE);
        assertThat(resultado.archivo()).isEqualTo(archivo);
        assertThat(resultado.tamanoBytes()).isEqualTo(Files.size(archivo));
        assertThat(resultado.sha256()).isEqualTo(sha256(Files.readAllBytes(archivo)));

        Map<String, byte[]> entradas = new LinkedHashMap<>();
        VerificacionRespaldo verificacion = LectorRespaldo.leer(archivo, clave,
                (nombre, contenido) -> entradas.put(nombre, contenido.readAllBytes()));

        ManifiestoRespaldo manifiesto = verificacion.manifiesto();
        assertThat(verificacion.archivosVerificados()).isEqualTo(3);
        assertThat(manifiesto).isEqualTo(resultado.manifiesto());
        assertThat(manifiesto.formato()).isEqualTo(1);
        assertThat(manifiesto.inicio()).isEqualTo("2026-12-03T02:30:00-05:00");
        assertThat(manifiesto.zonaHoraria()).isEqualTo("America/Guayaquil");
        assertThat(manifiesto.versionEsquema()).isEqualTo("22");
        assertThat(manifiesto.versionPgDump()).isEqualTo("pg_dump (PostgreSQL) 16.4");
        assertThat(manifiesto.versionServidor()).isEqualTo("16.4");
        assertThat(manifiesto.cantidadArchivos()).isEqualTo(3);
        assertThat(manifiesto.base()).isEqualTo(new EntradaManifiesto("base.dump", volcado.length, sha256(volcado)));
        assertThat(manifiesto.archivos()).extracting(EntradaManifiesto::ruta).containsExactly(
                "autorizaciones/2026/10/vacio.pdf",
                "certificados/2026/12/certificado.pdf",
                "evidencias/2026/11/foto.jpg");
        assertThat(manifiesto.archivos().get(1))
                .isEqualTo(new EntradaManifiesto("certificados/2026/12/certificado.pdf", CONTENIDO_PDF.length,
                        sha256(CONTENIDO_PDF)));
        assertThat(entradas.keySet()).containsExactly("base.dump",
                "archivos/autorizaciones/2026/10/vacio.pdf",
                "archivos/certificados/2026/12/certificado.pdf",
                "archivos/evidencias/2026/11/foto.jpg");
        assertThat(entradas.get("base.dump")).isEqualTo(volcado);
        assertThat(entradas.get("archivos/certificados/2026/12/certificado.pdf")).isEqualTo(CONTENIDO_PDF);
    }

    @Test
    void enElDirectorioSoloQuedaElArchivoCifrado() throws IOException {
        simularVolcado(volcado, null);

        generador.generar(NOMBRE, clave, METADATOS);

        assertThat(listar(respaldos)).containsExactly(NOMBRE);
        byte[] contenido = Files.readAllBytes(respaldos.resolve(NOMBRE));
        assertThat(CifradoRespaldoTest.contiene(contenido, "PGDMP".getBytes(StandardCharsets.US_ASCII))).isFalse();
        assertThat(CifradoRespaldoTest.contiene(contenido, CONTENIDO_PDF)).isFalse();
        assertThat(CifradoRespaldoTest.contiene(contenido, "manifiesto".getBytes(StandardCharsets.US_ASCII))).isFalse();
        assertThat(CifradoRespaldoTest.contiene(contenido, clave)).isFalse();
        assertThatThrownBy(() -> new ZipFile(respaldos.resolve(NOMBRE).toFile()).close())
                .isInstanceOf(ZipException.class);
    }

    @Test
    void unFalloAMitadBorraElArchivoParcial() {
        simularVolcado(CifradoRespaldoTest.aleatorio(300_000),
                new ErrorRespaldo("pg_dump terminó con código 1: conexión perdida"));

        assertThatThrownBy(() -> generador.generar(NOMBRE, clave, METADATOS))
                .isInstanceOf(ErrorRespaldo.class)
                .hasMessageContaining("conexión perdida");

        assertThat(listar(respaldos)).isEmpty();
    }

    @Test
    void conOtraClaveElRespaldoNoSeLee() throws IOException {
        simularVolcado(volcado, null);
        generador.generar(NOMBRE, clave, METADATOS);

        assertThatThrownBy(() -> LectorRespaldo.verificar(respaldos.resolve(NOMBRE), CifradoRespaldoTest.aleatorio(32)))
                .isInstanceOf(RespaldoInvalidoException.class)
                .hasMessageContaining("huella");
    }

    @Test
    void noSobrescribeUnRespaldoExistente() throws IOException {
        Files.writeString(respaldos.resolve(NOMBRE), "anterior");

        assertThatThrownBy(() -> generador.generar(NOMBRE, clave, METADATOS))
                .isInstanceOf(ErrorRespaldo.class);
        assertThat(Files.readString(respaldos.resolve(NOMBRE))).isEqualTo("anterior");
        assertThatThrownBy(() -> generador.generar("../fuera.tipibak", clave, METADATOS))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void alArrancarSoloSeBorranLosParcialesDeRespaldos() throws IOException {
        Files.writeString(respaldos.resolve("tipi-respaldo-20261201-023000.tipibak.parcial"), "x");
        Files.writeString(respaldos.resolve("otro.parcial"), "x");
        Files.writeString(respaldos.resolve("tipi-respaldo-20261130-023000.tipibak"), "x");

        assertThat(generador.borrarParciales()).isEqualTo(1);

        assertThat(listar(respaldos)).containsExactlyInAnyOrder("otro.parcial", "tipi-respaldo-20261130-023000.tipibak");
    }

    @Test
    void elLectorRechazaUnManifiestoQueNoCoincide() throws IOException {
        Path archivo = respaldos.resolve(NOMBRE);
        byte[] base = "PGDMP-falso".getBytes(StandardCharsets.US_ASCII);
        ManifiestoRespaldo manifiesto = new ManifiestoRespaldo(1, "a", "b", "America/Guayaquil", "x", "22", "y", "z",
                0, new EntradaManifiesto("base.dump", base.length, sha256("otro".getBytes(StandardCharsets.US_ASCII))),
                List.of());
        escribirZipCifrado(archivo, Map.of("base.dump", base), manifiesto);

        assertThatThrownBy(() -> LectorRespaldo.verificar(archivo, clave))
                .isInstanceOf(RespaldoInvalidoException.class)
                .hasMessageContaining("no coincide con el manifiesto");
    }

    @Test
    void elLectorRechazaRutasQueSalenDeLaCarpeta() throws IOException {
        Path archivo = respaldos.resolve(NOMBRE);
        byte[] base = "PGDMP".getBytes(StandardCharsets.US_ASCII);
        ManifiestoRespaldo manifiesto = new ManifiestoRespaldo(1, "a", "b", "America/Guayaquil", "x", "22", "y", "z",
                0, new EntradaManifiesto("base.dump", base.length, sha256(base)), List.of());
        Map<String, byte[]> entradas = new LinkedHashMap<>();
        entradas.put("base.dump", base);
        entradas.put("archivos/../../fuera.txt", base);
        escribirZipCifrado(archivo, entradas, manifiesto);

        assertThatThrownBy(() -> LectorRespaldo.verificar(archivo, clave))
                .isInstanceOf(RespaldoInvalidoException.class)
                .hasMessageContaining("entrada no permitida");
    }

    private void simularVolcado(byte[] contenido, RuntimeException fallo) {
        try {
            doAnswer(invocacion -> {
                OutputStream destino = invocacion.getArgument(0);
                destino.write(contenido);
                if (fallo != null) {
                    throw fallo;
                }
                return null;
            }).when(pgDump).volcar(any());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private void escribirZipCifrado(Path archivo, Map<String, byte[]> entradas, ManifiestoRespaldo manifiesto)
            throws IOException {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(new CifradoRespaldo(salida, clave))) {
            for (Map.Entry<String, byte[]> entrada : entradas.entrySet()) {
                zip.putNextEntry(new ZipEntry(entrada.getKey()));
                zip.write(entrada.getValue());
                zip.closeEntry();
            }
            zip.putNextEntry(new ZipEntry("manifiesto.json"));
            zip.write(manifiesto.aJson());
            zip.closeEntry();
        }
        Files.write(archivo, salida.toByteArray());
    }

    private static List<String> listar(Path directorio) {
        try (Stream<Path> contenido = Files.list(directorio)) {
            return contenido.map(ruta -> ruta.getFileName().toString()).toList();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String sha256(byte[] datos) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(datos));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
