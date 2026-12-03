package ec.edu.ups.tipi.respaldos.restauracion;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

public interface BaseDestino {

    int versionMayorServidor() throws SQLException;

    List<String> objetosDeUsuario(int limite) throws SQLException;

    String ultimaVersionFlyway() throws SQLException;

    List<RutaRegistrada> rutasRegistradas() throws SQLException;

    Map<String, Long> conteos(List<String> tablas) throws SQLException;

    CierreRespaldoRestaurado.Resultado cerrarRespaldo(CierreRespaldoRestaurado cierre, String detalleAuditoria)
            throws SQLException;
}
