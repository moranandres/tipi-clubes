package ec.edu.ups.tipi.almacenamiento;

import ec.edu.ups.tipi.common.ApiException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AlmacenamientoArchivosTest {

    private static final long MAXIMO = 1024 * 1024;
    private static final Set<TipoArchivo> TODOS = EnumSet.allOf(TipoArchivo.class);
    private static final byte[] PDF = "%PDF-1.7 contenido sintético".getBytes(StandardCharsets.UTF_8);
    private static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3};

    @TempDir
    private Path temporal;

    private final TransactionTemplate transaccion = new TransactionTemplate(new TransaccionesSinBase());
    private Path base;
    private AlmacenamientoArchivos almacenamiento;

    @BeforeEach
    void preparar() throws IOException {
        base = temporal.resolve("repositorio");
        almacenamiento = new AlmacenamientoArchivos(base.toString());
    }

    @Test
    void guardaElArchivoConLosMetadatosDeSuContenido() throws Exception {
        ArchivoGuardado guardado = guardar("ficha.png", PNG);

        assertThat(guardado.ruta()).matches("evidencias/\\d{4}/\\d{2}/[0-9a-f-]{36}\\.png");
        assertThat(guardado.nombreOriginal()).isEqualTo("ficha.png");
        assertThat(guardado.tipoMime()).isEqualTo("image/png");
        assertThat(guardado.tamano()).isEqualTo(PNG.length);
        assertThat(guardado.hash()).isEqualTo(HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(PNG)));
        assertThat(almacenamiento.abrir(guardado.ruta()).getContentAsByteArray()).isEqualTo(PNG);
    }

    @Test
    void elTipoSaleDelContenidoYNoDeLaExtension() {
        ArchivoGuardado guardado = guardar("informe.pdf", JPEG);

        assertThat(guardado.tipoMime()).isEqualTo("image/jpeg");
        assertThat(guardado.ruta()).endsWith(".jpg");
    }

    @Test
    void unArchivoVacioOAusenteSeRechaza() {
        comprobarRechazo(() -> guardar("vacio.pdf", new byte[0]), 400, "Debe adjuntar un archivo.");
        comprobarRechazo(() -> almacenamiento.guardar(null, "evidencias", TODOS, MAXIMO), 400,
                "Debe adjuntar un archivo.");
        assertThat(archivosGuardados()).isEmpty();
    }

    @Test
    void elTamanoMaximoSeAceptaYUnByteMasSeRechaza() {
        byte[] justo = new byte[(int) MAXIMO];
        System.arraycopy(PDF, 0, justo, 0, PDF.length);
        byte[] excedido = new byte[(int) MAXIMO + 1];
        System.arraycopy(PDF, 0, excedido, 0, PDF.length);

        assertThat(guardar("justo.pdf", justo).tamano()).isEqualTo(MAXIMO);
        comprobarRechazo(() -> guardar("excedido.pdf", excedido), 413,
                "El archivo supera el tamaño máximo permitido de 1 MB.");
        assertThat(archivosGuardados()).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"foto.png,<html>no es una imagen</html>", "informe.pdf,MZ ejecutable", "corto.jpg,x"})
    void unContenidoQueNoCorrespondeSeRechazaAunqueLaExtensionLoParezca(String nombre, String contenido) {
        comprobarRechazo(() -> guardar(nombre, contenido.getBytes(StandardCharsets.UTF_8)), 415,
                "Tipo de archivo no permitido. Formatos aceptados: JPG, PDF, PNG.");
        assertThat(archivosGuardados()).isEmpty();
    }

    @Test
    void unTipoConocidoQueNoEstaPermitidoSeRechaza() {
        comprobarRechazo(() -> almacenamiento.guardar(archivo("foto.png", PNG), "autorizaciones",
                Set.of(TipoArchivo.PDF), MAXIMO), 415, "Tipo de archivo no permitido. Formatos aceptados: PDF.");
        assertThat(archivosGuardados()).isEmpty();
    }

    @Test
    void unaCargaQueNoSePuedeLeerSeRechaza() {
        MockMultipartFile ilegible = new MockMultipartFile("archivo", "ficha.pdf", "application/pdf", PDF) {
            @Override
            public byte[] getBytes() throws IOException {
                throw new IOException("Carga interrumpida");
            }
        };

        comprobarRechazo(() -> almacenamiento.guardar(ilegible, "evidencias", TODOS, MAXIMO), 400,
                "No se pudo leer el archivo enviado.");
    }

    @Test
    void siLaCarpetaNoSePuedeCrearRespondeErrorSinDejarArchivos() throws IOException {
        Files.write(base.resolve("evidencias"), PDF);

        comprobarRechazo(() -> guardar("ficha.pdf", PDF), 500, "No se pudo guardar el archivo. Intente nuevamente.");
        comprobarRechazo(() -> almacenamiento.guardarGenerado(PDF, TipoArchivo.PDF, "evidencias", "ficha.pdf"), 500,
                "No se pudo guardar el archivo generado. Intente nuevamente.");
        assertThat(archivosGuardados()).containsExactly(base.resolve("evidencias"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"../secreto.pdf", "evidencias/../../secreto.pdf"})
    void unaRutaQueSaleDeLaCarpetaSeRechazaAunqueElArchivoExista(String ruta) throws IOException {
        Path ajeno = temporal.resolve("secreto.pdf");
        Files.write(ajeno, PDF);

        comprobarRechazo(() -> almacenamiento.abrir(ruta), 400, "Ruta de archivo no válida.");
        comprobarRechazo(() -> almacenamiento.abrir(ajeno.toString()), 400, "Ruta de archivo no válida.");
        comprobarRechazo(() -> almacenamiento.eliminarAlConfirmar(ruta), 400, "Ruta de archivo no válida.");
        comprobarRechazo(() -> almacenamiento.guardar(archivo("ficha.pdf", PDF), "../fuera", TODOS, MAXIMO), 400,
                "Ruta de archivo no válida.");
        assertThat(ajeno).exists();
        assertThat(temporal.resolve("fuera")).doesNotExist();
    }

    @Test
    void unArchivoInexistenteOUnaCarpetaRespondenNoEncontrado() throws IOException {
        Files.createDirectories(base.resolve("evidencias"));

        for (String ruta : List.of("evidencias/no-existe.pdf", "evidencias")) {
            comprobarRechazo(() -> almacenamiento.abrir(ruta), 404, "El archivo no se encuentra en el repositorio.");
        }
    }

    @Test
    void elNombreOriginalSeGuardaSinRutasNiCaracteresReservados() {
        assertThat(guardar("C:\\Users\\ana\\ficha \"final\"<1>.pdf", PDF).nombreOriginal())
                .isEqualTo("ficha final1.pdf");
        assertThat(guardar("../../ficha\r\n.pdf", PDF).nombreOriginal()).isEqualTo("ficha.pdf");
        assertThat(guardar("<>", PDF).nombreOriginal()).isEqualTo("documento.pdf");
        assertThat(guardar("a".repeat(200) + ".pdf", PDF).nombreOriginal()).hasSize(150).endsWith("a.pdf");
    }

    @Test
    void siLaTransaccionSeRevierteElArchivoNuevoSeBorra() {
        transaccion.executeWithoutResult(estado -> {
            guardar("ficha.pdf", PDF);
            almacenamiento.guardarGenerado(PDF, TipoArchivo.PDF, "certificados", "certificado.pdf");
            assertThat(archivosGuardados()).hasSize(2);
            estado.setRollbackOnly();
        });

        assertThat(archivosGuardados()).isEmpty();
    }

    @Test
    void siLaTransaccionSeConfirmaElArchivoNuevoSeConserva() {
        ArchivoGuardado guardado = transaccion.execute(estado -> guardar("ficha.pdf", PDF));

        assertThat(archivosGuardados()).containsExactly(base.resolve(guardado.ruta()));
    }

    @Test
    void elArchivoReemplazadoSoloSeBorraAlConfirmar() {
        ArchivoGuardado anterior = guardar("anterior.pdf", PDF);
        Path archivo = base.resolve(anterior.ruta());

        transaccion.executeWithoutResult(estado -> {
            almacenamiento.eliminarAlConfirmar(anterior.ruta());
            estado.setRollbackOnly();
        });
        assertThat(archivo).exists();

        transaccion.executeWithoutResult(estado -> {
            almacenamiento.eliminarAlConfirmar(anterior.ruta());
            assertThat(archivo).exists();
        });
        assertThat(archivo).doesNotExist();
    }

    @Test
    void sinTransaccionElBorradoEsInmediato() {
        ArchivoGuardado guardado = guardar("ficha.pdf", PDF);

        almacenamiento.eliminarAlConfirmar(guardado.ruta());

        assertThat(archivosGuardados()).isEmpty();
    }

    @Test
    void unDocumentoGeneradoVacioNoSeGuarda() {
        assertThatThrownBy(() -> almacenamiento.guardarGenerado(new byte[0], TipoArchivo.PDF, "certificados", "c.pdf"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(archivosGuardados()).isEmpty();
    }

    private ArchivoGuardado guardar(String nombre, byte[] contenido) {
        return almacenamiento.guardar(archivo(nombre, contenido), "evidencias", TODOS, MAXIMO);
    }

    private static MockMultipartFile archivo(String nombre, byte[] contenido) {
        return new MockMultipartFile("archivo", nombre, "application/octet-stream", contenido);
    }

    private static void comprobarRechazo(ThrowingCallable accion, int estado, String mensaje) {
        assertThatThrownBy(accion).isInstanceOfSatisfying(ApiException.class, error -> {
            assertThat(error.getStatus()).isEqualTo(HttpStatus.valueOf(estado));
            assertThat(error.getMessage()).isEqualTo(mensaje);
        });
    }

    private List<Path> archivosGuardados() {
        try (Stream<Path> recorrido = Files.walk(base)) {
            return recorrido.filter(Files::isRegularFile).toList();
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static final class TransaccionesSinBase extends AbstractPlatformTransactionManager {

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaccion, TransactionDefinition definicion) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus estado) {
        }

        @Override
        protected void doRollback(DefaultTransactionStatus estado) {
        }
    }
}
