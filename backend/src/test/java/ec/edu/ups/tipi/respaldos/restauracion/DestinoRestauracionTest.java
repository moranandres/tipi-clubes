package ec.edu.ups.tipi.respaldos.restauracion;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DestinoRestauracionTest {

    @TempDir
    Path temporal;

    @Test
    void unaCarpetaInexistenteSeAcepta() {
        assertThatCode(() -> DestinoRestauracion.comprobarCarpeta(temporal.resolve("nueva")))
                .doesNotThrowAnyException();
    }

    @Test
    void unaCarpetaVaciaSeAcepta() throws IOException {
        Path vacia = Files.createDirectories(temporal.resolve("vacia"));

        assertThatCode(() -> DestinoRestauracion.comprobarCarpeta(vacia)).doesNotThrowAnyException();
    }

    @Test
    void unaCarpetaConUnArchivoSeRechazaConCodigoTres() throws IOException {
        Path ocupada = Files.createDirectories(temporal.resolve("ocupada"));
        Files.writeString(ocupada.resolve("certificado.pdf"), "contenido");

        assertThatThrownBy(() -> DestinoRestauracion.comprobarCarpeta(ocupada))
                .isInstanceOfSatisfying(FalloRestauracion.class, e -> org.assertj.core.api.Assertions
                        .assertThat(e.codigo()).isEqualTo(RestauradorRespaldo.DESTINO_RECHAZADO))
                .hasMessageContaining("no está vacía");
    }

    @Test
    void unArchivoEnLugarDeCarpetaSeRechaza() throws IOException {
        Path archivo = Files.writeString(temporal.resolve("archivo"), "x");

        assertThatThrownBy(() -> DestinoRestauracion.comprobarCarpeta(archivo))
                .isInstanceOf(FalloRestauracion.class)
                .hasMessageContaining("no es una carpeta");
    }

    @Test
    void losRestosDeUnaRestauracionInterrumpidaSeRechazan() throws IOException {
        Path destino = temporal.resolve("destino");
        Files.createDirectories(temporal.resolve("destino" + DestinoRestauracion.SUFIJO_TEMPORAL));

        assertThatThrownBy(() -> DestinoRestauracion.comprobarCarpeta(destino))
                .isInstanceOf(FalloRestauracion.class)
                .hasMessageContaining("restauración interrumpida");
    }

    @Test
    void laCarpetaTemporalEsHermanaSiElDestinoNoExisteEInternaSiYaExiste() throws IOException {
        Path nueva = temporal.resolve("nueva");
        Path existente = Files.createDirectories(temporal.resolve("existente"));

        org.assertj.core.api.Assertions.assertThat(DestinoRestauracion.carpetaTemporal(nueva))
                .isEqualTo(temporal.resolve("nueva.restaurando").toAbsolutePath().normalize());
        org.assertj.core.api.Assertions.assertThat(DestinoRestauracion.carpetaTemporal(existente))
                .isEqualTo(existente.resolve(".restaurando").toAbsolutePath().normalize());
    }
}
