package ec.edu.ups.tipi.recuperacion;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class IpDelClienteDesdeProxyConfiableTest extends PruebaDeIpDelCliente {

    @Test
    void tomaLaIpQueReenviaElProxyConfiable() throws Exception {
        assertEquals("203.0.113.7", ipRegistradaAlSolicitar("203.0.113.7"));
    }

    @Test
    void tomaElPrimerValorNoConfiableDesdeLaDerecha() throws Exception {
        assertEquals("203.0.113.7", ipRegistradaAlSolicitar("198.51.100.1, 203.0.113.7"));
    }

    @Test
    void saltaLosProxiesInternosDeLaCadena() throws Exception {
        assertEquals("203.0.113.7", ipRegistradaAlSolicitar("198.51.100.1, 203.0.113.7, 10.0.0.5"));
    }

    @Test
    void sinCabeceraRegistraLaConexionDirecta() throws Exception {
        assertEquals("127.0.0.1", ipRegistradaAlSolicitar(null));
    }
}
