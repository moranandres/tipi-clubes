package ec.edu.ups.tipi.respaldos.restauracion;

import ec.edu.ups.tipi.respaldos.ConexionBase;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

public class BaseDestinoJdbc implements BaseDestino {

    private static final String CONTROLADOR = "org.postgresql.Driver";
    private static final String ESQUEMAS_DEL_SISTEMA =
            "n.nspname not in ('pg_catalog', 'information_schema') and n.nspname not like 'pg\\_%'";

    static final String SQL_OBJETOS = """
            select tipo, esquema, nombre from (
                select case c.relkind when 'r' then 'tabla' when 'p' then 'tabla' when 'f' then 'tabla externa'
                                      when 'v' then 'vista' when 'm' then 'vista materializada'
                                      else 'secuencia' end as tipo,
                       n.nspname as esquema, c.relname as nombre
                from pg_class c join pg_namespace n on n.oid = c.relnamespace
                where c.relkind in ('r', 'p', 'f', 'v', 'm', 'S') and %1$s
                union all
                select case p.prokind when 'p' then 'procedimiento' when 'a' then 'agregado' else 'función' end,
                       n.nspname, p.proname
                from pg_proc p join pg_namespace n on n.oid = p.pronamespace
                where %1$s
                union all
                select 'tipo', n.nspname, t.typname
                from pg_type t join pg_namespace n on n.oid = t.typnamespace
                where t.typtype in ('d', 'e', 'r', 'm') and %1$s
                union all
                select 'esquema', n.nspname, null
                from pg_namespace n
                where n.nspname <> 'public' and %1$s
            ) objetos
            order by case tipo when 'tabla' then 0 when 'tabla externa' then 1 when 'vista' then 2
                               when 'vista materializada' then 3 when 'secuencia' then 4 when 'tipo' then 6
                               when 'esquema' then 7 else 5 end, esquema, nombre
            limit ?
            """.formatted(ESQUEMAS_DEL_SISTEMA);

    static final String SQL_FLYWAY = """
            select version from flyway_schema_history
            where success and version is not null
            order by installed_rank desc
            limit 1
            """;

    static final String SQL_RUTAS = """
            select 'certificados' as tabla, id, archivo_ruta as ruta, archivo_hash as hash
            from certificados
            where archivo_ruta is not null and archivo_eliminado_en is null
            union all
            select 'evidencias', id, archivo_ruta, archivo_hash
            from evidencias
            where archivo_ruta is not null
            union all
            select 'autorizaciones_estudiante', id, documento_ruta, documento_hash
            from autorizaciones_estudiante
            where documento_ruta is not null
            """;

    private static final String TABLA_DOCUMENTOS_ADHESION = "institucion_documentos_adhesion";

    static final String SQL_RUTAS_ADHESION = """
            union all
            select 'institucion_documentos_adhesion', id, archivo_ruta, archivo_hash
            from institucion_documentos_adhesion
            where archivo_ruta is not null
            """;

    static final String SQL_ORDEN_RUTAS = "order by 1, 2";

    private final ConexionBase conexion;
    private final String usuario;
    private final String contrasena;

    public BaseDestinoJdbc(ConexionBase conexion, String usuario, String contrasena) {
        this.conexion = conexion;
        this.usuario = usuario;
        this.contrasena = contrasena == null ? "" : contrasena;
        try {
            Class.forName(CONTROLADOR);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("El controlador JDBC de PostgreSQL no está en el classpath.", e);
        }
    }

    public static String url(ConexionBase conexion) {
        String host = conexion.host().contains(":") && !conexion.host().startsWith("[")
                ? "[" + conexion.host() + "]"
                : conexion.host();
        return "jdbc:postgresql://" + host + ":" + conexion.puerto() + "/"
                + URLEncoder.encode(conexion.base(), StandardCharsets.UTF_8).replace("+", "%20");
    }

    @Override
    public int versionMayorServidor() throws SQLException {
        try (Connection c = abrir(); Statement consulta = c.createStatement();
             ResultSet fila = consulta.executeQuery("select current_setting('server_version_num')::int")) {
            fila.next();
            return fila.getInt(1) / 10000;
        }
    }

    @Override
    public List<String> objetosDeUsuario(int limite) throws SQLException {
        List<String> objetos = new ArrayList<>();
        try (Connection c = abrir(); PreparedStatement consulta = c.prepareStatement(SQL_OBJETOS)) {
            consulta.setInt(1, limite);
            try (ResultSet fila = consulta.executeQuery()) {
                while (fila.next()) {
                    String nombre = fila.getString(3);
                    objetos.add(fila.getString(1) + " " + fila.getString(2) + (nombre == null ? "" : "." + nombre));
                }
            }
        }
        return objetos;
    }

    @Override
    public String ultimaVersionFlyway() throws SQLException {
        try (Connection c = abrir()) {
            if (!existe(c, "flyway_schema_history")) {
                return null;
            }
            try (Statement consulta = c.createStatement(); ResultSet fila = consulta.executeQuery(SQL_FLYWAY)) {
                return fila.next() ? fila.getString(1) : null;
            }
        }
    }

    @Override
    public List<RutaRegistrada> rutasRegistradas() throws SQLException {
        try (Connection c = abrir()) {
            return rutasRegistradas(c);
        }
    }

    static List<RutaRegistrada> rutasRegistradas(Connection c) throws SQLException {
        List<RutaRegistrada> rutas = new ArrayList<>();
        String sql = SQL_RUTAS + (existe(c, TABLA_DOCUMENTOS_ADHESION) ? SQL_RUTAS_ADHESION : "") + SQL_ORDEN_RUTAS;
        try (Statement consulta = c.createStatement(); ResultSet fila = consulta.executeQuery(sql)) {
            while (fila.next()) {
                rutas.add(new RutaRegistrada(fila.getString(1), fila.getLong(2), fila.getString(3), fila.getString(4)));
            }
        }
        return rutas;
    }

    @Override
    public Map<String, Long> conteos(List<String> tablas) throws SQLException {
        Map<String, Long> conteos = new LinkedHashMap<>();
        try (Connection c = abrir()) {
            for (String tabla : tablas) {
                if (!tabla.matches("[a-z_]+") || !existe(c, tabla)) {
                    conteos.put(tabla, null);
                    continue;
                }
                try (Statement consulta = c.createStatement();
                     ResultSet fila = consulta.executeQuery("select count(*) from public." + tabla)) {
                    fila.next();
                    conteos.put(tabla, fila.getLong(1));
                }
            }
        }
        return conteos;
    }

    @Override
    public CierreRespaldoRestaurado.Resultado cerrarRespaldo(CierreRespaldoRestaurado cierre, String detalleAuditoria)
            throws SQLException {
        try (Connection c = abrir()) {
            c.setAutoCommit(false);
            try {
                CierreRespaldoRestaurado.Resultado resultado = cierre.aplicar(c, detalleAuditoria);
                c.commit();
                return resultado;
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        }
    }

    private static boolean existe(Connection c, String tabla) throws SQLException {
        try (PreparedStatement consulta = c.prepareStatement("select to_regclass(?) is not null")) {
            consulta.setString(1, "public." + tabla);
            try (ResultSet fila = consulta.executeQuery()) {
                return fila.next() && fila.getBoolean(1);
            }
        }
    }

    private Connection abrir() throws SQLException {
        Properties propiedades = new Properties();
        propiedades.setProperty("user", usuario);
        propiedades.setProperty("password", contrasena);
        propiedades.setProperty("ApplicationName", "tipi-restauracion");
        propiedades.setProperty("connectTimeout", "30");
        return DriverManager.getConnection(url(conexion), propiedades);
    }
}
