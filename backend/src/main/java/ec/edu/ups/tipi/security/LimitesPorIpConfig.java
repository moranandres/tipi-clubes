package ec.edu.ups.tipi.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;

@Configuration
public class LimitesPorIpConfig {

    public static final String LOGIN_FALLIDO = "limiteDeLoginFallidoPorIp";
    public static final String VERIFICACION_PUBLICA = "limiteDeVerificacionPublicaPorIp";

    @Bean(LOGIN_FALLIDO)
    public LimitePorIp limiteDeLoginFallidoPorIp(
            @Value("${tipi.limites.login.fallidos-por-ip}") int maximo,
            @Value("${tipi.limites.login.ventana-minutos}") long minutos) {
        return new LimitePorIp("Demasiados intentos fallidos desde esta conexión", maximo,
                Duration.ofMinutes(minutos), Clock.systemUTC());
    }

    @Bean(VERIFICACION_PUBLICA)
    public LimitePorIp limiteDeVerificacionPublicaPorIp(
            @Value("${tipi.limites.verificacion.consultas-por-ip}") int maximo,
            @Value("${tipi.limites.verificacion.ventana-minutos}") long minutos) {
        return new LimitePorIp("Demasiadas consultas de certificados desde esta conexión", maximo,
                Duration.ofMinutes(minutos), Clock.systemUTC());
    }

    @Bean
    public BloqueoPorCuentaEIp bloqueoDeLoginPorCuentaEIp(
            @Value("${tipi.security.max-failed-attempts}") int maximo,
            @Value("${tipi.security.lock-minutes}") long minutosDeBloqueo,
            @Value("${tipi.limites.login.alerta-por-cuenta}") int umbralDeAlerta,
            @Value("${tipi.limites.login.alerta-ventana-minutos}") long minutosDeAlerta) {
        return new BloqueoPorCuentaEIp("Demasiados intentos con este usuario desde esta conexión", maximo,
                Duration.ofMinutes(minutosDeBloqueo), umbralDeAlerta, Duration.ofMinutes(minutosDeAlerta),
                Clock.systemUTC());
    }
}
