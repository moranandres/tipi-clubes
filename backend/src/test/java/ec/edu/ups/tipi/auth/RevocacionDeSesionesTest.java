package ec.edu.ups.tipi.auth;

import ec.edu.ups.tipi.apoyo.ClienteApi;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.DatosDePrueba.Cuenta;
import ec.edu.ups.tipi.apoyo.Respuesta;
import ec.edu.ups.tipi.apoyo.ResultadosB7;
import ec.edu.ups.tipi.security.LimpiezaTokensRevocados;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RevocacionDeSesionesTest {

    private static final String ME = "/api/auth/me";
    private static final String CLUBES = "/api/clubes";
    private static final String CLAVE_NUEVA = "ClaveNueva2027x";
    private static final List<List<Object>> FILAS = new ArrayList<>();
    private static final Base64.Encoder BASE64 = Base64.getUrlEncoder().withoutPadding();

    @LocalServerPort
    private int puerto;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder codificador;

    @Autowired
    private LimpiezaTokensRevocados limpieza;

    @Value("${tipi.storage.directorio}")
    private String directorio;

    @Value("${tipi.security.jwt-secret}")
    private String secreto;

    @Value("${tipi.security.max-failed-attempts}")
    private int maximoIntentos;

    private DatosDePrueba datos;
    private ClienteApi api;
    private Long institucion;

    @BeforeEach
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
        institucion = datos.institucion();
    }

    @AfterAll
    static void escribirResultados() {
        List<List<Object>> filas;
        synchronized (FILAS) {
            filas = new ArrayList<>(FILAS);
        }
        filas.sort(Comparator.comparing(fila -> (Integer) fila.get(0)));
        ResultadosB7.escribir("revocacion.csv",
                List.of("caso", "descripcion", "peticion", "esperado", "obtenido", "resultado"), filas);
    }

    @Test
    void elLogoutRevocaSoloElTokenDeEsaSesion() {
        Cuenta cuenta = responsable();
        String tokenA = token(cuenta);
        String tokenB = token(cuenta);
        testigos(1, "Antes del logout, token A", tokenA, 200);
        testigos(1, "Antes del logout, token B de otro inicio de sesión", tokenB, 200);

        comprobar(1, "Logout con el token A", "POST /api/auth/logout", 204,
                api.post("/api/auth/logout", tokenA, null));
        testigos(1, "Después del logout, token A", tokenA, 401);
        testigos(1, "Después del logout, token B sigue vigente", tokenB, 200);

        JsonNode carga = carga(tokenA);
        Map<String, Object> revocado = jdbc.queryForMap(
                "select usuario_id, expira_en from tokens_revocados where jti = ?",
                UUID.fromString(carga.get("jti").asString()));
        assertEquals(cuenta.id(), ((Number) revocado.get("usuario_id")).longValue());
        Instant expira = ((Timestamp) revocado.get("expira_en")).toInstant();
        comprobar(1, "tokens_revocados guarda el jti con expira_en igual a la exp del token",
                "SELECT tokens_revocados", carga.get("exp").asLong(), expira.getEpochSecond());
    }

    @Test
    void repetirElLogoutConElMismoTokenRespondeNoAutorizadoSinDuplicar() {
        Cuenta cuenta = responsable();
        String tokenA = token(cuenta);
        comprobar(2, "Primer logout", "POST /api/auth/logout", 204, api.post("/api/auth/logout", tokenA, null));
        comprobar(2, "Segundo logout con el mismo token", "POST /api/auth/logout", 401,
                api.post("/api/auth/logout", tokenA, null));
        long filas = jdbc.queryForObject("select count(*) from tokens_revocados where jti = ?", Long.class,
                UUID.fromString(carga(tokenA).get("jti").asString()));
        comprobar(2, "Filas en tokens_revocados para ese jti", "SELECT tokens_revocados", 1, filas);
    }

    @Test
    void cerrarSesionesInvalidaTodosLosTokensDelUsuario() {
        Cuenta cuenta = responsable();
        String token1 = token(cuenta);
        String token2 = token(cuenta);
        int versionAntes = version(cuenta);
        testigos(3, "Antes de cerrar sesiones, token 1", token1, 200);
        testigos(3, "Antes de cerrar sesiones, token 2", token2, 200);
        comprobar(3, "Cerrar todas las sesiones", "POST /api/auth/cerrar-sesiones", 204,
                api.post("/api/auth/cerrar-sesiones", token1, null));
        testigos(3, "Después de cerrar sesiones, token 1", token1, 401);
        testigos(3, "Después de cerrar sesiones, token 2", token2, 401);
        comprobar(3, "version_token sube en 1", "SELECT usuarios.version_token", versionAntes + 1, version(cuenta));
    }

    @Test
    void cambiarLaClaveInvalidaLosTokensAnterioresYEntregaUnoNuevo() {
        Cuenta cuenta = responsable();
        String token1 = token(cuenta);
        String token2 = token(cuenta);
        testigos(4, "Antes del cambio de clave, token 1", token1, 200);
        Respuesta cambio = api.post("/api/auth/cambiar-password", token1,
                Map.of("passwordActual", DatosDePrueba.CLAVE, "passwordNueva", CLAVE_NUEVA));
        comprobar(4, "Cambiar la contraseña", "POST /api/auth/cambiar-password", 200, cambio);
        String nuevo = cambio.json().get("accessToken").asString();
        testigos(4, "Después del cambio, token 1", token1, 401);
        testigos(4, "Después del cambio, token 2", token2, 401);
        testigos(4, "Token que devuelve cambiar-password", nuevo, 200);
        comprobar(4, "Login con la clave anterior", "POST /api/auth/login", 401,
                api.login(cuenta.usuario(), DatosDePrueba.CLAVE));
        comprobar(4, "Login con la clave nueva", "POST /api/auth/login", 200, api.login(cuenta.usuario(), CLAVE_NUEVA));
    }

    @Test
    void lasAccionesDelAdministradorSobreOtraCuentaCierranSusSesiones() {
        String administrador = token(datos.usuario("ADMIN", null));
        Long otraInstitucion = datos.institucion();

        Cuenta porRol = responsable();
        String tokenRol = token(porRol);
        testigos(5, "Antes de cambiar el rol", tokenRol, 200);
        comprobar(5, "ADMIN cambia el rol a DOCENTE", "PUT /api/usuarios/{id}", 200,
                api.put("/api/usuarios/" + porRol.id(), administrador, datosCuenta(porRol, "DOCENTE", institucion)));
        testigos(5, "Después de cambiar el rol", tokenRol, 401);

        Cuenta porInstitucion = responsable();
        String tokenInstitucion = token(porInstitucion);
        testigos(5, "Antes de cambiar la institución", tokenInstitucion, 200);
        comprobar(5, "ADMIN cambia la institución", "PUT /api/usuarios/{id}", 200,
                api.put("/api/usuarios/" + porInstitucion.id(), administrador,
                        datosCuenta(porInstitucion, "RESP_INSTITUCIONAL", otraInstitucion)));
        testigos(5, "Después de cambiar la institución", tokenInstitucion, 401);

        Cuenta porDesactivacion = responsable();
        String tokenDesactivacion = token(porDesactivacion);
        testigos(5, "Antes de desactivar la cuenta", tokenDesactivacion, 200);
        comprobar(5, "ADMIN desactiva la cuenta", "PATCH /api/usuarios/{id}/estado", 200,
                api.patch("/api/usuarios/" + porDesactivacion.id() + "/estado", administrador, Map.of("activo", false)));
        testigos(5, "Después de desactivar la cuenta", tokenDesactivacion, 401);

        Cuenta porRestablecimiento = responsable();
        String tokenRestablecimiento = token(porRestablecimiento);
        testigos(5, "Antes de restablecer la clave", tokenRestablecimiento, 200);
        comprobar(5, "ADMIN asigna una clave temporal", "POST /api/usuarios/{id}/restablecer-password", 204,
                api.post("/api/usuarios/" + porRestablecimiento.id() + "/restablecer-password", administrador,
                        Map.of("passwordTemporal", CLAVE_NUEVA)));
        testigos(5, "Después de restablecer la clave", tokenRestablecimiento, 401);
    }

    @Test
    void elRestablecimientoPorCorreoCierraLasSesionesAbiertas() {
        Cuenta cuenta = responsable();
        String anterior = token(cuenta);
        testigos(6, "Antes de restablecer por correo", anterior, 200);
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        String enlace = BASE64.encodeToString(bytes);
        jdbc.update("""
                insert into tokens_recuperacion (usuario_id, token_hash, expira_en, solicitado_ip)
                values (?, ?, now() + interval '30 minutes', '127.0.0.1')
                """, cuenta.id(), DatosDePrueba.sha256Hex(enlace.getBytes(StandardCharsets.UTF_8)));
        comprobar(6, "Restablecer con el enlace del correo", "POST /api/auth/restablecer", 204,
                api.post("/api/auth/restablecer", null, Map.of("token", enlace, "passwordNueva", CLAVE_NUEVA)));
        testigos(6, "Después de restablecer por correo", anterior, 401);
        comprobar(6, "Login con la clave restablecida", "POST /api/auth/login", 200,
                api.login(cuenta.usuario(), CLAVE_NUEVA));
    }

    @Test
    void losTokensManipuladosOFalsificadosSonRechazados() {
        Cuenta cuenta = responsable();
        String legitimo = token(cuenta);
        JsonNode carga = carga(legitimo);
        String[] partes = legitimo.split("\\.");
        SecretKey clave = Keys.hmacShaKeyFor(secreto.getBytes(StandardCharsets.UTF_8));
        SecretKey otraClave = Keys.hmacShaKeyFor(("otra-clave-que-no-es-la-del-sistema-" + UUID.randomUUID())
                .getBytes(StandardCharsets.UTF_8));
        Instant ahora = Instant.now();

        testigos(7, "Control: token legítimo", legitimo, 200);
        String cargaAdmin = BASE64.encodeToString(ClienteApi.json(Map.of("jti", carga.get("jti").asString(),
                "sub", cuenta.usuario(), "uid", cuenta.id(), "rol", "ADMIN", "ver", carga.get("ver").asInt(),
                "iat", carga.get("iat").asLong(), "exp", carga.get("exp").asLong()))
                .getBytes(StandardCharsets.UTF_8));
        testigos(7, "Payload cambiado a rol ADMIN con la firma original", partes[0] + "." + cargaAdmin + "."
                + partes[2], 401);
        testigos(7, "Firmado con otra clave", firmar(otraClave, cuenta.usuario(), 0, UUID.randomUUID(),
                ahora.plus(10, ChronoUnit.MINUTES)), 401);
        String sinAlgoritmo = BASE64.encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8))
                + "." + partes[1] + ".";
        testigos(7, "Encabezado con alg none y sin firma", sinAlgoritmo, 401);
        testigos(7, "Vencido y firmado con la clave del sistema", firmar(clave, cuenta.usuario(), 0, UUID.randomUUID(),
                ahora.minus(1, ChronoUnit.MINUTES)), 401);
        testigos(7, "Sin el claim ver, firmado con la clave del sistema", Jwts.builder()
                .id(UUID.randomUUID().toString()).subject(cuenta.usuario()).claim("uid", cuenta.id())
                .issuedAt(Date.from(ahora)).expiration(Date.from(ahora.plus(10, ChronoUnit.MINUTES)))
                .signWith(clave).compact(), 401);

        comprobar(7, "Cerrar sesiones para subir version_token", "POST /api/auth/cerrar-sesiones", 204,
                api.post("/api/auth/cerrar-sesiones", legitimo, null));
        testigos(7, "Con ver anterior, firmado con la clave del sistema", firmar(clave, cuenta.usuario(), 0,
                UUID.randomUUID(), ahora.plus(10, ChronoUnit.MINUTES)), 401);
        testigos(7, "Control: forjado con la clave del sistema y ver vigente", firmar(clave, cuenta.usuario(), 1,
                UUID.randomUUID(), ahora.plus(10, ChronoUnit.MINUTES)), 200);

        UUID revocado = UUID.randomUUID();
        jdbc.update("insert into tokens_revocados (jti, usuario_id, expira_en) values (?, ?, now() + interval '1 hour')",
                revocado, cuenta.id());
        testigos(7, "Con jti revocado y firma válida", firmar(clave, cuenta.usuario(), 1, revocado,
                ahora.plus(10, ChronoUnit.MINUTES)), 401);

        Cuenta victima = responsable();
        jdbc.update("update usuarios set version_token = 7 where id = ?", victima.id());
        testigos(7, "Con sub de otro usuario, firma válida y ver ajeno", firmar(clave, victima.usuario(), 1,
                UUID.randomUUID(), ahora.plus(10, ChronoUnit.MINUTES)), 401);
    }

    @Test
    void conContrasenaTemporalSoloSePermitenLasRutasDeSesion() {
        Cuenta cuenta = datos.usuario("RESP_INSTITUCIONAL", institucion, true);
        String temporal = token(cuenta);
        comprobar(8, "Con contraseña temporal", "GET " + ME, 200, api.get(ME, temporal));
        Respuesta negocio = api.get(CLUBES, temporal);
        comprobar(8, "Con contraseña temporal", "GET " + CLUBES, 403, negocio);
        assertTrue(negocio.detalle().contains("Debe cambiar su contraseña temporal"), negocio.texto());
    }

    @Test
    void losIntentosFallidosBloqueanLaConexionSinInvalidarElTokenEmitidoAntes() {
        Cuenta cuenta = responsable();
        String anterior = token(cuenta);
        testigos(9, "Antes de los intentos fallidos", anterior, 200);
        for (int intento = 1; intento < maximoIntentos; intento++) {
            comprobar(9, "Login fallido " + intento + " de " + maximoIntentos, "POST /api/auth/login", 401,
                    api.login(cuenta.usuario(), "ClaveEquivocada1"));
        }
        comprobar(9, "Login fallido " + maximoIntentos + " de " + maximoIntentos + " bloquea la conexión",
                "POST /api/auth/login", 429, api.login(cuenta.usuario(), "ClaveEquivocada1"));
        assertNull(jdbc.queryForObject("select bloqueado_hasta from usuarios where id = ?", Timestamp.class,
                cuenta.id()));
        testigos(9, "Con la conexión bloqueada, token emitido antes", anterior, 200);
        comprobar(9, "Login con la clave correcta desde la conexión bloqueada", "POST /api/auth/login", 429,
                api.login(cuenta.usuario(), DatosDePrueba.CLAVE));
    }

    @Test
    void unBloqueoRegistradoEnLaCuentaInvalidaElTokenEmitidoAntes() {
        Cuenta cuenta = responsable();
        String anterior = token(cuenta);
        testigos(11, "Antes del bloqueo de la cuenta", anterior, 200);
        jdbc.update("update usuarios set bloqueado_hasta = now() + interval '15 minutes' where id = ?", cuenta.id());
        testigos(11, "Con bloqueado_hasta vigente en la cuenta, token emitido antes", anterior, 401);
        comprobar(11, "Login con la clave correcta con bloqueado_hasta vigente", "POST /api/auth/login", 401,
                api.login(cuenta.usuario(), DatosDePrueba.CLAVE));
    }

    @Test
    void laLimpiezaBorraLosRevocadosVencidosYConservaLosVigentes() {
        Cuenta cuenta = responsable();
        UUID vencido = UUID.randomUUID();
        UUID vigente = UUID.randomUUID();
        jdbc.update("insert into tokens_revocados (jti, usuario_id, expira_en) values (?, ?, now() - interval '1 hour')",
                vencido, cuenta.id());
        jdbc.update("insert into tokens_revocados (jti, usuario_id, expira_en) values (?, ?, now() + interval '1 hour')",
                vigente, cuenta.id());
        limpieza.limpiar();
        comprobar(10, "Revocado vencido tras la limpieza", "LimpiezaTokensRevocados.limpiar()", 0,
                jdbc.queryForObject("select count(*) from tokens_revocados where jti = ?", Long.class, vencido));
        comprobar(10, "Revocado vigente tras la limpieza", "LimpiezaTokensRevocados.limpiar()", 1,
                jdbc.queryForObject("select count(*) from tokens_revocados where jti = ?", Long.class, vigente));
    }

    private Cuenta responsable() {
        return datos.usuario("RESP_INSTITUCIONAL", institucion);
    }

    private String token(Cuenta cuenta) {
        return api.token(cuenta.usuario(), DatosDePrueba.CLAVE);
    }

    private int version(Cuenta cuenta) {
        return jdbc.queryForObject("select version_token from usuarios where id = ?", Integer.class, cuenta.id());
    }

    private Map<String, Object> datosCuenta(Cuenta cuenta, String rol, Long institucionId) {
        return Map.of("email", cuenta.usuario() + "@prueba.tipi.test", "nombres", "Cuenta", "apellidos", "De prueba",
                "rolCodigo", rol, "institucionId", institucionId);
    }

    private String firmar(SecretKey clave, String usuario, int version, UUID jti, Instant expiracion) {
        Instant emision = expiracion.minus(30, ChronoUnit.MINUTES);
        return Jwts.builder()
                .id(jti.toString())
                .subject(usuario)
                .claim("rol", "RESP_INSTITUCIONAL")
                .claim("ver", version)
                .issuedAt(Date.from(emision))
                .expiration(Date.from(expiracion))
                .signWith(clave)
                .compact();
    }

    private JsonNode carga(String token) {
        return ClienteApi.leer(new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]),
                StandardCharsets.UTF_8));
    }

    private void testigos(int caso, String descripcion, String token, int esperado) {
        comprobar(caso, descripcion, "GET " + ME, esperado, api.get(ME, token));
        comprobar(caso, descripcion, "GET " + CLUBES, esperado, api.get(CLUBES, token));
    }

    private void comprobar(int caso, String descripcion, String peticion, int esperado, Respuesta respuesta) {
        comprobar(caso, descripcion, peticion, (long) esperado, (long) respuesta.estado());
    }

    private void comprobar(int caso, String descripcion, String peticion, long esperado, long obtenido) {
        synchronized (FILAS) {
            FILAS.add(List.of(caso, descripcion, peticion, esperado, obtenido, esperado == obtenido ? "PASA" : "FALLA"));
        }
        assertEquals(esperado, obtenido, () -> "Caso " + caso + ", " + descripcion + ", " + peticion);
    }
}
