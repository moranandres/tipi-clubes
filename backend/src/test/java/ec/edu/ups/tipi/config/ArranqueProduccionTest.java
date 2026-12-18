package ec.edu.ups.tipi.config;

import ec.edu.ups.tipi.respaldos.RespaldoPropiedades;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.security.SecureRandom;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("prod")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:postgresql://localhost:5432/tipi_clubes_test",
        "spring.datasource.username=${TIPI_TEST_DB_USERNAME:postgres}",
        "spring.datasource.hikari.password=${TIPI_TEST_DB_PASSWORD:Salesiana}",
        "spring.datasource.hikari.maximum-pool-size=2",
        "spring.datasource.hikari.data-source-properties.ApplicationName=tipi-pruebas-prod",
        "tipi.frontend.base-url=https://clubes.tipi-arranque.test",
        "tipi.cors.allowed-origins=https://clubes.tipi-arranque.test",
        "tipi.storage.directorio=target/uploads-prod-test",
        "tipi.respaldos.habilitado=false",
        "tipi.respaldos.clave=",
        "tipi.respaldos.directorio=target/respaldos-prod-test",
        "tipi.respaldos.cron=0 0 0 29 2 *",
        "tipi.correo.avisos=",
        "tipi.correo.avisos-cron=0 0 0 29 2 *",
        "tipi.correo.remitente=TIPI 3.0 <no-responder@tipi-arranque.test>",
        "tipi.security.limpieza-cron=-",
        "spring.mail.host=smtp.tipi-arranque.test",
        "spring.mail.port=587",
        "spring.mail.username=usuario-sintetico",
        "spring.mail.properties.mail.smtp.auth=true",
        "spring.mail.properties.mail.smtp.starttls.enable=true",
        "spring.mail.properties.mail.smtp.ssl.enable=false"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ArranqueProduccionTest {

    @Autowired
    private ApplicationContext contexto;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private RespaldoPropiedades respaldos;

    @DynamicPropertySource
    static void secretos(DynamicPropertyRegistry registro) {
        registro.add("tipi.security.jwt-secret", () -> aleatorio(32));
        registro.add("spring.mail.password", () -> aleatorio(16));
        registro.add("spring.datasource.password", () -> aleatorio(16));
        registro.add("tipi.bootstrap.admin-password", () -> "Arranque#7" + aleatorio(8));
    }

    @Test
    void arrancaConElPerfilDeProduccionYSuValidacion() {
        assertThat(contexto.getEnvironment().getActiveProfiles()).containsExactly("prod");
        assertThat(contexto.getBeansOfType(ValidacionConfiguracionProduccion.class)).hasSize(1);
        assertThat(respaldos.habilitado()).isFalse();
    }

    @Test
    void usaExclusivamenteLaBaseDePruebas() {
        assertThat(jdbc.queryForObject("select current_database()", String.class)).isEqualTo("tipi_clubes_test");
    }

    private static String aleatorio(int bytes) {
        byte[] valor = new byte[bytes];
        new SecureRandom().nextBytes(valor);
        return HexFormat.of().formatHex(valor);
    }
}
