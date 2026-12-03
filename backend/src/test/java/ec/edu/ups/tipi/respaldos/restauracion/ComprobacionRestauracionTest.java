package ec.edu.ups.tipi.respaldos.restauracion;

import ec.edu.ups.tipi.respaldos.EntradaManifiesto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ComprobacionRestauracionTest {

    @TempDir
    Path carpeta;

    @Test
    void cuentaYListaFaltantesYDistintosSoloConTablaIdYRuta() throws IOException, SQLException {
        byte[] correcto = "evidencia correcta".getBytes(StandardCharsets.UTF_8);
        byte[] alterado = "autorizacion alterada".getBytes(StandardCharsets.UTF_8);
        byte[] original = "autorizacion original".getBytes(StandardCharsets.UTF_8);
        Files.createDirectories(carpeta.resolve("evidencias/2026/11"));
        Files.createDirectories(carpeta.resolve("autorizaciones/2026/10"));
        Files.write(carpeta.resolve("evidencias/2026/11/a.jpg"), correcto);
        Files.write(carpeta.resolve("autorizaciones/2026/10/b.pdf"), alterado);
        RestauracionSimulada.BaseSimulada base = new RestauracionSimulada.BaseSimulada();
        base.flyway = "23";
        base.rutas.add(new RutaRegistrada("evidencias", 4L, "evidencias/2026/11/a.jpg",
                RestauracionSimulada.sha256(correcto)));
        base.rutas.add(new RutaRegistrada("autorizaciones_estudiante", 9L, "autorizaciones/2026/10/b.pdf",
                RestauracionSimulada.sha256(original)));
        base.rutas.add(new RutaRegistrada("certificados", 12L, "certificados/2026/12/falta.pdf",
                RestauracionSimulada.sha256(correcto)));
        base.rutas.add(new RutaRegistrada("evidencias", 15L, "../fuera.jpg", RestauracionSimulada.sha256(correcto)));
        List<EntradaManifiesto> respaldados = List.of(
                entrada("evidencias/2026/11/a.jpg", correcto),
                entrada("autorizaciones/2026/10/b.pdf", original),
                entrada("certificados/2026/12/falta.pdf", correcto),
                entrada("../fuera.jpg", correcto));

        ComprobacionRestauracion.Resultado resultado =
                ComprobacionRestauracion.comprobar(base, carpeta, "23", respaldados);

        assertThat(resultado.versionCoincide()).isTrue();
        assertThat(resultado.rutasRevisadas()).isEqualTo(4);
        assertThat(resultado.faltantes()).isEqualTo(2);
        assertThat(resultado.distintas()).isEqualTo(1);
        assertThat(resultado.correcta()).isFalse();
        assertThat(resultado.conAdvertencias()).isFalse();
        assertThat(resultado.ejemplosFaltantes()).containsExactly(
                new ComprobacionRestauracion.Diferencia("certificados", 12L, "certificados/2026/12/falta.pdf"),
                new ComprobacionRestauracion.Diferencia("evidencias", 15L, "../fuera.jpg"));
        assertThat(resultado.ejemplosDistintas()).containsExactly(
                new ComprobacionRestauracion.Diferencia("autorizaciones_estudiante", 9L, "autorizaciones/2026/10/b.pdf"));
        assertThat(resultado.ejemplosDistintas().get(0).toString())
                .isEqualTo("autorizaciones_estudiante id=9 ruta=autorizaciones/2026/10/b.pdf");
        assertThat(resultado.conteos()).containsKeys("estudiantes", "certificados", "respaldos", "auditoria");
    }

    @Test
    void lasRutasQueYaFallabanEnElOrigenSonAdvertenciasYNoFallas() throws IOException, SQLException {
        byte[] guardado = "certificado guardado".getBytes(StandardCharsets.UTF_8);
        Files.createDirectories(carpeta.resolve("certificados/2026/11"));
        Files.write(carpeta.resolve("certificados/2026/11/c.pdf"), guardado);
        RestauracionSimulada.BaseSimulada base = new RestauracionSimulada.BaseSimulada();
        base.flyway = "23";
        base.rutas.add(new RutaRegistrada("autorizaciones_estudiante", 3L, "pruebas/s3.pdf", "ab".repeat(32)));
        base.rutas.add(new RutaRegistrada("certificados", 7L, "certificados/2026/11/c.pdf", "cd".repeat(32)));

        ComprobacionRestauracion.Resultado resultado = ComprobacionRestauracion.comprobar(base, carpeta, "23",
                List.of(entrada("certificados/2026/11/c.pdf", guardado)));

        assertThat(resultado.correcta()).isTrue();
        assertThat(resultado.conAdvertencias()).isTrue();
        assertThat(resultado.faltantes()).isZero();
        assertThat(resultado.distintas()).isZero();
        assertThat(resultado.ausentesEnOrigen()).isEqualTo(1);
        assertThat(resultado.distintasEnOrigen()).isEqualTo(1);
        assertThat(resultado.ejemplosAusentesEnOrigen()).containsExactly(
                new ComprobacionRestauracion.Diferencia("autorizaciones_estudiante", 3L, "pruebas/s3.pdf"));
        assertThat(resultado.ejemplosDistintasEnOrigen()).containsExactly(
                new ComprobacionRestauracion.Diferencia("certificados", 7L, "certificados/2026/11/c.pdf"));
    }

    @Test
    void listaComoMaximoDiezDeCadaTipoPeroLasCuentaTodas() throws IOException, SQLException {
        RestauracionSimulada.BaseSimulada base = new RestauracionSimulada.BaseSimulada();
        base.flyway = "23";
        List<EntradaManifiesto> respaldados = new ArrayList<>();
        for (long id = 1; id <= 14; id++) {
            String ruta = "evidencias/2026/11/" + id + ".jpg";
            base.rutas.add(new RutaRegistrada("evidencias", id, ruta, "00"));
            respaldados.add(new EntradaManifiesto(ruta, 1, "00"));
        }
        for (long id = 15; id <= 27; id++) {
            base.rutas.add(new RutaRegistrada("evidencias", id, "pruebas/" + id + ".jpg", "00"));
        }

        ComprobacionRestauracion.Resultado resultado =
                ComprobacionRestauracion.comprobar(base, carpeta, "23", respaldados);

        assertThat(resultado.faltantes()).isEqualTo(14);
        assertThat(resultado.ejemplosFaltantes()).hasSize(ComprobacionRestauracion.MAXIMO_LISTADO);
        assertThat(resultado.ausentesEnOrigen()).isEqualTo(13);
        assertThat(resultado.ejemplosAusentesEnOrigen()).hasSize(ComprobacionRestauracion.MAXIMO_LISTADO);
    }

    @Test
    void unaVersionDeFlywayDistintaHaceFallarLaComprobacion() throws IOException, SQLException {
        RestauracionSimulada.BaseSimulada base = new RestauracionSimulada.BaseSimulada();
        base.flyway = "22";

        ComprobacionRestauracion.Resultado resultado =
                ComprobacionRestauracion.comprobar(base, carpeta, "23", List.of());

        assertThat(resultado.versionCoincide()).isFalse();
        assertThat(resultado.correcta()).isFalse();
    }

    private static EntradaManifiesto entrada(String ruta, byte[] contenido) {
        return new EntradaManifiesto(ruta, contenido.length, RestauracionSimulada.sha256(contenido));
    }
}
