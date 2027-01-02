package ec.edu.ups.tipi.respaldos.restauracion;

import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.respaldos.ConexionBase;
import ec.edu.ups.tipi.respaldos.EntradaManifiesto;
import ec.edu.ups.tipi.respaldos.ManifiestoRespaldo;
import ec.edu.ups.tipi.respaldos.RespaldoService;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.usuarios.UsuarioRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ActiveProfiles("test")
@SpringBootTest
class RestauracionBaseDePruebasTest {

    private static final String SHA = "cd".repeat(32);
    private static final String HUELLA = "0123456789abcdef";

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private RespaldoService service;

    @Autowired
    private UsuarioRepository usuarios;

    @Value("${spring.datasource.url}")
    private String url;

    @Value("${spring.datasource.username}")
    private String usuario;

    @Value("${spring.datasource.password}")
    private String contrasena;

    @Test
    void laBaseDePruebasTieneTablasYSeRechazaConCodigoTresSoloLeyendo() {
        ConexionBase conexion = ConexionBase.desdeUrlJdbc(url);
        assertThat(conexion.base()).endsWith("_test");
        BaseDestinoJdbc base = new BaseDestinoJdbc(conexion, usuario, contrasena);
        long auditoriaAntes = jdbc.queryForObject("select count(*) from auditoria", Long.class);

        assertThatThrownBy(() -> DestinoRestauracion.comprobarBase(base, conexion.base(), contrasena))
                .isInstanceOfSatisfying(FalloRestauracion.class,
                        e -> assertThat(e.codigo()).isEqualTo(RestauradorRespaldo.DESTINO_RECHAZADO))
                .hasMessageContaining("no está vacía")
                .hasMessageContaining("tabla public.");
        assertThat(jdbc.queryForObject("select count(*) from auditoria", Long.class)).isEqualTo(auditoriaAntes);
    }

    @Test
    void laConexionJdbcLeeVersionFlywayRutasYConteosDeLaBaseDePruebas() throws Exception {
        BaseDestinoJdbc base = new BaseDestinoJdbc(ConexionBase.desdeUrlJdbc(url), usuario, contrasena);

        assertThat(base.versionMayorServidor()).isGreaterThanOrEqualTo(15);
        assertThat(base.ultimaVersionFlyway()).isEqualTo(jdbc.queryForObject(
                "select version from flyway_schema_history where success and version is not null "
                        + "order by installed_rank desc limit 1", String.class));
        assertThat(base.rutasRegistradas()).allSatisfy(ruta -> assertThat(ruta.tabla())
                .isIn("certificados", "evidencias", "autorizaciones_estudiante", "institucion_documentos_adhesion"));
        Map<String, Long> conteos = base.conteos(ComprobacionRestauracion.TABLAS_PRINCIPALES);
        assertThat(conteos).containsOnlyKeys(ComprobacionRestauracion.TABLAS_PRINCIPALES);
        assertThat(conteos.values()).doesNotContainNull();
    }

    @Test
    @Transactional
    void lasRutasIncluyenLosDocumentosDeAdhesionVigentesYNoLosRetirados() throws Exception {
        long vigente = documentoDeAdhesion("adhesiones/2027-01/vigente.pdf", SHA);
        long retirado = documentoDeAdhesion("adhesiones/2027-01/retirado.pdf", "ef".repeat(32));
        jdbc.update("update institucion_documentos_adhesion set motivo_retiro = 'Equivocado', retirado_por = 1, "
                + "fecha_retiro = now(), archivo_ruta = null where id = ?", retirado);

        List<RutaRegistrada> rutas = BaseDestinoJdbc.rutasRegistradas(DataSourceUtils.getConnection(dataSource))
                .stream().filter(ruta -> ruta.tabla().equals("institucion_documentos_adhesion")).toList();

        assertThat(rutas).contains(new RutaRegistrada("institucion_documentos_adhesion", vigente,
                "adhesiones/2027-01/vigente.pdf", SHA));
        assertThat(rutas).noneMatch(ruta -> ruta.id() == retirado);
    }

    @Test
    @Transactional
    void unaBaseRestauradaDeV28NoTieneLosDocumentosDeAdhesionYSusRutasSeLeenIgual() throws Exception {
        documentoDeAdhesion("adhesiones/2027-01/vigente.pdf", SHA);
        Connection conexion = DataSourceUtils.getConnection(dataSource);
        List<RutaRegistrada> otras = BaseDestinoJdbc.rutasRegistradas(conexion).stream()
                .filter(ruta -> !ruta.tabla().equals("institucion_documentos_adhesion")).toList();

        jdbc.execute("drop table institucion_documentos_adhesion");

        assertThat(BaseDestinoJdbc.rutasRegistradas(conexion)).isEqualTo(otras);
    }

    @Test
    @Transactional
    void v23PermiteRegistrarLaVerificacionDeUnaFilaCompletada() {
        long id = insertar("COMPLETADO");

        int filas = jdbc.update("update respaldos set verificado_en = now(), verificacion = 'CORRECTA' where id = ?", id);
        jdbc.update("update respaldos set verificado_en = now() + interval '1 minute', verificacion = 'FALLIDA', "
                + "verificacion_mensaje = 'El segmento 3 no supera la verificación' where id = ?", id);

        assertThat(filas).isEqualTo(1);
        assertThat(jdbc.queryForObject("select verificacion from respaldos where id = ?", String.class, id))
                .isEqualTo("FALLIDA");
    }

    @Test
    @Transactional
    void v22SigueImpidiendoCambiarElTamanoDeUnaFilaTerminada() {
        long id = insertar("COMPLETADO");

        assertThatThrownBy(() -> jdbc.update("update respaldos set tamano_bytes = tamano_bytes + 1, "
                + "verificado_en = now(), verificacion = 'CORRECTA' where id = ?", id))
                .hasMessageContaining("Los datos de un respaldo terminado no se modifican");
    }

    @Test
    @Transactional
    void v22SigueImpidiendoCambiarElSha256DeUnaFilaTerminada() {
        long id = insertar("COMPLETADO");

        assertThatThrownBy(() -> jdbc.update("update respaldos set sha256 = ? where id = ?", "ef".repeat(32), id))
                .hasMessageContaining("Los datos de un respaldo terminado no se modifican");
    }

    @Test
    @Transactional
    void v23ExigeMensajeSoloCuandoLaVerificacionFalla() {
        long id = insertar("COMPLETADO");

        assertThatThrownBy(() -> jdbc.update("update respaldos set verificado_en = now(), verificacion = 'CORRECTA', "
                + "verificacion_mensaje = 'no corresponde' where id = ?", id))
                .hasMessageContaining("ck_respaldos_verificacion_coherente");
    }

    @Test
    @Transactional
    void v23NoRegistraVerificacionesEnUnaFilaFallida() {
        long id = insertar("FALLIDO");

        assertThatThrownBy(() -> jdbc.update("update respaldos set verificado_en = now(), verificacion = 'CORRECTA' "
                + "where id = ?", id))
                .hasMessageContaining("La verificación solo se registra en un respaldo COMPLETADO");
    }

    @Test
    @Transactional
    void elCierreDeLaHerramientaPasaLaFilaEnCursoACompletadoYRegistraLaAuditoria() throws Exception {
        long id = insertar("EN_CURSO");
        String nombre = jdbc.queryForObject("select nombre_archivo from respaldos where id = ?", String.class, id);
        ManifiestoRespaldo manifiesto = new ManifiestoRespaldo(1, "1999-01-01T00:00:00-05:00",
                "1999-01-01T00:00:01-05:00", "America/Guayaquil", "prueba", "23", "pg_dump (PostgreSQL) 16.4",
                "16.4", 4, new EntradaManifiesto("base.dump", 10, SHA), List.of());
        CierreRespaldoRestaurado cierre = CierreRespaldoRestaurado.preparar(nombre, manifiesto, 4096L, SHA);
        Connection conexion = DataSourceUtils.getConnection(dataSource);

        CierreRespaldoRestaurado.Resultado resultado = cierre.aplicar(conexion, "archivo=" + nombre);

        assertThat(resultado).isEqualTo(new CierreRespaldoRestaurado.Resultado(id, "EN_CURSO", true));
        Map<String, Object> fila = jdbc.queryForMap("select estado, tamano_bytes, sha256, version_esquema, "
                + "cantidad_archivos, fin >= inicio as fin_valido from respaldos where id = ?", id);
        assertThat(fila).containsEntry("estado", "COMPLETADO").containsEntry("tamano_bytes", 4096L)
                .containsEntry("sha256", SHA).containsEntry("version_esquema", "23")
                .containsEntry("cantidad_archivos", 4).containsEntry("fin_valido", true);
        Map<String, Object> auditoria = jdbc.queryForMap("select usuario_id, identificador, accion, entidad, detalle "
                + "from auditoria where entidad = 'RESPALDO' and entidad_id = ? order by id desc limit 1", id);
        assertThat(auditoria).containsEntry("usuario_id", null).containsEntry("identificador", "restauracion")
                .containsEntry("accion", "RESPALDO_RESTAURADO").containsEntry("detalle", "archivo=" + nombre);
    }

    @Test
    @Transactional
    void verificarUnRespaldoInexistenteRespondeNoEncontrado() {
        assertThatThrownBy(() -> service.solicitarVerificacion(-1L, admin()))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    @Transactional
    void verificarUnRespaldoFallidoOEliminadoRespondeConflicto() {
        long fallido = insertar("FALLIDO");
        long completado = insertar("COMPLETADO");
        jdbc.update("update respaldos set estado = 'ELIMINADO' where id = ?", completado);

        assertThatThrownBy(() -> service.solicitarVerificacion(fallido, admin()))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT))
                .hasMessageContaining("FALLIDO");
        assertThatThrownBy(() -> service.solicitarVerificacion(completado, admin()))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT))
                .hasMessageContaining("ELIMINADO");
    }

    @Test
    @Transactional
    void verificarUnRespaldoCompletadoSinArchivoRespondeConflicto() {
        long id = insertar("COMPLETADO");

        assertThatThrownBy(() -> service.solicitarVerificacion(id, admin()))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT))
                .hasMessageContaining("no está en el directorio de respaldos");
    }

    private UsuarioPrincipal admin() {
        return new UsuarioPrincipal(usuarios.buscarPorIdentificador("admin").orElseThrow());
    }

    private long documentoDeAdhesion(String ruta, String huella) {
        Long institucion = jdbc.queryForObject("""
                insert into instituciones (codigo_amie, nombre, provincia, canton)
                values (?, 'Institución ficticia', 'Guayas', 'Guayaquil') returning id
                """, Long.class, "09F" + ThreadLocalRandom.current().nextInt(10_000, 100_000));
        return jdbc.queryForObject("""
                insert into institucion_documentos_adhesion (institucion_id, tipo, referencia, fecha_documento,
                    archivo_ruta, archivo_nombre, archivo_tipo, archivo_tamano, archivo_hash, registrado_por)
                values (?, 'CONVENIO', 'Convenio ficticio', current_date - 1, ?, 'convenio.pdf', 'application/pdf',
                    10, ?, 1)
                returning id
                """, Long.class, institucion, ruta, huella);
    }

    private long insertar(String estado) {
        ThreadLocalRandom azar = ThreadLocalRandom.current();
        String nombre = String.format("tipi-respaldo-1999%02d%02d-%02d%02d%02d.tipibak", azar.nextInt(1, 13),
                azar.nextInt(1, 29), azar.nextInt(0, 24), azar.nextInt(0, 60), azar.nextInt(0, 60));
        boolean enCurso = "EN_CURSO".equals(estado);
        boolean fallido = "FALLIDO".equals(estado);
        return jdbc.queryForObject("""
                insert into respaldos (nombre_archivo, origen, estado, inicio, fin, tamano_bytes, sha256,
                                       version_esquema, cantidad_archivos, huella_clave, mensaje_error)
                values (?, 'PROGRAMADO', ?, now() - interval '1 hour', ?, ?, ?, ?, ?, ?, ?)
                returning id
                """, Long.class, nombre, estado,
                enCurso ? null : java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(1800)),
                enCurso || fallido ? null : 2048L,
                enCurso || fallido ? null : SHA,
                enCurso || fallido ? null : "23",
                enCurso || fallido ? null : 3,
                HUELLA,
                fallido ? "Fallo de prueba" : null);
    }
}
