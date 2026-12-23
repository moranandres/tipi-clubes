package ec.edu.ups.tipi.respaldos.restauracion;

import ec.edu.ups.tipi.respaldos.EntradaManifiesto;
import ec.edu.ups.tipi.respaldos.ManifiestoRespaldo;
import ec.edu.ups.tipi.respaldos.RespaldoInvalidoException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CierreRespaldoRestauradoTest {

    private static final String NOMBRE = "tipi-respaldo-20261203-095214.tipibak";
    private static final String SHA = "ab".repeat(32);
    private static final ManifiestoRespaldo MANIFIESTO = new ManifiestoRespaldo(1, "2026-12-03T09:52:14-05:00",
            "2026-12-03T09:52:19-05:00", "America/Guayaquil", "0.0.1-SNAPSHOT", "22",
            "pg_dump (PostgreSQL) 15.19", "15.19", 7, new EntradaManifiesto("base.dump", 10, SHA), List.of());

    @Test
    void armaElCierreConLosDatosDelManifiestoYDelArchivo() throws RespaldoInvalidoException {
        CierreRespaldoRestaurado cierre = CierreRespaldoRestaurado.preparar(NOMBRE, MANIFIESTO, 30_123_456L, SHA);

        assertThat(cierre.nombreArchivo()).isEqualTo(NOMBRE);
        assertThat(cierre.fin()).isEqualTo(OffsetDateTime.parse("2026-12-03T09:52:19-05:00"));
        assertThat(cierre.parametrosCierre(1L)).containsExactly(OffsetDateTime.parse("2026-12-03T09:52:19-05:00"),
                30_123_456L, SHA, "22", 7, 1L);
        assertThat(cierre.parametrosAuditoria(1L, "archivo=" + NOMBRE))
                .containsExactly("restauracion", "RESPALDO_RESTAURADO", "RESPALDO", 1L, "archivo=" + NOMBRE);
    }

    @Test
    void laActualizacionSoloTocaUnaFilaEnCursoYRespetaElInicio() {
        assertThat(CierreRespaldoRestaurado.SQL_CIERRE)
                .contains("set estado = 'COMPLETADO'")
                .contains("greatest(cast(? as timestamptz), inicio)")
                .contains("where id = ? and estado = 'EN_CURSO'");
        assertThat(CierreRespaldoRestaurado.SQL_FILA).contains("where nombre_archivo = ?").contains("for update");
        assertThat(CierreRespaldoRestaurado.SQL_AUDITORIA).contains("values (null, ?, ?, ?, ?, ?)");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "ayer")
    void unManifiestoSinFechaDeFinValidaSeRechaza(String fin) {
        ManifiestoRespaldo sinFin = new ManifiestoRespaldo(1, "2026-12-03T09:52:14-05:00", fin,
                "America/Guayaquil", "x", "22", "pg_dump (PostgreSQL) 15.19", "15.19", 0,
                new EntradaManifiesto("base.dump", 10, SHA), List.of());

        assertThatThrownBy(() -> CierreRespaldoRestaurado.preparar(NOMBRE, sinFin, 1L, SHA))
                .isInstanceOf(RespaldoInvalidoException.class)
                .hasMessage("El manifiesto no tiene una fecha de fin válida.");
    }
}
