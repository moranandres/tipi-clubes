package ec.edu.ups.tipi.respaldos.restauracion;

import ec.edu.ups.tipi.respaldos.ManifiestoRespaldo;
import ec.edu.ups.tipi.respaldos.RespaldoInvalidoException;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;

public record CierreRespaldoRestaurado(String nombreArchivo,
                                       OffsetDateTime fin,
                                       long tamanoBytes,
                                       String sha256,
                                       String versionEsquema,
                                       int cantidadArchivos) {

    public static final String ACCION = "RESPALDO_RESTAURADO";
    public static final String ENTIDAD = "RESPALDO";
    public static final String IDENTIFICADOR = "restauracion";
    public static final String ESTADO_EN_CURSO = "EN_CURSO";

    private static final String MENSAJE_FIN_INVALIDO = "El manifiesto no tiene una fecha de fin válida.";

    static final String SQL_FILA = "select id, estado from respaldos where nombre_archivo = ? for update";

    static final String SQL_CIERRE = """
            update respaldos
            set estado = 'COMPLETADO',
                fin = greatest(cast(? as timestamptz), inicio),
                tamano_bytes = ?,
                sha256 = ?,
                version_esquema = ?,
                cantidad_archivos = ?
            where id = ? and estado = 'EN_CURSO'
            """;

    static final String SQL_AUDITORIA = """
            insert into auditoria (usuario_id, identificador, accion, entidad, entidad_id, detalle)
            values (null, ?, ?, ?, ?, ?)
            """;

    public record Resultado(Long respaldoId, String estadoAnterior, boolean cerrado) {
    }

    public static CierreRespaldoRestaurado preparar(String nombreArchivo, ManifiestoRespaldo manifiesto,
                                                    long tamanoBytes, String sha256)
            throws RespaldoInvalidoException {
        if (manifiesto.fin() == null) {
            throw new RespaldoInvalidoException(MENSAJE_FIN_INVALIDO);
        }
        OffsetDateTime fin;
        try {
            fin = OffsetDateTime.parse(manifiesto.fin());
        } catch (DateTimeParseException e) {
            throw new RespaldoInvalidoException(MENSAJE_FIN_INVALIDO, e);
        }
        return new CierreRespaldoRestaurado(nombreArchivo, fin, tamanoBytes, sha256, manifiesto.versionEsquema(),
                manifiesto.cantidadArchivos());
    }

    public List<Object> parametrosCierre(long respaldoId) {
        return Arrays.asList(fin, tamanoBytes, sha256, versionEsquema, cantidadArchivos, respaldoId);
    }

    public List<Object> parametrosAuditoria(Long respaldoId, String detalle) {
        return Arrays.asList(IDENTIFICADOR, ACCION, ENTIDAD, respaldoId, detalle);
    }

    public Resultado aplicar(Connection conexion, String detalle) throws SQLException {
        Long id = null;
        String estado = null;
        try (PreparedStatement consulta = conexion.prepareStatement(SQL_FILA)) {
            consulta.setString(1, nombreArchivo);
            try (ResultSet fila = consulta.executeQuery()) {
                if (fila.next()) {
                    id = fila.getLong(1);
                    estado = fila.getString(2);
                }
            }
        }
        boolean cerrado = false;
        if (id != null && ESTADO_EN_CURSO.equals(estado)) {
            try (PreparedStatement actualizacion = conexion.prepareStatement(SQL_CIERRE)) {
                asignar(actualizacion, parametrosCierre(id));
                cerrado = actualizacion.executeUpdate() == 1;
            }
        }
        try (PreparedStatement auditoria = conexion.prepareStatement(SQL_AUDITORIA)) {
            asignar(auditoria, parametrosAuditoria(id, detalle));
            auditoria.executeUpdate();
        }
        return new Resultado(id, estado, cerrado);
    }

    private static void asignar(PreparedStatement sentencia, List<Object> parametros) throws SQLException {
        for (int i = 0; i < parametros.size(); i++) {
            Object valor = parametros.get(i);
            if (valor == null) {
                sentencia.setNull(i + 1, Types.BIGINT);
            } else {
                sentencia.setObject(i + 1, valor);
            }
        }
    }
}
