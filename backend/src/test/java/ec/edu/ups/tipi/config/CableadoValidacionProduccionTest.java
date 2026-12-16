package ec.edu.ups.tipi.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

class CableadoValidacionProduccionTest {

    private final ApplicationContextRunner contexto = new ApplicationContextRunner()
            .withUserConfiguration(ValidacionConfiguracionProduccion.class)
            .withPropertyValues(
                    "tipi.security.jwt-secret=" + aleatorio(32),
                    "tipi.frontend.base-url=https://clubes.tipi-arranque.test",
                    "tipi.cors.allowed-origins=https://clubes.tipi-arranque.test",
                    "tipi.respaldos.habilitado=true",
                    "tipi.respaldos.clave=" + Base64.getEncoder().encodeToString(bytesAleatorios(32)),
                    "tipi.respaldos.directorio=/var/lib/tipi/respaldos",
                    "tipi.storage.directorio=/var/lib/tipi/archivos",
                    "spring.mail.host=smtp.tipi-arranque.test",
                    "tipi.correo.remitente=TIPI 3.0 <no-responder@tipi-arranque.test>",
                    "spring.mail.properties.mail.smtp.auth=true",
                    "spring.mail.username=usuario-sintetico",
                    "spring.mail.password=" + aleatorio(16),
                    "spring.mail.properties.mail.smtp.ssl.enable=false",
                    "spring.mail.properties.mail.smtp.starttls.enable=true");

    @Test
    void arrancaEnProduccionConUnaConfiguracionValida() {
        contexto.withInitializer(c -> c.getEnvironment().setActiveProfiles("prod"))
                .run(arrancado -> {
                    assertThat(arrancado).hasNotFailed();
                    assertThat(arrancado).hasSingleBean(ValidacionConfiguracionProduccion.class);
                });
    }

    @Test
    void detieneElArranqueConElMensajeDeLaValidacion() {
        contexto.withInitializer(c -> c.getEnvironment().setActiveProfiles("prod"))
                .withPropertyValues("spring.mail.host=localhost")
                .run(arrancado -> {
                    assertThat(arrancado).hasFailed();
                    assertThat(arrancado.getStartupFailure())
                            .rootCause()
                            .isInstanceOf(IllegalStateException.class)
                            .hasMessageStartingWith("Configuración de producción incompleta:")
                            .hasMessageContaining("MAIL_HOST debe ser el servidor SMTP real")
                            .hasMessageNotContaining("No default constructor");
                });
    }

    @Test
    void leeLasClavesDelAdministradorYDeLaBaseDesdeLaConfiguracion() {
        contexto.withInitializer(c -> c.getEnvironment().setActiveProfiles("prod"))
                .withPropertyValues("tipi.bootstrap.admin-password=Cambiar#2026",
                        "spring.datasource.password=Salesiana")
                .run(arrancado -> {
                    assertThat(arrancado).hasFailed();
                    assertThat(arrancado.getStartupFailure())
                            .rootCause()
                            .hasMessageContaining("ADMIN_INITIAL_PASSWORD")
                            .hasMessageContaining("contraseña de la base de datos")
                            .hasMessageNotContaining("Cambiar#2026")
                            .hasMessageNotContaining("Salesiana");
                });
    }

    @Test
    void noSeRegistraFueraDelPerfilDeProduccion() {
        contexto.withPropertyValues("spring.mail.host=localhost")
                .run(arrancado -> {
                    assertThat(arrancado).hasNotFailed();
                    assertThat(arrancado).doesNotHaveBean(ValidacionConfiguracionProduccion.class);
                });
    }

    private static String aleatorio(int bytes) {
        return HexFormat.of().formatHex(bytesAleatorios(bytes));
    }

    private static byte[] bytesAleatorios(int cantidad) {
        byte[] bytes = new byte[cantidad];
        new SecureRandom().nextBytes(bytes);
        return bytes;
    }
}
