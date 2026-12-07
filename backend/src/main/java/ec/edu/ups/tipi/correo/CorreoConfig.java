package ec.edu.ups.tipi.correo;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(CorreoPropiedades.class)
public class CorreoConfig {
}
