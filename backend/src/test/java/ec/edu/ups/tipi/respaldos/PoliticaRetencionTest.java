package ec.edu.ups.tipi.respaldos;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PoliticaRetencionTest {

    private static final Instant AHORA = Instant.parse("2026-12-03T07:30:00Z");

    @Test
    void seleccionaLosVencidosFueraDeLosTresMasRecientes() {
        List<PoliticaRetencion.Candidato> completados = List.of(
                candidato(1, 40), candidato(2, 1), candidato(3, 20), candidato(4, 2), candidato(5, 30),
                candidato(6, 5), candidato(7, 13));

        List<PoliticaRetencion.Candidato> vencidos = PoliticaRetencion.vencidos(completados, AHORA, 14);

        assertThat(vencidos).extracting(PoliticaRetencion.Candidato::id).containsExactly(3L, 5L, 1L);
    }

    @Test
    void protegeLosTresMasRecientesAunqueEstenVencidos() {
        List<PoliticaRetencion.Candidato> completados = List.of(candidato(1, 100), candidato(2, 90), candidato(3, 80));

        assertThat(PoliticaRetencion.vencidos(completados, AHORA, 14)).isEmpty();

        List<PoliticaRetencion.Candidato> cinco = List.of(candidato(1, 34), candidato(2, 33), candidato(3, 32),
                candidato(4, 31), candidato(5, 30));
        assertThat(PoliticaRetencion.vencidos(cinco, AHORA, 14))
                .extracting(PoliticaRetencion.Candidato::id).containsExactly(2L, 1L);
    }

    @Test
    void conservaLosQueAunEstanDentroDeLaRetencion() {
        List<PoliticaRetencion.Candidato> completados = List.of(candidato(1, 1), candidato(2, 2), candidato(3, 3),
                candidato(4, 10), candidato(5, 13));

        assertThat(PoliticaRetencion.vencidos(completados, AHORA, 14)).isEmpty();
    }

    @Test
    void soloBorraLosArchivosDeLaTablaYNuncaArchivosAjenos(@TempDir Path directorio) throws IOException {
        PoliticaRetencion.Candidato vencido = new PoliticaRetencion.Candidato(10L,
                "tipi-respaldo-20261001-023000.tipibak", AHORA.minus(Duration.ofDays(60)));
        PoliticaRetencion.Candidato sinArchivo = new PoliticaRetencion.Candidato(11L,
                "tipi-respaldo-20261002-023000.tipibak", AHORA.minus(Duration.ofDays(59)));
        PoliticaRetencion.Candidato nombreAjeno = new PoliticaRetencion.Candidato(12L,
                "../fuera.tipibak", AHORA.minus(Duration.ofDays(58)));
        PoliticaRetencion.Candidato otroFormato = new PoliticaRetencion.Candidato(13L,
                "notas.txt", AHORA.minus(Duration.ofDays(57)));
        Files.writeString(directorio.resolve(vencido.nombreArchivo()), "cifrado");
        Path ajenoMismoFormato = Files.writeString(directorio.resolve("tipi-respaldo-20200101-000000.tipibak"), "x");
        Path notas = Files.writeString(directorio.resolve("notas.txt"), "no tocar");
        Path fuera = Files.writeString(directorio.getParent().resolve("fuera.tipibak"), "no tocar");

        List<PoliticaRetencion.Candidato> eliminados = PoliticaRetencion.aplicar(directorio,
                List.of(vencido, sinArchivo, nombreAjeno, otroFormato));

        assertThat(eliminados).extracting(PoliticaRetencion.Candidato::id).containsExactly(10L, 11L);
        assertThat(directorio.resolve(vencido.nombreArchivo())).doesNotExist();
        assertThat(ajenoMismoFormato).exists();
        assertThat(notas).exists();
        assertThat(fuera).exists();
        Files.delete(fuera);
    }

    private static PoliticaRetencion.Candidato candidato(long id, int diasAtras) {
        Instant inicio = AHORA.minus(Duration.ofDays(diasAtras));
        return new PoliticaRetencion.Candidato(id, GeneradorRespaldo.nombrePara(inicio), inicio);
    }
}
