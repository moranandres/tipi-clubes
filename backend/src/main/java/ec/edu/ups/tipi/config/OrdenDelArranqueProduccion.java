package ec.edu.ups.tipi.config;

import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration
@Profile("prod")
public class OrdenDelArranqueProduccion {

    @Bean
    public FlywayConfigurationCustomizer validacionAntesDeMigrar(ValidacionConfiguracionProduccion validacion) {
        return configuracion -> {
        };
    }
}
