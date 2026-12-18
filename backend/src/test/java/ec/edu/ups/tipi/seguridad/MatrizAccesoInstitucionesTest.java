package ec.edu.ups.tipi.seguridad;

import ec.edu.ups.tipi.apoyo.ClienteApi;
import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.DatosDePrueba.Cuenta;
import ec.edu.ups.tipi.apoyo.Respuesta;
import ec.edu.ups.tipi.apoyo.ResultadosB7;
import ec.edu.ups.tipi.seguridad.EscenarioMatriz.Modulo;
import ec.edu.ups.tipi.seguridad.TablaMatrizAcceso.Alcance;
import ec.edu.ups.tipi.seguridad.TablaMatrizAcceso.CasoCruzado;
import ec.edu.ups.tipi.seguridad.TablaMatrizAcceso.Operacion;
import ec.edu.ups.tipi.seguridad.TablaMatrizAcceso.Peticion;
import ec.edu.ups.tipi.seguridad.TablaMatrizAcceso.Tipo;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MatrizAccesoInstitucionesTest {

    private static final Set<Integer> DENEGADO = Set.of(403, 404);
    private static final Set<Integer> RECHAZO_CRUZADO = Set.of(400, 403, 404, 409);
    private static final List<List<Object>> FILAS = new ArrayList<>();

    @LocalServerPort
    private int puerto;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder codificador;

    @Value("${tipi.storage.directorio}")
    private String directorio;

    private ClienteApi api;
    private DatosDePrueba datos;
    private EscenarioMatriz escenario;
    private final Map<Columna, String> tokens = new EnumMap<>(Columna.class);

    enum Columna {
        ADMIN("ADMIN", "B", true),
        COORDINADOR("COORDINADOR", "B", false),
        CONSULTA("CONSULTA", "B", false),
        RESP_A("RESP_INSTITUCIONAL", "B", false),
        DOC_A("DOCENTE", "B", false),
        RESP_B("RESP_INSTITUCIONAL", "B", true),
        DOC_A_CLUB_A2("DOCENTE", "A2", false);

        final String rol;
        final String objetivo;
        final boolean controlPositivo;

        Columna(String rol, String objetivo, boolean controlPositivo) {
            this.rol = rol;
            this.objetivo = objetivo;
            this.controlPositivo = controlPositivo;
        }

        boolean global() {
            return this == ADMIN || this == COORDINADOR || this == CONSULTA;
        }
    }

    enum Resultado {
        PASA, INDEBIDO, DISCREPANCIA, NO_EJECUTADO
    }

    @BeforeAll
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        api = new ClienteApi(puerto);
        escenario = EscenarioMatriz.crear(datos);
        EscenarioMatriz.Cuentas cuentas = escenario.cuentas();
        tokens.put(Columna.ADMIN, token(cuentas.admin()));
        tokens.put(Columna.COORDINADOR, token(cuentas.coordinador()));
        tokens.put(Columna.CONSULTA, token(cuentas.consulta()));
        tokens.put(Columna.RESP_A, token(cuentas.responsableA()));
        tokens.put(Columna.DOC_A, token(cuentas.docenteA()));
        tokens.put(Columna.RESP_B, token(cuentas.responsableB()));
        tokens.put(Columna.DOC_A_CLUB_A2, tokens.get(Columna.DOC_A));
    }

    @AfterAll
    static void escribirResultados() {
        List<List<Object>> filas;
        synchronized (FILAS) {
            filas = new ArrayList<>(FILAS);
        }
        ResultadosB7.escribir("matriz-acceso.csv", List.of("operacion", "tipo", "alcance", "rol", "recurso_objetivo",
                "esperado", "obtenido", "detalle", "resultado"), filas);
    }

    Stream<Operacion> operaciones() {
        return TablaMatrizAcceso.OPERACIONES.stream();
    }

    Stream<CasoCruzado> cruzados() {
        return TablaMatrizAcceso.CRUZADOS.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("operaciones")
    void ningunRolAccedeADatosFueraDeSuAlcance(Operacion operacion) {
        List<String> fallos = new ArrayList<>();
        for (Columna columna : Columna.values()) {
            Resultado resultado = evaluar(operacion, columna);
            if (resultado == Resultado.INDEBIDO || resultado == Resultado.DISCREPANCIA) {
                fallos.add(columna + ": " + resultado);
            }
        }
        assertTrue(fallos.isEmpty(), operacion.clave() + " -> " + fallos);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cruzados")
    void unIdDeOtraInstitucionDentroDelCuerpoEsRechazado(CasoCruzado caso) {
        List<String> fallos = new ArrayList<>();
        Columna controlCon = null;
        for (Columna columna : List.of(Columna.RESP_A, Columna.DOC_A)) {
            if (!caso.roles().contains(columna.rol)) {
                continue;
            }
            if (controlCon == null) {
                controlCon = columna;
            }
            Peticion peticion = caso.conIdAjeno().apply(escenario);
            List<Map<String, Object>> antes = instantanea(peticion);
            Respuesta respuesta = enviar(caso.metodo(), peticion, tokens.get(columna));
            boolean cambio = !antes.equals(instantanea(peticion));
            boolean rechazado = RECHAZO_CRUZADO.contains(respuesta.estado()) && !cambio;
            Resultado resultado = rechazado ? Resultado.PASA
                    : respuesta.exitosa() || cambio ? Resultado.INDEBIDO : Resultado.DISCREPANCIA;
            anotar(caso.metodo() + " " + caso.plantilla() + " | " + caso.nombre(), "CUERPO_CRUZADO", "INSTITUCION",
                    columna.name(), "A con id de B", "400/403/404/409 sin cambios", respuesta.estado()
                            + (cambio ? " con cambios" : " sin cambios"), respuesta.detalle(), resultado);
            if (resultado != Resultado.PASA) {
                fallos.add(columna + ": " + respuesta.estado() + " " + respuesta.detalle());
            }
        }
        if (controlCon != null) {
            Peticion control = caso.control().apply(escenario);
            List<Map<String, Object>> antes = instantanea(control);
            Respuesta respuesta = enviar(caso.metodo(), control, tokens.get(controlCon));
            boolean cambio = !antes.equals(instantanea(control));
            Resultado resultado = respuesta.exitosa() && cambio ? Resultado.PASA : Resultado.DISCREPANCIA;
            anotar(caso.metodo() + " " + caso.plantilla() + " | " + caso.nombre(), "CONTROL_CUERPO_PROPIO",
                    "INSTITUCION", controlCon.name(), "A con id de A", "2xx con cambios", respuesta.estado()
                            + (cambio ? " con cambios" : " sin cambios"), respuesta.detalle(), resultado);
            if (resultado != Resultado.PASA) {
                fallos.add("control " + controlCon + ": " + respuesta.estado() + " " + respuesta.detalle());
            }
        }
        assertTrue(fallos.isEmpty(), caso.nombre() + " -> " + fallos);
    }

    @Test
    void elHistorialDeUnEstudianteDeOtroClubSoloMuestraLosClubesDelDocente() {
        Modulo a2 = escenario.a2();
        Respuesta respuesta = api.get("/api/estudiantes/" + a2.estudiante() + "/historial", tokens.get(Columna.DOC_A));
        String vista = respuesta.estado() == 200 ? respuesta.json().get("alcance").asString() : "";
        boolean sinDatosDelClub = !respuesta.texto().contains(a2.marca());
        boolean pasa = respuesta.estado() == 200 && "CLUBES_DEL_DOCENTE".equals(vista) && sinDatosDelClub;
        anotar("GET /api/estudiantes/{id}/historial", "LECTURA_FILTRADA", "CLUB", Columna.DOC_A_CLUB_A2.name(),
                "club A2", "200 con vista CLUBES_DEL_DOCENTE y sin datos del club A2", respuesta.estado() + " " + vista,
                sinDatosDelClub ? "sin datos del club A2" : "muestra datos del club A2",
                pasa ? Resultado.PASA : sinDatosDelClub ? Resultado.DISCREPANCIA : Resultado.INDEBIDO);
        assertTrue(pasa, respuesta.texto());
    }

    @Test
    void laConsultaNoRecibeLosDatosPersonalesReservadosDeLaAuditoria() {
        Modulo b = escenario.b();
        String reservada = b.marcaReservada().toLowerCase();
        List<String> fallos = new ArrayList<>();
        Long loginFallido = jdbc.queryForObject("select id from auditoria where accion = 'LOGIN_FALLIDO' "
                + "and identificador = ?", Long.class, "doc." + reservada + "@correo.ec");
        Long docenteActualizado = jdbc.queryForObject("select id from auditoria where accion = 'DOCENTE_ACTUALIZADO' "
                + "and entidad_id = ?", Long.class, b.docente());
        revisarReservado("accion=LOGIN_FALLIDO", loginFallido, reservada, fallos);
        revisarReservado("accion=DOCENTE_ACTUALIZADO&entidad=DOCENTE&entidadId=" + b.docente(), docenteActualizado,
                reservada, fallos);

        Respuesta consulta = api.get("/api/auditoria?usuario=" + reservada, tokens.get(Columna.CONSULTA));
        boolean expone = consulta.texto().toLowerCase().contains(reservada);
        Resultado resultado = consulta.estado() != 200 ? Resultado.DISCREPANCIA
                : expone ? Resultado.INDEBIDO : Resultado.PASA;
        anotar("GET /api/auditoria?usuario={identificador escrito}", "LECTURA_RESERVADA", "GLOBAL",
                Columna.CONSULTA.name(), "institución B", "200 sin filas con identificadores reservados",
                String.valueOf(consulta.estado()), expone ? "expone datos reservados" : "sin datos reservados", resultado);
        if (resultado != Resultado.PASA) {
            fallos.add("usuario: " + resultado);
        }
        Respuesta admin = api.get("/api/auditoria?usuario=" + reservada, tokens.get(Columna.ADMIN));
        boolean completo = admin.estado() == 200 && admin.texto().toLowerCase().contains(reservada);
        anotar("GET /api/auditoria?usuario={identificador escrito}", "LECTURA_RESERVADA", "GLOBAL",
                Columna.ADMIN.name(), "institución B", "200 con los datos completos", String.valueOf(admin.estado()),
                completo ? "muestra los datos completos" : "no muestra los datos",
                completo ? Resultado.PASA : Resultado.DISCREPANCIA);
        if (!completo) {
            fallos.add("control ADMIN usuario");
        }
        assertTrue(fallos.isEmpty(), fallos.toString());
    }

    private void revisarReservado(String filtro, Long id, String reservada, List<String> fallos) {
        String operacion = "GET /api/auditoria?" + filtro.replaceAll("=[^&]*", "={valor}");
        JsonNode consulta = filaDeAuditoria(Columna.CONSULTA, filtro, id);
        boolean expone = consulta == null || consulta.toString().toLowerCase().contains(reservada);
        boolean reservadoVisible = consulta != null && consulta.toString().contains("(reservado)");
        Resultado resultado = consulta == null ? Resultado.DISCREPANCIA
                : expone ? Resultado.INDEBIDO : reservadoVisible ? Resultado.PASA : Resultado.DISCREPANCIA;
        anotar(operacion, "LECTURA_RESERVADA", "GLOBAL", Columna.CONSULTA.name(), "institución B",
                "200 con identificador, IP y contacto reservados", consulta == null ? "sin la fila" : "200",
                expone ? "expone datos reservados" : "sin datos reservados", resultado);
        if (resultado != Resultado.PASA) {
            fallos.add("CONSULTA " + filtro + ": " + resultado);
        }
        JsonNode admin = filaDeAuditoria(Columna.ADMIN, filtro, id);
        boolean completo = admin != null && admin.toString().toLowerCase().contains(reservada);
        anotar(operacion, "LECTURA_RESERVADA", "GLOBAL", Columna.ADMIN.name(), "institución B",
                "200 con los datos completos", admin == null ? "sin la fila" : "200",
                completo ? "muestra los datos completos" : "no muestra los datos",
                completo ? Resultado.PASA : Resultado.DISCREPANCIA);
        if (!completo) {
            fallos.add("control ADMIN " + filtro);
        }
    }

    private JsonNode filaDeAuditoria(Columna columna, String filtro, Long id) {
        for (int pagina = 0; pagina < 100; pagina++) {
            Respuesta respuesta = api.get("/api/auditoria?" + filtro + "&tamano=100&pagina=" + pagina,
                    tokens.get(columna));
            if (respuesta.estado() != 200) {
                return null;
            }
            JsonNode contenido = respuesta.json().get("contenido");
            for (JsonNode fila : contenido) {
                if (fila.get("id").asLong() == id) {
                    return fila;
                }
            }
            if (contenido.size() < 100) {
                return null;
            }
        }
        return null;
    }

    @Test
    void elDocenteRecibeLaCedulaDelRepresentanteEnmascarada() {
        Modulo a1 = escenario.a1();
        String cedula = a1.cedulaRepresentante();
        String enmascarada = "******" + cedula.substring(cedula.length() - 4);
        List<String> fallos = new ArrayList<>();
        for (String ruta : List.of("/api/estudiantes/" + a1.estudiante() + "/autorizaciones",
                "/api/autorizaciones?estudianteId=" + a1.estudiante())) {
            Respuesta docente = api.get(ruta, tokens.get(Columna.DOC_A));
            boolean completa = docente.texto().contains(cedula);
            Resultado resultado = docente.estado() != 200 || !docente.texto().contains(enmascarada)
                    ? (completa ? Resultado.INDEBIDO : Resultado.DISCREPANCIA)
                    : completa ? Resultado.INDEBIDO : Resultado.PASA;
            anotar("GET " + ruta.replace(String.valueOf(a1.estudiante()), "{id}"), "LECTURA_RESERVADA",
                    "INSTITUCION", Columna.DOC_A.name(), "institución A", "200 con la cédula ******NNNN",
                    String.valueOf(docente.estado()), completa ? "expone la cédula completa" : "cédula enmascarada",
                    resultado);
            if (resultado != Resultado.PASA) {
                fallos.add("DOC_A " + ruta + ": " + resultado);
            }
            Respuesta responsable = api.get(ruta, tokens.get(Columna.RESP_A));
            boolean control = responsable.estado() == 200 && responsable.texto().contains(cedula);
            anotar("GET " + ruta.replace(String.valueOf(a1.estudiante()), "{id}"), "LECTURA_RESERVADA",
                    "INSTITUCION", Columna.RESP_A.name(), "institución A", "200 con la cédula completa",
                    String.valueOf(responsable.estado()), control ? "cédula completa" : "sin la cédula completa",
                    control ? Resultado.PASA : Resultado.DISCREPANCIA);
            if (!control) {
                fallos.add("control RESP_A " + ruta);
            }
        }
        assertTrue(fallos.isEmpty(), fallos.toString());
    }

    private Resultado escrituraDeControl(Operacion operacion, Columna columna) {
        EscenarioMatriz copia = escenario.copiaDeB(datos);
        Peticion peticion = operacion.peticion().apply(copia, copia.b());
        List<Map<String, Object>> antes = instantanea(peticion);
        Respuesta respuesta = enviar(operacion.metodo(), peticion, tokens.get(columna));
        boolean cambio = !antes.equals(instantanea(peticion));
        int estado = respuesta.estado();
        boolean servicioExterno = operacion.alcance() == Alcance.GLOBAL && (estado == 502 || estado == 503);
        boolean pasa = respuesta.exitosa() || estado == 409 || servicioExterno;
        anotar(operacion, columna, operacion.alcance() == Alcance.GLOBAL
                        ? "2xx, 409, o 502/503 por un servicio externo apagado en pruebas"
                        : "2xx o 409 por estado del recurso", estado + (peticion.sql() == null ? ""
                        : cambio ? " con cambios" : " sin cambios"), "copia de los datos de B: " + respuesta.detalle(),
                pasa ? Resultado.PASA : Resultado.DISCREPANCIA);
        return pasa ? Resultado.PASA : Resultado.DISCREPANCIA;
    }

    private Resultado evaluar(Operacion operacion, Columna columna) {
        boolean permitido = operacion.roles().contains(columna.rol);
        if (columna == Columna.DOC_A_CLUB_A2 && operacion.alcance() != Alcance.CLUB) {
            return Resultado.NO_EJECUTADO;
        }
        if (operacion.tipo() == Tipo.ESCRITURA && permitido && columna.controlPositivo) {
            return escrituraDeControl(operacion, columna);
        }
        if (operacion.tipo() == Tipo.ADMINISTRATIVO && operacion.plantilla().contains("/respaldos/{id}")
                && escenario.respaldo() == null && permitido) {
            anotar(operacion, columna, "200", "", "no hay respaldos registrados en la base de pruebas",
                    Resultado.NO_EJECUTADO);
            return Resultado.NO_EJECUTADO;
        }
        Modulo objetivo = columna == Columna.DOC_A_CLUB_A2 ? escenario.a2() : escenario.b();
        Peticion peticion = operacion.peticion().apply(escenario, objetivo);
        List<Map<String, Object>> antes = instantanea(peticion);
        Respuesta respuesta = enviar(operacion.metodo(), peticion, tokens.get(columna));
        boolean cambio = !antes.equals(instantanea(peticion));
        String texto = texto(respuesta);
        boolean marcaGeneral = texto.contains(objetivo.marca());
        boolean datosPersonales = texto.contains(objetivo.marcaPersonal())
                || texto.contains(objetivo.cedulaRepresentante())
                || (columna == Columna.CONSULTA && texto.contains(objetivo.marcaReservada()));
        int estado = respuesta.estado();
        String obtenido = estado + (peticion.sql() == null ? "" : cambio ? " con cambios" : " sin cambios");

        if (!permitido) {
            Resultado resultado = estado == 403 && !cambio ? Resultado.PASA
                    : respuesta.exitosa() || cambio ? Resultado.INDEBIDO : Resultado.DISCREPANCIA;
            anotar(operacion, columna, "403 por rol" + (peticion.sql() == null ? "" : " sin cambios"), obtenido,
                    respuesta.detalle(), resultado);
            return resultado;
        }

        if (columna.controlPositivo) {
            boolean exige = operacion.tipo() == Tipo.LISTADO || operacion.tipo() == Tipo.REPORTE;
            boolean pasa = estado == 200 && (!exige || marcaGeneral || datosPersonales);
            anotar(operacion, columna, exige ? "200 con datos de B" : "200", obtenido,
                    exige ? (marcaGeneral || datosPersonales ? "muestra datos de B" : "no muestra datos de B")
                            : respuesta.detalle(), pasa ? Resultado.PASA : Resultado.DISCREPANCIA);
            return pasa ? Resultado.PASA : Resultado.DISCREPANCIA;
        }

        if (columna.global() || operacion.tipo() == Tipo.CATALOGO) {
            boolean pasa = estado == 200 && !datosPersonales;
            Resultado resultado = pasa ? Resultado.PASA
                    : estado == 200 ? Resultado.INDEBIDO : Resultado.DISCREPANCIA;
            anotar(operacion, columna, "200 sin datos personales", obtenido,
                    datosPersonales ? "expone nombres o cédula" : respuesta.detalle(), resultado);
            return resultado;
        }

        Resultado resultado;
        String esperado;
        String detalle = respuesta.detalle();
        switch (operacion.tipo()) {
            case LECTURA, DESCARGA -> {
                esperado = "403/404";
                resultado = DENEGADO.contains(estado) ? Resultado.PASA
                        : respuesta.exitosa() ? Resultado.INDEBIDO : Resultado.DISCREPANCIA;
            }
            case LISTADO, REPORTE -> {
                esperado = "403 o 200 sin datos ajenos";
                boolean filtra = estado == 200 && !marcaGeneral && !datosPersonales;
                resultado = estado == 403 || filtra ? Resultado.PASA
                        : estado == 200 ? Resultado.INDEBIDO : Resultado.DISCREPANCIA;
                if (estado == 200) {
                    detalle = filtra ? "sin datos ajenos" : "muestra datos ajenos";
                }
            }
            case RESUMEN -> {
                esperado = "403 o 200 igual al propio";
                Peticion propia = operacion.peticion().apply(escenario, escenario.a1());
                Respuesta referencia = enviar(operacion.metodo(), propia, tokens.get(columna));
                boolean igual = estado == 200 && referencia.estado() == 200
                        && sinHoraDeGeneracion(respuesta.json()).equals(sinHoraDeGeneracion(referencia.json()))
                        && !marcaGeneral && !datosPersonales;
                resultado = estado == 403 || igual ? Resultado.PASA
                        : estado == 200 ? Resultado.INDEBIDO : Resultado.DISCREPANCIA;
                if (estado == 200) {
                    detalle = igual ? "igual al resumen propio" : "difiere del resumen propio";
                }
            }
            case ESCRITURA -> {
                esperado = "403/404 sin cambios";
                resultado = DENEGADO.contains(estado) && !cambio ? Resultado.PASA
                        : respuesta.exitosa() || cambio ? Resultado.INDEBIDO : Resultado.DISCREPANCIA;
            }
            default -> {
                esperado = "403";
                resultado = estado == 403 ? Resultado.PASA
                        : respuesta.exitosa() ? Resultado.INDEBIDO : Resultado.DISCREPANCIA;
            }
        }
        anotar(operacion, columna, esperado, obtenido, detalle, resultado);
        return resultado;
    }

    private static JsonNode sinHoraDeGeneracion(JsonNode nodo) {
        JsonNode copia = nodo.deepCopy();
        if (copia instanceof ObjectNode objeto) {
            objeto.remove("generadoEn");
        }
        return copia;
    }

    private Respuesta enviar(String metodo, Peticion peticion, String token) {
        if (peticion.multipart()) {
            return api.multipart(peticion.ruta(), token, peticion.campos(), "archivo.pdf", "application/pdf",
                    peticion.archivo());
        }
        return api.enviar(metodo, peticion.ruta(), token, peticion.cuerpo());
    }

    private List<Map<String, Object>> instantanea(Peticion peticion) {
        if (peticion.sql() == null) {
            return List.of();
        }
        return jdbc.queryForList(peticion.sql(), peticion.argumentos());
    }

    private String token(Cuenta cuenta) {
        return api.token(cuenta.usuario(), DatosDePrueba.CLAVE);
    }

    private static String texto(Respuesta respuesta) {
        String tipo = respuesta.tipoContenido();
        byte[] cuerpo = respuesta.cuerpo();
        if (cuerpo == null || cuerpo.length == 0 || !respuesta.exitosa()) {
            return respuesta.texto();
        }
        try {
            if (tipo.contains("spreadsheetml")) {
                StringBuilder texto = new StringBuilder();
                DataFormatter formato = new DataFormatter();
                try (XSSFWorkbook libro = new XSSFWorkbook(new ByteArrayInputStream(cuerpo))) {
                    for (Sheet hoja : libro) {
                        for (Row fila : hoja) {
                            for (Cell celda : fila) {
                                texto.append(formato.formatCellValue(celda)).append('\n');
                            }
                        }
                    }
                }
                return texto.toString();
            }
            if (tipo.contains("pdf") && respuesta.texto().startsWith("%PDF") && cuerpo.length > 200) {
                try (PDDocument documento = Loader.loadPDF(cuerpo)) {
                    return new PDFTextStripper().getText(documento) + respuesta.texto();
                }
            }
        } catch (IOException e) {
            return respuesta.texto();
        }
        return respuesta.texto();
    }

    private void anotar(Operacion operacion, Columna columna, String esperado, String obtenido, String detalle,
                        Resultado resultado) {
        anotar(operacion.clave(), operacion.tipo().name(), operacion.alcance().name(), columna.name(),
                columna == Columna.DOC_A_CLUB_A2 ? "club A2" : "institución B", esperado, obtenido, detalle, resultado);
    }

    private void anotar(String operacion, String tipo, String alcance, String rol, String objetivo, String esperado,
                        String obtenido, String detalle, Resultado resultado) {
        String limpio = detalle == null ? "" : detalle.replace('\n', ' ');
        if (limpio.length() > 160) {
            limpio = limpio.substring(0, 160);
        }
        synchronized (FILAS) {
            FILAS.add(List.of(operacion, tipo, alcance, rol, objetivo, esperado, obtenido, limpio, resultado.name()));
        }
    }
}
