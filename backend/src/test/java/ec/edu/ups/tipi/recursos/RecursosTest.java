package ec.edu.ups.tipi.recursos;

import ec.edu.ups.tipi.apoyo.ClienteApi;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.DatosDePrueba.Cuenta;
import ec.edu.ups.tipi.apoyo.Respuesta;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RecursosTest {

    private static final String RECURSOS = "/api/recursos";
    private static final String ASIGNACIONES = "/api/asignaciones-recursos";
    private static final String NOVEDAD = "Se rompió la rueda derecha";
    private static final String SIN_PERMISO_INSTITUCION = "No tiene permisos sobre esta institución.";
    private static final String SIN_PERMISO_CLUB = "No tiene permisos sobre este club.";
    private static final String CLUB_DE_OTRA = "El club no pertenece a la institución indicada.";
    private static final Set<String> CAMPOS_DE_ASIGNACION = Set.of("id", "recursoId", "recursoCodigo",
            "recursoNombre", "recursoTipo", "recursoEstado", "institucionId", "institucionNombre", "clubId",
            "clubNombre", "clubEstado", "cantidad", "fechaEntrega", "fechaDevolucion", "novedadDevolucion");

    @LocalServerPort
    private int puerto;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder codificador;

    @Value("${tipi.storage.directorio}")
    private String directorio;

    private DatosDePrueba datos;
    private ClienteApi api;
    private Long institucion;
    private Long otra;
    private Long club;
    private Long clubDeOtroDocente;
    private Long clubAjeno;
    private Cuenta cuentaAdmin;
    private String admin;
    private Cuenta cuentaResponsable;
    private Cuenta cuentaDocente;
    private String tokenResponsable;
    private String tokenDocente;
    private Map<String, String> supervision;

    @BeforeAll
    void prepararCuentasGlobales() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
        cuentaAdmin = datos.usuario("ADMIN", null);
        admin = token(cuentaAdmin);
        supervision = Map.of("COORDINADOR", token(datos.usuario("COORDINADOR", null)),
                "CONSULTA", token(datos.usuario("CONSULTA", null)));
    }

    @BeforeEach
    void preparar() {
        institucion = datos.institucion();
        otra = datos.institucion();
        Integer periodo = datos.periodo();
        cuentaResponsable = datos.usuario("RESP_INSTITUCIONAL", institucion);
        cuentaDocente = datos.usuario("DOCENTE", institucion);
        tokenResponsable = null;
        tokenDocente = null;
        club = datos.club(institucion, periodo, datos.docente(institucion, cuentaDocente.id()), 20);
        clubDeOtroDocente = datos.club(institucion, periodo, datos.docente(institucion, null), 20);
        clubAjeno = datos.club(otra, periodo, datos.docente(otra, null), 20);
    }

    @Test
    @DisplayName("GP-RF-30: el Administrador registra un recurso operativo con su código en mayúsculas")
    void elAdministradorRegistraUnRecurso() throws Exception {
        String codigo = codigo();
        HttpResponse<String> respuesta = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + puerto + RECURSOS))
                .header("Content-Type", "application/json").header("Authorization", "Bearer " + admin)
                .POST(HttpRequest.BodyPublishers.ofString(ClienteApi.json(recurso("codigo",
                        "  " + codigo.toLowerCase(Locale.ROOT) + " ", "nombre", " Kit   de robots ", "descripcion", " "))))
                .build(), HttpResponse.BodyHandlers.ofString());

        assertThat(respuesta.statusCode()).as(respuesta.body()).isEqualTo(201);
        JsonNode creado = ClienteApi.leer(respuesta.body());
        long id = creado.get("id").asLong();
        assertThat(respuesta.headers().firstValue("Location").orElseThrow()).endsWith(RECURSOS + "/" + id);
        assertThat(creado.get("codigo").asString()).isEqualTo(codigo);
        assertThat(creado.get("nombre").asString()).isEqualTo("Kit de robots");
        assertThat(creado.get("descripcion").isNull()).isTrue();
        assertThat(creado.get("estado").asString()).isEqualTo("OPERATIVO");
        assertThat(creado.get("novedad").isNull()).isTrue();
        verificarCantidades(id, 10, 0, 10, 0);
        assertThat(jdbc.queryForObject("select registrado_por from recursos where id = ?", Long.class, id))
                .isEqualTo(cuentaAdmin.id());
        assertThat(auditoria("RECURSO_CREADO", "RECURSO", id)).containsExactly(
                "codigo=" + codigo + ", tipo=KIT_ROBOTICA, nombre=Kit de robots, cantidadTotal=10");
    }

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource(textBlock = """
            codigo,        '',     El código es obligatorio
            codigo,        *31,    Máximo 30 caracteres
            tipo,          ,       El tipo es obligatorio
            nombre,        ' ',    El nombre es obligatorio
            nombre,        *151,   Máximo 150 caracteres
            descripcion,   *256,   Máximo 255 caracteres
            cantidadTotal, ,       La cantidad total es obligatoria
            cantidadTotal, 0,      La cantidad total debe ser al menos 1
            cantidadTotal, 10000,  La cantidad total no puede superar 9999
            ubicacion,     ' ',    La ubicación es obligatoria
            ubicacion,     *151,   Máximo 150 caracteres
            """)
    void unDatoInvalidoSeRechazaConSuMensaje(String campo, String valor, String mensaje) {
        Object enviado = valor != null && valor.startsWith("*") ? "A".repeat(Integer.parseInt(valor.substring(1)))
                : valor;
        long id = registrar(5);
        for (Respuesta respuesta : List.of(api.post(RECURSOS, admin, recurso(campo, enviado)),
                api.put(RECURSOS + "/" + id, admin, recurso(campo, enviado)))) {
            assertThat(respuesta.estado()).as(respuesta.texto()).isEqualTo(400);
            assertThat(respuesta.json().get("errores").get(campo).asString()).isEqualTo(mensaje);
        }
    }

    @Test
    void seAdmitenLosCincoTiposYNingunOtro() {
        for (TipoRecurso tipo : TipoRecurso.values()) {
            assertThat(api.post(RECURSOS, admin, recurso("tipo", tipo.name())).estado()).as(tipo.name()).isEqualTo(201);
        }
        assertThat(api.post(RECURSOS, admin, recurso("tipo", "DRON")).estado()).isEqualTo(400);
    }

    @Test
    void elCodigoEsUnicoSinDistinguirMayusculas() {
        String codigo = codigo();
        long id = crear(recurso("codigo", codigo));
        long segundo = registrar(3);

        comprobar(api.post(RECURSOS, admin, recurso("codigo", codigo.toLowerCase(Locale.ROOT))), 409,
                "Ya existe un recurso con ese código.");
        comprobar(api.put(RECURSOS + "/" + segundo, admin, recurso("codigo", codigo.toLowerCase(Locale.ROOT))), 409,
                "Ya existe un recurso con ese código.");
        assertThat(api.put(RECURSOS + "/" + id, admin, recurso("codigo", codigo)).estado()).isEqualTo(200);
    }

    @Test
    void laEdicionConservaElEstadoYNoBajaDeLoAsignado() {
        long id = registrar(10);
        String codigo = codigo();
        asignar(id, institucion, null, 4);

        comprobar(api.put(RECURSOS + "/" + id, admin, recurso("cantidadTotal", 3)), 409,
                "La cantidad total no puede ser menor que las unidades asignadas (4).");
        Respuesta editado = api.put(RECURSOS + "/" + id, admin, recurso("codigo", codigo, "tipo", "SENSOR",
                "nombre", "Sensor de luz", "cantidadTotal", 4, "ubicacion", "Aula 2"));
        assertThat(editado.estado()).as(editado.texto()).isEqualTo(200);
        assertThat(editado.json().get("nombre").asString()).isEqualTo("Sensor de luz");
        assertThat(editado.json().get("estado").asString()).isEqualTo("OPERATIVO");
        verificarCantidades(id, 4, 4, 0, 0);
        assertThat(auditoria("RECURSO_ACTUALIZADO", "RECURSO", id)).singleElement().asString()
                .contains("codigo: '").contains("-> '" + codigo + "'").contains("tipo: 'KIT_ROBOTICA' -> 'SENSOR'")
                .contains("cantidadTotal: '10' -> '4'").contains("ubicacion: 'Bodega central' -> 'Aula 2'");
        comprobar(api.put(RECURSOS + "/0", admin, recurso()), 404, "Recurso no encontrado.");
    }

    @Test
    void salirDeOperativoExigeNovedadYAlVolverLaReemplaza() {
        long id = registrar(10);

        for (String estado : List.of("EN_MANTENIMIENTO", "DE_BAJA")) {
            for (String novedad : new String[] {null, "  "}) {
                comprobar(estado(id, estado, novedad), 400,
                        "Debe indicar la novedad al pasar el recurso a mantenimiento o darlo de baja.");
            }
        }
        comprobar(estado(id, "OPERATIVO", null), 409, "El recurso ya se encuentra en el estado indicado.");
        for (String[] paso : new String[][] {{"EN_MANTENIMIENTO", NOVEDAD}, {"DE_BAJA", "Sin arreglo"},
                {"EN_MANTENIMIENTO", "Llegó el repuesto"}, {"OPERATIVO", "Rueda nueva"}, {"DE_BAJA", "Sin arreglo"},
                {"OPERATIVO", null}}) {
            Respuesta respuesta = estado(id, paso[0], paso[1]);
            assertThat(respuesta.estado()).as(respuesta.texto()).isEqualTo(200);
            assertThat(respuesta.json().get("estado").asString()).isEqualTo(paso[0]);
            assertThat(respuesta.json().get("novedad").isNull() ? null : respuesta.json().get("novedad").asString())
                    .isEqualTo(paso[1]);
            boolean operativo = paso[0].equals("OPERATIVO");
            verificarCantidades(id, 10, 0, operativo ? 10 : 0, operativo ? 0 : 10);
        }
        assertThat(estado(id, "DE_BAJA", "x".repeat(256)).estado()).isEqualTo(400);
        assertThat(estado(id, "PERDIDO", NOVEDAD).estado()).isEqualTo(400);
        List<String> cambios = auditoria("RECURSO_ESTADO_CAMBIADO", "RECURSO", id);
        assertThat(cambios).hasSize(6).noneMatch(d -> d.contains("rueda") || d.contains("arreglo"));
        assertThat(cambios.get(0)).endsWith("estado: 'OPERATIVO' -> 'EN_MANTENIMIENTO', novedad registrada");
        assertThat(cambios.get(5)).endsWith("estado: 'DE_BAJA' -> 'OPERATIVO'");
    }

    @Test
    void conAsignacionesVigentesNoSeDaDeBajaYEnMantenimientoSeConservan() {
        long id = registrar(10);
        long primera = asignar(id, institucion, null, 4);
        comprobar(estado(id, "DE_BAJA", NOVEDAD), 409,
                "El recurso tiene 1 asignación vigente; registre la devolución antes de darlo de baja.");
        long segunda = asignar(id, institucion, club, 1);
        comprobar(estado(id, "DE_BAJA", NOVEDAD), 409,
                "El recurso tiene 2 asignaciones vigentes; registre la devolución antes de darlo de baja.");

        assertThat(estado(id, "EN_MANTENIMIENTO", NOVEDAD).estado()).isEqualTo(200);
        verificarCantidades(id, 10, 5, 0, 5);
        comprobar(pedirAsignacion(id, institucion, null, 1, null), 409,
                "Solo se asignan recursos en estado operativo.");
        assertThat(devolver(primera, Map.of()).estado()).isEqualTo(200);
        assertThat(devolver(segunda, Map.of()).estado()).isEqualTo(200);
        assertThat(estado(id, "DE_BAJA", NOVEDAD).estado()).isEqualTo(200);
        verificarCantidades(id, 10, 0, 0, 10);
    }

    @Test
    @DisplayName("GP-RF-30: asigna unidades a una institución y a un club sin pasar de lo disponible")
    void asignaSinPasarDeLoDisponible() {
        long id = registrar(5);

        Respuesta aInstitucion = pedirAsignacion(id, institucion, null, 1, null);
        assertThat(aInstitucion.estado()).as(aInstitucion.texto()).isEqualTo(201);
        assertThat(aInstitucion.json().get("clubId").isNull()).isTrue();
        assertThat(aInstitucion.json().get("fechaEntrega").asString()).isEqualTo(hoy().toString());
        Respuesta aClub = pedirAsignacion(id, institucion, club, 3, hoy().minusDays(2));
        assertThat(aClub.estado()).as(aClub.texto()).isEqualTo(201);
        assertThat(aClub.json().get("clubEstado").asString()).isEqualTo("ACTIVO");
        assertThat(aClub.json().get("fechaEntrega").asString()).isEqualTo(hoy().minusDays(2).toString());
        verificarCantidades(id, 5, 4, 1, 0);

        comprobar(pedirAsignacion(id, institucion, club, 2, null), 409,
                "La cantidad supera las unidades disponibles de este recurso: queda 1.");
        asignar(id, institucion, club, 1);
        comprobar(pedirAsignacion(id, institucion, club, 1, null), 409,
                "No quedan unidades disponibles de este recurso.");
        long otro = registrar(5);
        asignar(otro, institucion, null, 2);
        comprobar(pedirAsignacion(otro, institucion, null, Integer.MAX_VALUE, null), 409,
                "La cantidad supera las unidades disponibles de este recurso: quedan 3.");

        long asignacion = aClub.json().get("id").asLong();
        assertThat(auditoria("RECURSO_ASIGNADO", "ASIGNACION_RECURSO", asignacion)).containsExactly(
                "recurso=" + aClub.json().get("recursoCodigo").asString() + ", institucionId=" + institucion
                        + ", clubId=" + club + ", cantidad=3, fechaEntrega=" + hoy().minusDays(2));
        assertThat(jdbc.queryForObject("select registrado_por from asignaciones_recursos where id = ?", Long.class,
                asignacion)).isEqualTo(cuentaAdmin.id());
    }

    @Test
    void unaAsignacionInvalidaSeRechazaConSuMensaje() {
        long id = registrar(5);

        comprobar(pedirAsignacion(id, institucion, club, 1, hoy().plusDays(1)), 400,
                "La fecha de entrega no puede ser futura.");
        comprobar(pedirAsignacion(0, institucion, null, 1, null), 400, "El recurso indicado no existe.");
        comprobar(pedirAsignacion(id, 0L, null, 1, null), 400, "La institución indicada no existe.");
        comprobar(pedirAsignacion(id, institucion, 0L, 1, null), 400, "El club indicado no existe.");
        comprobar(pedirAsignacion(id, institucion, clubAjeno, 1, null), 400, CLUB_DE_OTRA);
        for (Map.Entry<String, String> faltante : Map.of("recursoId", "El recurso es obligatorio", "institucionId",
                "La institución es obligatoria", "cantidad", "La cantidad es obligatoria").entrySet()) {
            Map<String, Object> cuerpo = new HashMap<>(Map.of("recursoId", id, "institucionId", institucion,
                    "cantidad", 1));
            cuerpo.remove(faltante.getKey());
            Respuesta respuesta = api.post(ASIGNACIONES, admin, cuerpo);
            assertThat(respuesta.estado()).isEqualTo(400);
            assertThat(respuesta.json().get("errores").get(faltante.getKey()).asString())
                    .isEqualTo(faltante.getValue());
        }
        Respuesta cero = pedirAsignacion(id, institucion, null, 0, null);
        assertThat(cero.estado()).isEqualTo(400);
        assertThat(cero.json().get("errores").get("cantidad").asString()).isEqualTo("La cantidad debe ser al menos 1");

        cerrar(club);
        comprobar(pedirAsignacion(id, institucion, club, 1, null), 409, "No se asignan recursos a un club cerrado.");
        for (String estado : List.of("PENDIENTE", "SUSPENDIDA", "RETIRADA")) {
            adhesion(institucion, estado);
            comprobar(pedirAsignacion(id, institucion, null, 1, null), 409,
                    "Solo se asignan recursos a instituciones adheridas.");
        }
        verificarCantidades(id, 5, 0, 5, 0);
    }

    @Test
    @DisplayName("GP-RF-30: la devolución libera todas las unidades y se registra una sola vez")
    void laDevolucionLiberaLasUnidades() {
        long id = registrar(5);
        long conNovedad = asignar(id, institucion, club, 3, hoy().minusDays(5));
        long sinNovedad = asignar(id, institucion, null, 2);

        comprobar(devolver(conNovedad, Map.of("fechaDevolucion", hoy().plusDays(1).toString())), 400,
                "La fecha de devolución no puede ser futura.");
        comprobar(devolver(conNovedad, Map.of("fechaDevolucion", hoy().minusDays(6).toString())), 400,
                "La fecha de devolución no puede ser anterior a la fecha de entrega.");
        assertThat(devolver(conNovedad, Map.of("novedad", "x".repeat(256))).estado()).isEqualTo(400);
        comprobar(devolver(0, Map.of()), 404, "Asignación no encontrada.");

        Respuesta devuelta = devolver(conNovedad, Map.of("fechaDevolucion", hoy().minusDays(5).toString(),
                "novedad", " " + NOVEDAD + " "));
        assertThat(devuelta.estado()).as(devuelta.texto()).isEqualTo(200);
        assertThat(devuelta.json().get("fechaDevolucion").asString()).isEqualTo(hoy().minusDays(5).toString());
        assertThat(devuelta.json().get("novedadDevolucion").asString()).isEqualTo(NOVEDAD);
        assertThat(devuelta.json().get("clubId").asLong()).isEqualTo(club);
        verificarCantidades(id, 5, 2, 3, 0);
        comprobar(devolver(conNovedad, Map.of()), 409, "La devolución de esta asignación ya fue registrada.");

        Respuesta porDefecto = devolver(sinNovedad, Map.of("novedad", " "));
        assertThat(porDefecto.json().get("fechaDevolucion").asString()).isEqualTo(hoy().toString());
        assertThat(porDefecto.json().get("novedadDevolucion").isNull()).isTrue();
        verificarCantidades(id, 5, 0, 5, 0);
        assertThat(auditoria("RECURSO_DEVUELTO", "ASIGNACION_RECURSO", conNovedad)).singleElement().asString()
                .endsWith("cantidad=3, fechaDevolucion=" + hoy().minusDays(5) + ", novedad registrada");
        assertThat(auditoria("RECURSO_DEVUELTO", "ASIGNACION_RECURSO", sinNovedad)).singleElement().asString()
                .endsWith("cantidad=2, fechaDevolucion=" + hoy());
        assertThat(jdbc.queryForObject("select devolucion_registrada_por from asignaciones_recursos where id = ?",
                Long.class, conNovedad)).isEqualTo(cuentaAdmin.id());
    }

    @Test
    void siElClubCierraOLaInstitucionDejaDeEstarAdheridaLaAsignacionSigueVigente() {
        long id = registrar(5);
        long asignacion = asignar(id, institucion, club, 3);
        cerrar(club);
        adhesion(institucion, "RETIRADA");

        for (String token : List.of(admin, responsable(), docente())) {
            JsonNode fila = unica(token, "?recursoId=" + id + "&vigentes=true");
            assertThat(fila.get("id").asLong()).isEqualTo(asignacion);
            assertThat(fila.get("clubEstado").asString()).isEqualTo("CERRADO");
        }
        verificarCantidades(id, 5, 3, 2, 0);
        assertThat(devolver(asignacion, Map.of()).estado()).isEqualTo(200);
    }

    @Test
    void soloElAdministradorRegistraEditaCambiaAsignaYDevuelve() {
        long id = registrar(5);
        long asignacion = asignar(id, institucion, club, 1);
        long antes = filasDeRecursos();

        Map<String, String> otros = new LinkedHashMap<>(supervision);
        otros.put("RESP_INSTITUCIONAL", responsable());
        otros.put("DOCENTE", docente());
        otros.forEach((rol, token) -> {
            List<Respuesta> respuestas = List.of(api.post(RECURSOS, token, recurso()),
                    api.put(RECURSOS + "/" + id, token, recurso()),
                    api.patch(RECURSOS + "/" + id + "/estado", token, Map.of("estado", "DE_BAJA", "novedad", NOVEDAD)),
                    api.post(ASIGNACIONES, token, Map.of("recursoId", id, "institucionId", institucion,
                            "clubId", club, "cantidad", 1)),
                    api.patch(ASIGNACIONES + "/" + asignacion + "/devolucion", token, Map.of()));
            assertThat(respuestas).as(rol).allMatch(r -> r.estado() == 403);
        });
        assertThat(filasDeRecursos()).isEqualTo(antes);
        verificarCantidades(id, 5, 1, 4, 0);
    }

    @Test
    void elInventarioCompletoSoloLoLeenLosRolesGlobales() {
        long id = registrar(5);

        supervision.forEach((rol, token) -> {
            assertThat(api.get(RECURSOS + "/" + id, token).json().get("ubicacion").asString()).as(rol)
                    .isEqualTo("Bodega central");
            assertThat(api.get(RECURSOS, token).estado()).as(rol).isEqualTo(200);
        });
        for (String token : List.of(responsable(), docente())) {
            assertThat(api.get(RECURSOS, token).estado()).isEqualTo(403);
            assertThat(api.get(RECURSOS + "/" + id, token).estado()).isEqualTo(403);
        }
        assertThat(api.get(RECURSOS, null).estado()).isEqualTo(401);
        assertThat(api.get(ASIGNACIONES, null).estado()).isEqualTo(401);
        comprobar(api.get(RECURSOS + "/0", admin), 404, "Recurso no encontrado.");
    }

    @Test
    void elInventarioSeFiltraPorTextoTipoYEstadoYSeOrdenaPorCodigo() {
        String marca = codigo();
        crear(recurso("codigo", marca + "-B", "tipo", "ROBOT"));
        long enMantenimiento = crear(recurso("codigo", marca + "-A", "tipo", "SENSOR"));
        crear(recurso("nombre", "Tableta " + marca, "tipo", "OTRO"));
        estado(enMantenimiento, "EN_MANTENIMIENTO", NOVEDAD);
        String q = RECURSOS + "?q=" + marca.toLowerCase(Locale.ROOT);

        assertThat(api.get(q, admin).json().get("totalElementos").asLong()).isEqualTo(3);
        assertThat(codigos(api.get(q + "-", admin), "codigo")).containsExactly(marca + "-A", marca + "-B");
        assertThat(codigos(api.get(q + "&tipo=ROBOT", admin), "codigo")).containsExactly(marca + "-B");
        assertThat(codigos(api.get(q + "&estado=EN_MANTENIMIENTO", admin), "codigo")).containsExactly(marca + "-A");
        JsonNode pagina = api.get(q + "-&tamano=1&pagina=1", admin).json();
        assertThat(pagina.get("totalPaginas").asInt()).isEqualTo(2);
        assertThat(pagina.get("contenido").get(0).get("codigo").asString()).isEqualTo(marca + "-B");
        assertThat(api.get(RECURSOS + "?estado=PERDIDO", admin).estado()).isEqualTo(400);
    }

    @Test
    @DisplayName("GP-RF-30: cada rol lee solo las asignaciones de su alcance")
    void cadaRolLeeLasAsignacionesDeSuAlcance() {
        long id = registrar(20);
        long deLaInstitucion = asignar(id, institucion, null, 1);
        long delClub = asignar(id, institucion, club, 2);
        long deOtroDocente = asignar(id, institucion, clubDeOtroDocente, 3);
        long ajena = asignar(id, otra, clubAjeno, 4);
        devolver(deOtroDocente, Map.of("novedad", NOVEDAD));
        String filtro = "?tamano=100&recursoId=" + id;

        for (String token : List.of(admin, supervision.get("COORDINADOR"), supervision.get("CONSULTA"))) {
            assertThat(ids(token, filtro)).containsExactly(ajena, deOtroDocente, delClub, deLaInstitucion);
            assertThat(ids(token, filtro + "&institucionId=" + otra)).containsExactly(ajena);
            assertThat(ids(token, filtro + "&clubId=" + clubAjeno)).containsExactly(ajena);
        }
        assertThat(ids(responsable(), filtro)).containsExactly(deOtroDocente, delClub, deLaInstitucion);
        assertThat(ids(responsable(), filtro + "&clubId=" + clubDeOtroDocente)).containsExactly(deOtroDocente);
        assertThat(ids(docente(), filtro)).containsExactly(delClub);
        assertThat(ids(docente(), filtro + "&institucionId=" + institucion)).containsExactly(delClub);
        assertThat(ids(docente(), filtro + "&institucionId=" + institucion + "&clubId=" + club)).containsExactly(delClub);

        assertThat(ids(admin, filtro + "&vigentes=true")).containsExactly(ajena, delClub, deLaInstitucion);
        assertThat(ids(admin, filtro + "&vigentes=false")).containsExactly(deOtroDocente);
        assertThat(ids(admin, filtro + "&tipo=KIT_ROBOTICA")).hasSize(4);
        assertThat(ids(admin, filtro + "&tipo=ROBOT")).isEmpty();
    }

    @Test
    void pedirOtraInstitucionUOtroClubRespondeProhibidoTambienAlDocente() {
        long id = registrar(20);
        asignar(id, otra, clubAjeno, 4);

        for (String ruta : List.of(ASIGNACIONES + "?pagina=0", "/api/reportes/recursos?formato=XLSX")) {
            for (String token : List.of(responsable(), docente())) {
                comprobar(api.get(ruta + "&institucionId=" + otra, token), 403, SIN_PERMISO_INSTITUCION);
                comprobar(api.get(ruta + "&institucionId=" + otra + "&clubId=" + club, token), 403,
                        SIN_PERMISO_INSTITUCION);
                assertThat(api.get(ruta + "&institucionId=" + institucion + "&clubId=" + clubAjeno, token).estado())
                        .isEqualTo(403);
                comprobar(api.get(ruta + "&clubId=0", token), 404, "Club no encontrado.");
            }
            comprobar(api.get(ruta + "&clubId=" + clubAjeno, responsable()), 403, SIN_PERMISO_INSTITUCION);
            comprobar(api.get(ruta + "&clubId=" + clubAjeno, docente()), 403, SIN_PERMISO_CLUB);
            comprobar(api.get(ruta + "&clubId=" + clubDeOtroDocente, docente()), 403, SIN_PERMISO_CLUB);
            comprobar(api.get(ruta + "&institucionId=" + institucion + "&clubId=" + clubAjeno, admin), 400,
                    CLUB_DE_OTRA);
            comprobar(api.get(ruta, token(datos.usuario("DOCENTE", institucion))), 403,
                    "Su usuario no está vinculado a un registro de docente.");
        }
    }

    @Test
    void laRespuestaDeLasAsignacionesNoLlevaExistenciasUbicacionNiNovedadGeneral() {
        long id = registrar(20);
        long asignacion = asignar(id, institucion, club, 2);
        estado(id, "EN_MANTENIMIENTO", "Novedad general del lote");
        devolver(asignacion, Map.of("novedad", NOVEDAD));

        Map<String, String> todos = new LinkedHashMap<>(supervision);
        todos.put("ADMIN", admin);
        todos.put("RESP_INSTITUCIONAL", responsable());
        todos.put("DOCENTE", docente());
        todos.forEach((rol, token) -> {
            Respuesta respuesta = api.get(ASIGNACIONES + "?recursoId=" + id, token);
            JsonNode fila = respuesta.json().get("contenido").get(0);
            assertThat(fila.propertyNames()).as(rol).containsExactlyInAnyOrderElementsOf(CAMPOS_DE_ASIGNACION);
            assertThat(fila.get("recursoEstado").asString()).isEqualTo("EN_MANTENIMIENTO");
            assertThat(fila.get("novedadDevolucion").asString()).isEqualTo(NOVEDAD);
            assertThat(respuesta.texto()).as(rol).doesNotContain("Novedad general").doesNotContain("Bodega central")
                    .doesNotContain(cuentaAdmin.usuario());
        });
    }

    private long registrar(int cantidad) {
        return crear(recurso("cantidadTotal", cantidad));
    }

    private long crear(Map<String, Object> cuerpo) {
        Respuesta respuesta = api.post(RECURSOS, admin, cuerpo);
        assertThat(respuesta.estado()).as(respuesta.texto()).isEqualTo(201);
        return respuesta.json().get("id").asLong();
    }

    private Respuesta estado(long id, String estado, String novedad) {
        Map<String, Object> cuerpo = new HashMap<>(Map.of("estado", estado));
        cuerpo.put("novedad", novedad);
        return api.patch(RECURSOS + "/" + id + "/estado", admin, cuerpo);
    }

    private long asignar(long recurso, Long institucionId, Long clubId, int cantidad) {
        return asignar(recurso, institucionId, clubId, cantidad, null);
    }

    private long asignar(long recurso, Long institucionId, Long clubId, int cantidad, LocalDate entrega) {
        Respuesta respuesta = pedirAsignacion(recurso, institucionId, clubId, cantidad, entrega);
        assertThat(respuesta.estado()).as(respuesta.texto()).isEqualTo(201);
        return respuesta.json().get("id").asLong();
    }

    private Respuesta pedirAsignacion(long recurso, Long institucionId, Long clubId, int cantidad,
                                      LocalDate entrega) {
        Map<String, Object> cuerpo = new HashMap<>(Map.of("recursoId", recurso, "institucionId", institucionId,
                "cantidad", cantidad));
        cuerpo.put("clubId", clubId);
        cuerpo.put("fechaEntrega", entrega == null ? null : entrega.toString());
        return api.post(ASIGNACIONES, admin, cuerpo);
    }

    private Respuesta devolver(long asignacion, Map<String, Object> cuerpo) {
        return api.patch(ASIGNACIONES + "/" + asignacion + "/devolucion", admin, cuerpo);
    }

    private void verificarCantidades(long id, int total, int asignadas, int disponibles, int noDisponibles) {
        JsonNode recurso = api.get(RECURSOS + "/" + id, admin).json();
        assertThat(List.of(recurso.get("cantidadTotal").asInt(), recurso.get("asignadas").asInt(),
                recurso.get("disponibles").asInt(), recurso.get("noDisponibles").asInt()))
                .containsExactly(total, asignadas, disponibles, noDisponibles);
        assertThat(asignadas + disponibles + noDisponibles).isEqualTo(total);
    }

    private JsonNode unica(String token, String filtro) {
        JsonNode contenido = api.get(ASIGNACIONES + filtro, token).json().get("contenido");
        assertThat(contenido.size()).isEqualTo(1);
        return contenido.get(0);
    }

    private List<Long> ids(String token, String filtro) {
        Respuesta respuesta = api.get(ASIGNACIONES + filtro, token);
        assertThat(respuesta.estado()).as(respuesta.texto()).isEqualTo(200);
        List<Long> ids = new ArrayList<>();
        respuesta.json().get("contenido").forEach(a -> ids.add(a.get("id").asLong()));
        return ids;
    }

    private static List<String> codigos(Respuesta respuesta, String campo) {
        List<String> valores = new ArrayList<>();
        respuesta.json().get("contenido").forEach(r -> valores.add(r.get(campo).asString()));
        return valores;
    }

    private List<String> auditoria(String accion, String entidad, long id) {
        return jdbc.queryForList("""
                select detalle from auditoria where accion = ? and entidad = ? and entidad_id = ? order by id
                """, String.class, accion, entidad, id);
    }

    private long filasDeRecursos() {
        return jdbc.queryForObject("""
                select (select count(*) from recursos) + (select count(*) from asignaciones_recursos)
                """, Long.class);
    }

    private void cerrar(Long id) {
        jdbc.update("""
                with contexto as (select set_config('tipi.motivo_cambio_estado', 'Cierre de prueba', true))
                update clubes set estado = 'CERRADO' from contexto where id = ?
                """, id);
    }

    private void adhesion(Long id, String estado) {
        jdbc.update("update instituciones set estado_adhesion = ? where id = ?", estado, id);
    }

    private String responsable() {
        if (tokenResponsable == null) {
            tokenResponsable = token(cuentaResponsable);
        }
        return tokenResponsable;
    }

    private String docente() {
        if (tokenDocente == null) {
            tokenDocente = token(cuentaDocente);
        }
        return tokenDocente;
    }

    private String token(Cuenta cuenta) {
        return api.token(cuenta.usuario(), DatosDePrueba.CLAVE);
    }

    private static void comprobar(Respuesta respuesta, int estado, String detalle) {
        assertThat(respuesta.estado()).as(respuesta.texto()).isEqualTo(estado);
        assertThat(respuesta.detalle()).isEqualTo(detalle);
    }

    private static LocalDate hoy() {
        return LocalDate.now(ZoneId.of("America/Guayaquil"));
    }

    private static String codigo() {
        return "B40-" + DatosDePrueba.sufijo().toUpperCase(Locale.ROOT);
    }

    private static Map<String, Object> recurso(Object... cambios) {
        Map<String, Object> cuerpo = new HashMap<>(Map.of("codigo", codigo(), "tipo", "KIT_ROBOTICA",
                "nombre", "Kit de robots", "cantidadTotal", 10, "ubicacion", "Bodega central"));
        for (int i = 0; i < cambios.length; i += 2) {
            cuerpo.put((String) cambios[i], cambios[i + 1]);
        }
        return cuerpo;
    }
}
