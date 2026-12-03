package ec.edu.ups.tipi.respaldos;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class CerrojoRespaldos {

    static final long CLAVE_CERROJO = 0x5449504952455350L;

    private final DataSource dataSource;

    public Optional<Cerrojo> adquirir() throws SQLException {
        Connection conexion = dataSource.getConnection();
        try {
            conexion.setAutoCommit(true);
            if (ejecutar(conexion, "select pg_try_advisory_lock(?)")) {
                return Optional.of(new Cerrojo(conexion));
            }
            conexion.close();
            return Optional.empty();
        } catch (SQLException | RuntimeException e) {
            conexion.close();
            throw e;
        }
    }

    private static boolean ejecutar(Connection conexion, String sql) throws SQLException {
        try (PreparedStatement consulta = conexion.prepareStatement(sql)) {
            consulta.setLong(1, CLAVE_CERROJO);
            try (ResultSet resultado = consulta.executeQuery()) {
                return resultado.next() && resultado.getBoolean(1);
            }
        }
    }

    public static final class Cerrojo implements AutoCloseable {

        private final Connection conexion;
        private boolean liberado;

        private Cerrojo(Connection conexion) {
            this.conexion = conexion;
        }

        @Override
        public synchronized void close() {
            if (liberado) {
                return;
            }
            liberado = true;
            try {
                if (!ejecutar(conexion, "select pg_advisory_unlock(?)")) {
                    log.warn("El cerrojo de respaldos ya no estaba tomado por esta conexión.");
                }
            } catch (SQLException e) {
                log.error("No se pudo liberar el cerrojo de respaldos; se descarta la conexión: {}", e.getMessage());
                try {
                    conexion.abort(Runnable::run);
                } catch (SQLException | RuntimeException ignorada) {
                    log.debug("No se pudo abortar la conexión del cerrojo: {}", ignorada.getMessage());
                }
            } finally {
                try {
                    conexion.close();
                } catch (SQLException e) {
                    log.warn("No se pudo cerrar la conexión del cerrojo de respaldos: {}", e.getMessage());
                }
            }
        }
    }
}
