package ec.edu.ups.tipi.config;

import ec.edu.ups.tipi.TipiBackendApplication;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.core.env.StandardEnvironment;

import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrdenDelArranqueProduccionTest {

    private static final String BASE = "jdbc:postgresql://localhost:5432/tipi_clubes_test";
    private static final StandardEnvironment ENTORNO = new StandardEnvironment();
    private static final String USUARIO = ENTORNO.getProperty("TIPI_TEST_DB_USERNAME", "postgres");
    private static final String CLAVE = ENTORNO.getProperty("TIPI_TEST_DB_PASSWORD", "Salesiana");

    private final String esquema = "arranque_no_valido_" + aleatorio(4);
    private final String aplicacion = "tipi-" + esquema;

    @AfterEach
    void borrarElEsquemaTemporal() throws SQLException {
        try (Connection conexion = abrir(); Statement sentencia = conexion.createStatement()) {
            sentencia.execute("drop schema if exists " + esquema + " cascade");
        }
    }

    @Test
    void unaConfiguracionNoValidaDetieneElArranqueSinTocarLaBase() throws SQLException {
        assertThatThrownBy(this::arrancarSinHttps)
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("Configuración de producción incompleta: FRONTEND_BASE_URL debe usar https://");

        assertThat(contar("select count(*) from pg_stat_activity where application_name = ?", aplicacion))
                .as("conexiones que quedaron abiertas").isZero();
        assertThat(contar("select count(*) from information_schema.schemata where schema_name = ?", esquema))
                .as("esquemas creados por Flyway").isZero();
    }

    private void arrancarSinHttps() {
        new SpringApplicationBuilder(TipiBackendApplication.class)
                .registerShutdownHook(false)
                .run("--spring.profiles.active=prod",
                        "--server.port=0",
                        "--spring.datasource.url=" + BASE + "?currentSchema=" + esquema,
                        "--spring.datasource.username=" + USUARIO,
                        "--spring.datasource.password=" + aleatorio(16),
                        "--spring.datasource.hikari.password=" + CLAVE,
                        "--spring.datasource.hikari.maximum-pool-size=2",
                        "--spring.datasource.hikari.data-source-properties.ApplicationName=" + aplicacion,
                        "--spring.flyway.default-schema=" + esquema,
                        "--spring.flyway.schemas=" + esquema,
                        "--tipi.security.jwt-secret=" + aleatorio(32),
                        "--tipi.frontend.base-url=http://clubes.tipi-arranque.test",
                        "--tipi.cors.allowed-origins=https://clubes.tipi-arranque.test",
                        "--tipi.bootstrap.admin-password=Arranque#7" + aleatorio(8),
                        "--tipi.storage.directorio=target/uploads-prod-test",
                        "--tipi.respaldos.habilitado=false",
                        "--tipi.respaldos.clave=",
                        "--tipi.respaldos.directorio=target/respaldos-prod-test",
                        "--tipi.correo.remitente=TIPI 3.0 <no-responder@tipi-arranque.test>",
                        "--spring.mail.host=smtp.tipi-arranque.test",
                        "--spring.mail.port=587",
                        "--spring.mail.username=usuario-sintetico",
                        "--spring.mail.password=" + aleatorio(16),
                        "--spring.mail.properties.mail.smtp.auth=true",
                        "--spring.mail.properties.mail.smtp.starttls.enable=true",
                        "--spring.mail.properties.mail.smtp.ssl.enable=false")
                .close();
    }

    private static long contar(String consulta, String valor) throws SQLException {
        try (Connection conexion = abrir(); PreparedStatement sentencia = conexion.prepareStatement(consulta)) {
            sentencia.setString(1, valor);
            try (ResultSet resultado = sentencia.executeQuery()) {
                resultado.next();
                return resultado.getLong(1);
            }
        }
    }

    private static Connection abrir() throws SQLException {
        return DriverManager.getConnection(BASE, USUARIO, CLAVE);
    }

    private static String aleatorio(int bytes) {
        byte[] valor = new byte[bytes];
        new SecureRandom().nextBytes(valor);
        return HexFormat.of().formatHex(valor);
    }
}
