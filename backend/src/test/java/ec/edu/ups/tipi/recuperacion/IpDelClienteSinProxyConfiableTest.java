package ec.edu.ups.tipi.recuperacion;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "TIPI_PROXIES_INTERNOS=10.0.0.0/8")
class IpDelClienteSinProxyConfiableTest extends PruebaDeIpDelCliente {

    @Test
    void ignoraLaCabeceraSiLaConexionNoVieneDeUnProxyConfiable() throws Exception {
        assertEquals("127.0.0.1", ipRegistradaAlSolicitar("203.0.113.7"));
    }

    @Test
    void ignoraLaCadenaCompletaSiLaConexionNoVieneDeUnProxyConfiable() throws Exception {
        assertEquals("127.0.0.1", ipRegistradaAlSolicitar("198.51.100.1, 203.0.113.7"));
    }

    @Test
    void sinCabeceraRegistraLaConexionDirecta() throws Exception {
        assertEquals("127.0.0.1", ipRegistradaAlSolicitar(null));
    }
}
