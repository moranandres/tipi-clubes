package ec.edu.ups.tipi.respaldos.restauracion;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class RestauradorRespaldoTest {

    @TempDir
    Path temporal;

    private RestauracionSimulada simulacion;
    private Path destino;

    @BeforeEach
    void preparar() throws IOException {
        simulacion = new RestauracionSimulada(temporal);
        destino = temporal.resolve("restaurados");
    }

    @Test
    void sinConfirmarRespondeUsoIncorrecto() {
        int codigo = simulacion.ejecutar("restaurar", "--archivo", simulacion.respaldo.toString(), "--usuario",
                "postgres", "--base", "tipi_clubes_restauracion", "--archivos-destino", destino.toString());

        assertThat(codigo).isEqualTo(RestauradorRespaldo.USO_INCORRECTO);
        assertThat(simulacion.errores()).contains("--confirmar");
        assertThat(simulacion.pgRestore.llamadas).isZero();
    }

    @Test
    void confirmarDistintoDeLaBaseRespondeUsoIncorrecto() {
        int codigo = simulacion.ejecutar("restaurar", "--archivo", simulacion.respaldo.toString(), "--usuario",
                "postgres", "--base", "tipi_clubes_restauracion", "--archivos-destino", destino.toString(),
                "--confirmar", "tipi_clubes");

        assertThat(codigo).isEqualTo(RestauradorRespaldo.USO_INCORRECTO);
        assertThat(simulacion.errores()).contains("--confirmar no coincide con --base");
        assertThat(destino).doesNotExist();
    }

    @ParameterizedTest
    @ValueSource(strings = {"--clave", "--respaldo-clave", "--password", "--contrasena", "--pgpassword"})
    void laClaveOLaContrasenaComoArgumentoSeRechazanSinMostrarlas(String opcion) {
        String secreto = "ValorSecretoQueNoDebeVerse123";

        int separado = simulacion.ejecutar("verificar", "--archivo", simulacion.respaldo.toString(), opcion, secreto);
        int unido = simulacion.ejecutar("verificar", "--archivo", simulacion.respaldo.toString(), opcion + "=" + secreto);

        assertThat(separado).isEqualTo(RestauradorRespaldo.USO_INCORRECTO);
        assertThat(unido).isEqualTo(RestauradorRespaldo.USO_INCORRECTO);
        assertThat(simulacion.errores()).contains("nunca se aceptan como argumento").doesNotContain(secreto);
        assertThat(simulacion.salida()).doesNotContain(secreto);
    }

    @Test
    void verificarImprimeElResumenSinSecretos() {
        int codigo = simulacion.ejecutar("verificar", "--archivo", simulacion.respaldo.toString());

        assertThat(codigo).isEqualTo(RestauradorRespaldo.CORRECTO);
        assertThat(simulacion.salida())
                .contains("Resultado:              CORRECTA")
                .contains("Versión de esquema:     23")
                .contains("Servidor de origen:     PostgreSQL 16.4")
                .contains("Cantidad de archivos:   2")
                .doesNotContain(simulacion.claveTexto);
        assertThat(simulacion.errores()).doesNotContain(simulacion.claveTexto);
    }

    @Test
    void verificarConUnByteAlteradoRespondeRespaldoInvalido() throws IOException {
        alterar(simulacion.respaldo);

        int codigo = simulacion.ejecutar("verificar", "--archivo", simulacion.respaldo.toString());

        assertThat(codigo).isEqualTo(RestauradorRespaldo.RESPALDO_INVALIDO);
        assertThat(simulacion.salida()).contains("FALLIDA");
        assertThat(simulacion.errores()).contains("verificación").doesNotContain(simulacion.claveTexto);
    }

    @Test
    void restaurarEnviaExactamenteBaseDumpPorLaEntradaEstandarYDejaLosArchivosEnElDestino() throws IOException {
        int codigo = simulacion.ejecutar(simulacion.restaurar(destino));

        assertThat(codigo).as(simulacion.errores()).isEqualTo(RestauradorRespaldo.CORRECTO);
        assertThat(simulacion.pgRestore.llamadas).isEqualTo(1);
        assertThat(simulacion.pgRestore.recibido.toByteArray()).isEqualTo(simulacion.volcado);
        assertThat(destino.resolve(RestauracionSimulada.RUTA_CERTIFICADO)).hasBinaryContent(RestauracionSimulada.CERTIFICADO);
        assertThat(destino.resolve(RestauracionSimulada.RUTA_EVIDENCIA)).hasBinaryContent(RestauracionSimulada.EVIDENCIA);
        assertThat(listar(destino)).containsExactlyInAnyOrder("certificados", "evidencias");
        assertThat(temporal.resolve("restaurados" + DestinoRestauracion.SUFIJO_TEMPORAL)).doesNotExist();
        assertThat(simulacion.base.cierre.nombreArchivo()).isEqualTo(RestauracionSimulada.NOMBRE);
        assertThat(simulacion.base.cierre.tamanoBytes()).isEqualTo(Files.size(simulacion.respaldo));
        assertThat(simulacion.base.detalle).contains("archivo=" + RestauracionSimulada.NOMBRE)
                .contains("fechaRespaldo=2026-12-03T02:30:00-05:00").contains("duracionSegundos=");
        assertThat(simulacion.salida())
                .contains("Resultado:              CORRECTA")
                .contains("Total (RTO)")
                .contains("Verificación").contains("pg_restore").contains("Archivos").contains("Comprobación")
                .doesNotContain(simulacion.claveTexto)
                .doesNotContain(RestauracionSimulada.CONTRASENA_PG);
    }

    @Test
    void unaCarpetaDestinoVaciaQueYaExisteRecibeLosArchivosSinQuedarRestos() throws IOException {
        Files.createDirectories(destino);

        int codigo = simulacion.ejecutar(simulacion.restaurar(destino));

        assertThat(codigo).as(simulacion.errores()).isEqualTo(RestauradorRespaldo.CORRECTO);
        assertThat(listar(destino)).containsExactlyInAnyOrder("certificados", "evidencias");
        assertThat(destino.resolve(RestauracionSimulada.RUTA_EVIDENCIA)).hasBinaryContent(RestauracionSimulada.EVIDENCIA);
    }

    @Test
    void unRespaldoAlteradoFallaEnLaPrimeraPasadaSinCrearElDestinoNiLlamarAPgRestore() throws IOException {
        alterar(simulacion.respaldo);

        int codigo = simulacion.ejecutar(simulacion.restaurar(destino));

        assertThat(codigo).isEqualTo(RestauradorRespaldo.RESPALDO_INVALIDO);
        assertThat(simulacion.pgRestore.llamadas).isZero();
        assertThat(destino).doesNotExist();
        assertThat(temporal.resolve("restaurados" + DestinoRestauracion.SUFIJO_TEMPORAL)).doesNotExist();
        assertThat(simulacion.base.cierre).isNull();
        assertThat(simulacion.errores()).contains("No se tocó la base ni la carpeta destino");
    }

    @Test
    void unFalloDePgRestoreBorraLaCarpetaTemporalYRespondeCodigoCuatroSinMostrarLaContrasena() {
        simulacion.pgRestore.falla = new FalloPgRestore("pg_restore terminó con código 1: error: la autenticación "
                + "falló para " + RestauracionSimulada.CONTRASENA_PG);

        int codigo = simulacion.ejecutar(simulacion.restaurar(destino));

        assertThat(codigo).isEqualTo(RestauradorRespaldo.FALLO_RESTAURACION);
        assertThat(destino).doesNotExist();
        assertThat(temporal.resolve("restaurados" + DestinoRestauracion.SUFIJO_TEMPORAL)).doesNotExist();
        assertThat(simulacion.base.cierre).isNull();
        assertThat(simulacion.errores())
                .contains("la base destino quedó vacía")
                .contains("****")
                .doesNotContain(RestauracionSimulada.CONTRASENA_PG)
                .doesNotContain(simulacion.claveTexto);
    }

    @Test
    void unaBaseConObjetosSeRechazaConCodigoTresSinTocarNada() {
        simulacion.base.objetos = java.util.List.of("tabla public.usuarios");

        int codigo = simulacion.ejecutar(simulacion.restaurar(destino));

        assertThat(codigo).isEqualTo(RestauradorRespaldo.DESTINO_RECHAZADO);
        assertThat(simulacion.pgRestore.llamadas).isZero();
        assertThat(destino).doesNotExist();
        assertThat(simulacion.errores()).contains("no está vacía").contains("tabla public.usuarios");
    }

    @Test
    void unaCarpetaDestinoConArchivosSeRechazaConCodigoTres() throws IOException {
        Files.createDirectories(destino);
        Files.writeString(destino.resolve("previo.txt"), "previo");

        int codigo = simulacion.ejecutar(simulacion.restaurar(destino));

        assertThat(codigo).isEqualTo(RestauradorRespaldo.DESTINO_RECHAZADO);
        assertThat(simulacion.pgRestore.llamadas).isZero();
        assertThat(listar(destino)).containsExactly("previo.txt");
    }

    @Test
    void unPgRestoreAnteriorAlPgDumpDelRespaldoSeRechazaAntesDeRestaurar() {
        simulacion.pgRestore.version = "pg_restore (PostgreSQL) 15.19";

        int codigo = simulacion.ejecutar(simulacion.restaurar(destino));

        assertThat(codigo).isEqualTo(RestauradorRespaldo.DESTINO_RECHAZADO);
        assertThat(simulacion.pgRestore.llamadas).isZero();
        assertThat(simulacion.errores()).contains("pg_restore 15 no puede leer este respaldo");
    }

    @Test
    void unaComprobacionConDiferenciasRespondeCodigoCuatroYNoCierraLaFila() {
        simulacion.base.flyway = "22";

        int codigo = simulacion.ejecutar(simulacion.restaurar(destino));

        assertThat(codigo).isEqualTo(RestauradorRespaldo.FALLO_RESTAURACION);
        assertThat(simulacion.base.cierre).isNull();
        assertThat(simulacion.salida()).contains("NO coincide").contains("FALLIDA");
    }

    @Test
    void unaRutaQueYaFaltabaEnElOrigenSeInformaComoAdvertenciaYLaRestauracionSeCierra() {
        simulacion.base.rutas.add(new RutaRegistrada("autorizaciones_estudiante", 3L, "pruebas/s3.pdf",
                "ab".repeat(32)));

        int codigo = simulacion.ejecutar(simulacion.restaurar(destino));

        assertThat(codigo).isEqualTo(RestauradorRespaldo.CORRECTO);
        assertThat(simulacion.base.cierre).isNotNull();
        assertThat(simulacion.salida())
                .contains("faltantes 0, con SHA-256 distinto 0")
                .contains("Heredado del origen:    1 rutas sin archivo en el respaldo")
                .contains("Ya faltaba:  autorizaciones_estudiante id=3 ruta=pruebas/s3.pdf")
                .contains("CORRECTA, con advertencias");
    }

    private static void alterar(Path archivo) throws IOException {
        byte[] contenido = Files.readAllBytes(archivo);
        contenido[contenido.length / 2] ^= 0x01;
        Files.write(archivo, contenido);
    }

    private static java.util.List<String> listar(Path carpeta) throws IOException {
        try (Stream<Path> contenido = Files.list(carpeta)) {
            return contenido.map(ruta -> ruta.getFileName().toString()).toList();
        }
    }
}
