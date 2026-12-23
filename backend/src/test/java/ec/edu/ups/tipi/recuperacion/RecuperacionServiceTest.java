package ec.edu.ups.tipi.recuperacion;

import ec.edu.ups.tipi.apoyo.ClienteApi;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.DatosDePrueba.Cuenta;
import ec.edu.ups.tipi.apoyo.Respuesta;
import ec.edu.ups.tipi.correo.MensajeCorreo;
import ec.edu.ups.tipi.correo.ResultadoEnvio;
import ec.edu.ups.tipi.correo.ServicioCorreo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RecuperacionServiceTest {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private static final String CLAVE_NUEVA = "ClaveNueva2027x";
    private static final String OTRA_CLAVE = "OtraClave2028y";
    private static final String ENLACE_INVALIDO = "El enlace no es válido o ya expiró. Solicite uno nuevo.";
    private static final String SEPARADOR = "/restablecer#token=";

    @TestConfiguration
    static class Configuracion {

        @Bean
        BuzonDePrueba buzonDePrueba() {
            return new BuzonDePrueba();
        }
    }

    static class BuzonDePrueba {

        private final List<CorreoRecuperacion> correos = new CopyOnWriteArrayList<>();

        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        public void recibir(CorreoRecuperacion correo) {
            correos.add(correo);
        }

        List<CorreoRecuperacion> de(Cuenta cuenta) {
            return correos.stream().filter(c -> c.destinatario().equals(correoDe(cuenta))).toList();
        }
    }

    @LocalServerPort
    private int puerto;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder codificador;

    @Autowired
    private BuzonDePrueba buzon;

    @MockitoBean
    private ServicioCorreo correo;

    @Value("${tipi.storage.directorio}")
    private String directorio;

    @Value("${tipi.recuperacion.minutos-validez}")
    private int minutosValidez;

    @Value("${tipi.recuperacion.max-por-cuenta-hora}")
    private int maximoPorCuenta;

    @Value("${tipi.recuperacion.max-por-ip-15-minutos}")
    private int maximoPorIp;

    private DatosDePrueba datos;
    private ClienteApi api;
    private Cuenta cuenta;

    @BeforeEach
    void preparar() {
        when(correo.enviar(anyString(), any(MensajeCorreo.class))).thenReturn(new ResultadoEnvio(1, 1, null));
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
        cuenta = datos.usuario("RESP_INSTITUCIONAL", datos.institucion());
    }

    @Test
    void unaCuentaExistenteRecibeElEnlaceYLaBaseSoloGuardaElHash() throws Exception {
        String ip = ipDePrueba();
        solicitar(correoDe(cuenta).toUpperCase(), ip);

        List<CorreoRecuperacion> correos = buzon.de(cuenta);
        assertEquals(1, correos.size());
        String token = tokenDe(correos.get(0));
        assertTrue(token.matches("[A-Za-z0-9_-]{43}"), "El token no tiene el formato esperado");
        assertEquals(minutosValidez, correos.get(0).minutosValidez());
        verify(correo, timeout(10_000)).enviar(eq(correoDe(cuenta)),
                argThat((MensajeCorreo mensaje) -> correos.get(0).enlace().equals(mensaje.valores().get("enlace"))));

        List<Map<String, Object>> filas = tokens(cuenta);
        assertEquals(1, filas.size());
        Map<String, Object> fila = filas.get(0);
        assertEquals(DatosDePrueba.sha256Hex(token.getBytes(StandardCharsets.UTF_8)), fila.get("token_hash"));
        assertTrue(fila.values().stream().noneMatch(valor -> String.valueOf(valor).contains(token)));
        assertEquals(ip, fila.get("solicitado_ip"));
        assertEquals(Duration.ofMinutes(minutosValidez), Duration.between(
                ((Timestamp) fila.get("created_at")).toInstant(), ((Timestamp) fila.get("expira_en")).toInstant()));
        assertEquals(List.of("Enlace de recuperación generado y enviado al correo registrado"), detalles(cuenta));
        assertEquals(204, validar(token).estado());
    }

    @Test
    void unIdentificadorInexistenteYUnaCuentaInactivaRespondenIgualSinEnviarCorreo() throws Exception {
        String inexistente = "no-existe-" + DatosDePrueba.sufijo();
        jdbc.update("update usuarios set activo = false where id = ?", cuenta.id());
        int antes = buzon.correos.size();

        solicitar(inexistente, ipDePrueba());
        solicitar(cuenta.usuario(), ipDePrueba());

        assertEquals(antes, buzon.correos.size());
        assertTrue(tokens(cuenta).isEmpty());
        assertEquals(List.of("Cuenta inactiva; no se envió correo"), detalles(cuenta));
        assertEquals("Identificador no registrado; no se envió correo", jdbc.queryForObject(
                "select detalle from auditoria where accion = 'RECUPERACION_SOLICITADA' and identificador = ?",
                String.class, inexistente));
    }

    @Test
    void elLimitePorCuentaDetieneLosEnviosAunqueCambieLaIp() throws Exception {
        for (int i = 0; i < maximoPorCuenta; i++) {
            solicitar(cuenta.usuario(), ipDePrueba());
        }
        assertEquals(maximoPorCuenta, buzon.de(cuenta).size());

        solicitar(cuenta.usuario(), ipDePrueba());

        assertEquals(maximoPorCuenta, buzon.de(cuenta).size());
        assertEquals(maximoPorCuenta, tokens(cuenta).size());
        assertTrue(detalles(cuenta).contains("Límite de solicitudes por cuenta alcanzado; no se envió correo"));
        assertEquals(204, validar(ultimoToken(cuenta)).estado());
    }

    @Test
    void elLimitePorIpDetieneLosEnviosSoloDesdeEsaDireccion() throws Exception {
        String ip = ipDePrueba();
        for (int i = 0; i < maximoPorIp; i++) {
            solicitar("no-existe-" + DatosDePrueba.sufijo(), ip);
        }

        solicitar(cuenta.usuario(), ip);
        assertTrue(buzon.de(cuenta).isEmpty());
        assertTrue(tokens(cuenta).isEmpty());
        assertEquals("Límite de solicitudes por IP alcanzado; no se envió correo", jdbc.queryForObject(
                "select detalle from auditoria where accion = 'RECUPERACION_SOLICITADA' and identificador = ?",
                String.class, cuenta.usuario()));

        solicitar(cuenta.usuario(), ipDePrueba());
        assertEquals(1, buzon.de(cuenta).size());
    }

    @Test
    void unEnlaceVencidoNoSirve() throws Exception {
        String token = solicitarToken(cuenta);
        jdbc.update("""
                update tokens_recuperacion set created_at = now() - interval '2 hours', expira_en = now() - interval '1 minute'
                where usuario_id = ?
                """, cuenta.id());

        comprobarEnlaceInvalido(token);
    }

    @Test
    void unEnlaceUsadoNoSirveOtraVez() throws Exception {
        String token = solicitarToken(cuenta);
        assertEquals(204, restablecer(token, CLAVE_NUEVA).estado());

        comprobarEnlaceInvalido(token);
        assertEquals(200, api.login(cuenta.usuario(), CLAVE_NUEVA).estado());
    }

    @Test
    void unEnlaceNuevoReemplazaAlAnterior() throws Exception {
        String anterior = solicitarToken(cuenta);
        String nuevo = solicitarToken(cuenta);

        comprobarEnlaceInvalido(anterior);
        assertEquals(204, validar(nuevo).estado());
        assertEquals(204, restablecer(nuevo, CLAVE_NUEVA).estado());
    }

    @Test
    void unTokenDesconocidoOUnaCuentaDesactivadaNoRestablecen() throws Exception {
        comprobarEnlaceInvalido("A".repeat(43));
        String token = solicitarToken(cuenta);
        jdbc.update("update usuarios set activo = false where id = ?", cuenta.id());

        comprobarEnlaceInvalido(token);
        assertNull(tokens(cuenta).get(0).get("usado_en"));
    }

    @Test
    void laContrasenaIgualALaActualSeRechazaSinGastarElEnlace() throws Exception {
        String token = solicitarToken(cuenta);

        Respuesta respuesta = restablecer(token, DatosDePrueba.CLAVE);

        assertEquals(400, respuesta.estado(), respuesta.texto());
        assertEquals("La contraseña nueva debe ser distinta de la actual.", respuesta.detalle());
        assertEquals(204, validar(token).estado());
        assertEquals(200, api.login(cuenta.usuario(), DatosDePrueba.CLAVE).estado());
    }

    @Test
    void restablecerCierraLasSesionesQuitaElBloqueoEInvalidaLosOtrosEnlaces() throws Exception {
        String sesion = api.token(cuenta.usuario(), DatosDePrueba.CLAVE);
        assertEquals(200, api.get("/api/auth/me", sesion).estado());
        String token = solicitarToken(cuenta);
        String otro = "B".repeat(33) + DatosDePrueba.sufijo();
        jdbc.update("""
                insert into tokens_recuperacion (usuario_id, token_hash, expira_en) values (?, ?, now() + interval '20 minutes')
                """, cuenta.id(), DatosDePrueba.sha256Hex(otro.getBytes(StandardCharsets.UTF_8)));
        assertEquals(204, validar(otro).estado());
        jdbc.update("""
                update usuarios set intentos_fallidos = 5, bloqueado_hasta = now() + interval '1 hour',
                    debe_cambiar_password = true where id = ?
                """, cuenta.id());

        assertEquals(204, restablecer(token, CLAVE_NUEVA).estado());

        assertEquals(401, api.get("/api/auth/me", sesion).estado());
        Map<String, Object> usuario = jdbc.queryForMap("""
                select password_hash, intentos_fallidos, bloqueado_hasta, debe_cambiar_password from usuarios where id = ?
                """, cuenta.id());
        assertTrue(codificador.matches(CLAVE_NUEVA, (String) usuario.get("password_hash")));
        assertEquals(0, ((Number) usuario.get("intentos_fallidos")).intValue());
        assertNull(usuario.get("bloqueado_hasta"));
        assertEquals(Boolean.FALSE, usuario.get("debe_cambiar_password"));
        assertEquals(401, api.login(cuenta.usuario(), DatosDePrueba.CLAVE).estado());
        assertEquals(200, api.login(cuenta.usuario(), CLAVE_NUEVA).estado());

        List<Map<String, Object>> filas = tokens(cuenta);
        assertEquals(2, filas.size());
        assertNotNull(filas.get(0).get("usado_en"));
        assertNull(filas.get(0).get("invalidado_en"));
        assertNull(filas.get(1).get("usado_en"));
        assertNotNull(filas.get(1).get("invalidado_en"));
        Respuesta conElOtro = restablecer(otro, OTRA_CLAVE);
        assertEquals(400, conElOtro.estado());
        assertEquals(ENLACE_INVALIDO, conElOtro.detalle());
        assertEquals(1L, jdbc.queryForObject("""
                select count(*) from auditoria where accion = 'PASSWORD_RECUPERADA' and usuario_id = ?
                """, Long.class, cuenta.id()));
    }

    private void comprobarEnlaceInvalido(String token) {
        String hashAntes = hashDeLaClave();
        for (Respuesta respuesta : List.of(validar(token), restablecer(token, OTRA_CLAVE))) {
            assertEquals(400, respuesta.estado(), respuesta.texto());
            assertEquals(ENLACE_INVALIDO, respuesta.detalle());
        }
        assertEquals(hashAntes, hashDeLaClave());
    }

    private String hashDeLaClave() {
        return jdbc.queryForObject("select password_hash from usuarios where id = ?", String.class, cuenta.id());
    }

    private Respuesta validar(String token) {
        return api.post("/api/auth/restablecer/validar", null, Map.of("token", token));
    }

    private Respuesta restablecer(String token, String clave) {
        return api.post("/api/auth/restablecer", null, Map.of("token", token, "passwordNueva", clave));
    }

    private String solicitarToken(Cuenta destino) throws IOException, InterruptedException {
        solicitar(destino.usuario(), ipDePrueba());
        return ultimoToken(destino);
    }

    private String ultimoToken(Cuenta destino) {
        List<CorreoRecuperacion> correos = buzon.de(destino);
        assertFalse(correos.isEmpty(), "No se generó el correo de recuperación");
        return tokenDe(correos.get(correos.size() - 1));
    }

    private void solicitar(String identificador, String ip) throws IOException, InterruptedException {
        HttpResponse<String> respuesta = HTTP.send(HttpRequest.newBuilder(
                                URI.create("http://127.0.0.1:" + puerto + "/api/auth/recuperar"))
                        .timeout(Duration.ofSeconds(20))
                        .header("Content-Type", "application/json")
                        .header("X-Forwarded-For", ip)
                        .POST(HttpRequest.BodyPublishers.ofString(
                                ClienteApi.json(Map.of("identificador", identificador))))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(202, respuesta.statusCode(), respuesta.body());
        assertEquals("", respuesta.body());
    }

    private List<Map<String, Object>> tokens(Cuenta destino) {
        return jdbc.queryForList("select * from tokens_recuperacion where usuario_id = ? order by id", destino.id());
    }

    private List<String> detalles(Cuenta destino) {
        return jdbc.queryForList("""
                select detalle from auditoria where accion = 'RECUPERACION_SOLICITADA' and usuario_id = ? order by id
                """, String.class, destino.id());
    }

    private static String tokenDe(CorreoRecuperacion correo) {
        int inicio = correo.enlace().indexOf(SEPARADOR);
        assertTrue(inicio > 0, "El enlace no apunta a la página de restablecer");
        return correo.enlace().substring(inicio + SEPARADOR.length());
    }

    private static String correoDe(Cuenta cuenta) {
        return cuenta.usuario() + "@prueba.tipi.test";
    }

    private static String ipDePrueba() {
        ThreadLocalRandom azar = ThreadLocalRandom.current();
        return "198." + azar.nextInt(18, 20) + "." + azar.nextInt(256) + "." + azar.nextInt(1, 255);
    }
}
