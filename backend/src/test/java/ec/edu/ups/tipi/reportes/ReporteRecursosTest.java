package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.DatosDePrueba.Cuenta;
import ec.edu.ups.tipi.recursos.AsignacionRecursoService;
import ec.edu.ups.tipi.recursos.EstadoRecurso;
import ec.edu.ups.tipi.recursos.RecursoService;
import ec.edu.ups.tipi.recursos.TipoRecurso;
import ec.edu.ups.tipi.recursos.dto.AsignacionRecursoRequest;
import ec.edu.ups.tipi.recursos.dto.AsignacionRecursoResponse;
import ec.edu.ups.tipi.recursos.dto.DevolucionRecursoRequest;
import ec.edu.ups.tipi.recursos.dto.RecursoEstadoRequest;
import ec.edu.ups.tipi.recursos.dto.RecursoRequest;
import ec.edu.ups.tipi.recursos.dto.RecursoResponse;
import ec.edu.ups.tipi.reportes.LectorReportes.Hoja;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.usuarios.UsuarioRepository;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;

import static ec.edu.ups.tipi.reportes.LectorReportes.hojas;
import static ec.edu.ups.tipi.reportes.LectorReportes.textoPdf;
import static ec.edu.ups.tipi.reportes.LectorReportes.textoXlsx;
import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("test")
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ReporteRecursosTest {

    private static final int MAXIMO_CONSULTAS = 20;
    private static final String TOTALES = "Totales por tipo";
    private static final String INVENTARIO = "Inventario";
    private static final String POR_INSTITUCION = "Por institución";
    private static final String VIGENTES = "Asignaciones vigentes";
    private static final String DEVOLUCIONES = "Devoluciones";
    private static final List<String> COLUMNAS_DE_TOTALES =
            List.of("Registros", "Cantidad total", "Asignadas", "Disponibles", "No disponibles");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder codificador;

    @Value("${tipi.storage.directorio}")
    private String directorio;

    @Autowired
    private ReporteRecursosService reporte;

    @Autowired
    private RecursoService recursos;

    @Autowired
    private AsignacionRecursoService asignaciones;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private EntityManagerFactory emf;

    private final String marca = DatosDePrueba.sufijo().toUpperCase(Locale.ROOT);
    private final LocalDate hoy = LocalDate.now(ZoneId.of("America/Guayaquil"));
    private DatosDePrueba datos;
    private UsuarioPrincipal admin;
    private UsuarioPrincipal coordinador;
    private UsuarioPrincipal consulta;
    private UsuarioPrincipal responsable;
    private UsuarioPrincipal docente;
    private Long institucionA;
    private Long institucionB;
    private String nombreA;
    private String nombreB;
    private Long clubUno;
    private Long clubCerrado;
    private Long clubB;
    private Map<String, Hoja> antes;

    @BeforeAll
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        institucionA = datos.institucion();
        institucionB = datos.institucion();
        nombreA = texto("select nombre from instituciones where id = ?", institucionA);
        nombreB = texto("select nombre from instituciones where id = ?", institucionB);
        admin = principal(datos.usuario("ADMIN", null));
        coordinador = principal(datos.usuario("COORDINADOR", null));
        consulta = principal(datos.usuario("CONSULTA", null));
        responsable = principal(datos.usuario("RESP_INSTITUCIONAL", institucionA));
        Cuenta cuentaDocente = datos.usuario("DOCENTE", institucionA);
        docente = principal(cuentaDocente);
        Integer periodo = datos.periodo();
        clubUno = datos.club(institucionA, periodo, datos.docente(institucionA, cuentaDocente.id()), 20);
        clubCerrado = datos.club(institucionA, periodo, datos.docente(institucionA, null), 20);
        clubB = datos.club(institucionB, periodo, datos.docente(institucionB, null), 20);
        antes = hojas(generar(FormatoReporte.XLSX, null, null, admin));

        Long kit = recurso("KIT", TipoRecurso.KIT_ROBOTICA, 20);
        Long portatil = recurso("PORTATIL", TipoRecurso.COMPUTADORA, 10);
        Long robot = recurso("ROBOT", TipoRecurso.ROBOT, 4);
        recurso("SENSOR", TipoRecurso.SENSOR, 1);
        asignar(kit, institucionA, null, 5);
        asignar(kit, institucionA, clubUno, 4);
        asignar(kit, institucionA, clubCerrado, 3);
        asignar(kit, institucionB, clubB, 2);
        devolver(asignar(kit, institucionA, clubUno, 6), "Falta un cable " + marca);
        asignar(portatil, institucionA, clubUno, 3);
        devolver(asignar(robot, institucionB, null, 4), "Motor quemado " + marca);
        estado(kit, EstadoRecurso.EN_MANTENIMIENTO, "Revisión general KITGENERAL" + marca);
        estado(kit, EstadoRecurso.OPERATIVO, "Kit revisado KITGENERAL" + marca);
        estado(portatil, EstadoRecurso.EN_MANTENIMIENTO, "Pantallas en taller PCGENERAL" + marca);
        estado(robot, EstadoRecurso.DE_BAJA, "Sin repuestos ROBOTGENERAL" + marca);
        jdbc.update("""
                with contexto as (select set_config('tipi.motivo_cambio_estado', 'Cierre de prueba', true))
                update clubes set estado = 'CERRADO' from contexto where id = ?
                """, clubCerrado);
    }

    @Test
    @DisplayName("GP-RF-30: las cifras del inventario, la ficha, el listado y el reporte coinciden con las calculadas a mano")
    void lasCifrasCoincidenConLasCalculadasAMano() {
        for (UsuarioPrincipal usuario : List.of(admin, coordinador, consulta)) {
            Map<String, Hoja> ahora = hojas(generar(FormatoReporte.XLSX, null, null, usuario));
            assertThat(ahora).containsKeys(TOTALES, INVENTARIO, POR_INSTITUCION, VIGENTES, DEVOLUCIONES);

            aumento(ahora, "Kit de robótica", 1, 20, 14, 6, 0);
            aumento(ahora, "Computadora", 1, 10, 3, 0, 7);
            aumento(ahora, "Robot", 1, 4, 0, 0, 4);
            aumento(ahora, "Sensor", 1, 1, 0, 1, 0);
            aumento(ahora, "Otro", 0, 0, 0, 0, 0);
            aumento(ahora, "Total", 4, 35, 17, 7, 11);

            Hoja inventario = ahora.get(INVENTARIO);
            assertThat(inventario.fila("KIT-" + marca)).containsExactly("KIT-" + marca, "Recurso KIT",
                    "Kit de robótica", "Operativo", "Bodega UBICACION" + marca, "20", "14", "6",
                    "Kit revisado KITGENERAL" + marca);
            assertThat(inventario.fila("PORTATIL-" + marca)).contains("En mantenimiento", "10", "3", "0");
            assertThat(inventario.fila("ROBOT-" + marca)).contains("De baja", "4", "0");
            assertThat(inventario.fila("SENSOR-" + marca).subList(5, 9)).containsExactly("1", "0", "1", "—");

            Hoja porInstitucion = ahora.get(POR_INSTITUCION);
            assertThat(porInstitucion.columnas()).containsExactly("Institución", "Kit de robótica", "Robot", "Sensor",
                    "Computadora", "Otro", "Total de unidades");
            assertThat(porInstitucion.fila(nombreA)).containsExactly(nombreA, "12", "0", "0", "3", "0", "15");
            assertThat(porInstitucion.fila(nombreB)).containsExactly(nombreB, "2", "0", "0", "0", "0", "2");
            assertThat(propias(ahora.get(VIGENTES))).hasSize(5);
            assertThat(propias(ahora.get(DEVOLUCIONES))).hasSize(2);
        }

        verificarPantalla("KIT", 20, 14, 6, 0);
        verificarPantalla("PORTATIL", 10, 3, 0, 7);
        verificarPantalla("ROBOT", 4, 0, 0, 4);
        verificarPantalla("SENSOR", 1, 0, 1, 0);
        assertThat(unidades(institucionA, null)).isEqualTo(15);
        assertThat(unidades(institucionB, null)).isEqualTo(2);
        assertThat(unidades(null, clubUno)).isEqualTo(7);
    }

    @Test
    void conInstitucionOClubSoloSalenLasUnidadesAsignadas() {
        for (UsuarioPrincipal usuario : List.of(admin, coordinador, consulta, responsable)) {
            Map<String, Hoja> hojas = hojas(generar(FormatoReporte.XLSX, institucionA, null, usuario));
            assertThat(hojas).containsOnlyKeys(TOTALES, VIGENTES, DEVOLUCIONES);
            assertThat(hojas.get(TOTALES).columnas()).containsExactly("Tipo de recurso", "Unidades asignadas");
            assertThat(hojas.get(TOTALES).indicadores()).containsEntry("Kit de robótica", "12")
                    .containsEntry("Computadora", "3").containsEntry("Robot", "0").containsEntry("Total", "15");
            assertThat(hojas.get(TOTALES).encabezado()).contains("Institución: " + nombreA, "Club: Todos los clubes",
                    ReporteRecursosService.NOTA, ReporteRecursosService.NOTA_SIN_INVENTARIO);
            assertThat(hojas.get(VIGENTES).filas()).hasSize(4);
            assertThat(hojas.get(DEVOLUCIONES).filas()).singleElement().isEqualTo(List.of(nombreA, nombre(clubUno),
                    "KIT-" + marca, "Recurso KIT", "6", fecha(hoy.minusDays(3)), fecha(hoy),
                    "Falta un cable " + marca));
        }

        Map<String, Hoja> cerrado = hojas(generar(FormatoReporte.XLSX, null, clubCerrado, admin));
        assertThat(cerrado.get(TOTALES).encabezado()).contains("Institución: " + nombreA,
                "Club: " + nombre(clubCerrado));
        assertThat(cerrado.get(VIGENTES).filas()).singleElement().isEqualTo(List.of(nombreA, nombre(clubCerrado),
                "Cerrado", "KIT-" + marca, "Recurso KIT", "Kit de robótica", "Operativo", "3",
                fecha(hoy.minusDays(3))));
        assertThat(hojas(generar(FormatoReporte.XLSX, institucionA, null, admin)).get(VIGENTES).columna("Club"))
                .contains("Toda la institución");
    }

    @Test
    void losFiltrosDeTipoYEstadoSeAplicanYConstanEnElEncabezadoElArchivoYLaAuditoria() {
        ArchivoReporte archivo = reporte.generar(FormatoReporte.XLSX, null, clubUno, TipoRecurso.COMPUTADORA,
                EstadoRecurso.EN_MANTENIMIENTO, admin);
        Hoja totales = hojas(archivo).get(TOTALES);
        assertThat(totales.encabezado()).contains("Tipo de recurso: Computadora",
                "Estado del recurso: En mantenimiento");
        assertThat(totales.indicadores()).containsExactly(Map.entry("Computadora", "3"), Map.entry("Total", "3"));
        assertThat(archivo.nombre()).matches("recursos_[a-z0-9-]+_club-" + clubUno
                + "_computadora_en_mantenimiento_\\d{8}-\\d{4}\\.xlsx");
        assertThat(jdbc.queryForObject("""
                select detalle from auditoria where accion = 'REPORTE_EXPORTADO' and detalle like ?
                order by id desc limit 1
                """, String.class, "%" + archivo.nombre())).isEqualTo("reporte=RECURSOS, formato=XLSX, institucionId="
                + institucionA + ", clubId=" + clubUno + ", tipo=COMPUTADORA, estado=EN_MANTENIMIENTO, archivo="
                + archivo.nombre());

        Map<String, Hoja> robots = hojas(reporte.generar(FormatoReporte.XLSX, null, null, TipoRecurso.ROBOT,
                EstadoRecurso.DE_BAJA, consulta));
        assertThat(robots.get(INVENTARIO).columna("Estado")).isNotEmpty().containsOnly("De baja");
        assertThat(robots.get(INVENTARIO).columna("Tipo")).containsOnly("Robot");
        assertThat(robots.get(TOTALES).encabezado()).contains(ReporteRecursosService.NOTA_DISPONIBLES);
        assertThat(robots.get(VIGENTES).filas()).isEmpty();
    }

    @Test
    @DisplayName("GP-RF-30: el PDF y la hoja de cálculo del Responsable y del Docente no llevan existencias, ubicación, novedad general ni otra institución")
    void losArchivosDelResponsableYDelDocenteNoLlevanLoReservado() {
        for (UsuarioPrincipal usuario : List.of(responsable, docente)) {
            ArchivoReporte xlsx = generar(FormatoReporte.XLSX, null, null, usuario);
            Map<String, Hoja> hojas = hojas(xlsx);
            assertThat(hojas).containsOnlyKeys(TOTALES, VIGENTES, DEVOLUCIONES);
            hojas.values().forEach(h -> assertThat(h.columnas()).doesNotContain("Ubicación", "Disponibles",
                    "No disponibles", "Cantidad total", "Registros", "Novedad", "Asignadas", "Total"));
            for (String texto : List.of(textoXlsx(xlsx),
                    textoPdf(generar(FormatoReporte.PDF, null, null, usuario)))) {
                String corrido = texto.replaceAll("\\s+", "");
                assertThat(corrido).contains("KIT-" + marca, "PORTATIL-" + marca)
                        .contains(("Falta un cable " + marca).replace(" ", ""))
                        .doesNotContain("UBICACION").doesNotContain("GENERAL" + marca)
                        .doesNotContain("ROBOT-" + marca).doesNotContain("SENSOR-" + marca)
                        .doesNotContain("Motorquemado").doesNotContain(nombreB.replace(" ", ""))
                        .doesNotContain(nombre(clubB).replace(" ", ""))
                        .doesNotContain(admin.getUsername());
            }
        }
        Map<String, Hoja> delDocente = hojas(generar(FormatoReporte.XLSX, institucionA, null, docente));
        assertThat(delDocente.get(TOTALES).encabezado()).contains("Institución: Clubes que coordina el docente");
        assertThat(delDocente.get(TOTALES).indicadores()).containsEntry("Kit de robótica", "4")
                .containsEntry("Computadora", "3").containsEntry("Total", "7");
        assertThat(delDocente.get(VIGENTES).columna("Club")).hasSize(2).containsOnly(nombre(clubUno));
    }

    @Test
    void funcionaAunqueNoHayaUnPeriodoActivo() {
        List<Integer> activos = jdbc.queryForList("select id from periodos_academicos where activo", Integer.class);
        jdbc.update("update periodos_academicos set activo = false where activo");
        try {
            for (UsuarioPrincipal usuario : List.of(admin, responsable, docente)) {
                assertThat(generar(FormatoReporte.PDF, null, null, usuario).contenido()).startsWith("%PDF".getBytes());
            }
        } finally {
            activos.forEach(id -> jdbc.update("update periodos_academicos set activo = true where id = ?", id));
        }
    }

    @Test
    void elNumeroDeConsultasNoCreceConLosRecursosNiConLasAsignaciones() {
        Statistics estadisticas = emf.unwrap(SessionFactory.class).getStatistics();
        List<Runnable> casos = List.of(
                () -> generar(FormatoReporte.XLSX, null, null, admin),
                () -> generar(FormatoReporte.XLSX, null, clubUno, admin),
                () -> generar(FormatoReporte.XLSX, null, null, responsable),
                () -> generar(FormatoReporte.XLSX, null, null, docente),
                () -> recursos.listar(marca, null, null, 0, 100),
                () -> asignaciones.listar(null, institucionA, null, null, null, 0, 100, admin),
                () -> asignaciones.listar(null, null, clubUno, null, null, 0, 100, docente));
        List<Long> pocas = casos.stream().map(c -> consultas(estadisticas, c)).toList();
        IntStream.range(0, 12).forEach(i -> {
            Long otro = recurso("EXTRA" + i, TipoRecurso.OTRO, 9);
            asignar(otro, institucionB, clubB, 1);
            devolver(asignar(otro, institucionB, clubB, 1), null);
        });
        assertThat(casos.stream().map(c -> consultas(estadisticas, c)).toList()).isEqualTo(pocas)
                .allMatch(c -> c > 0 && c <= MAXIMO_CONSULTAS);
        System.out.println("B40 consultas: reporte ADMIN, ADMIN con club, RESP_INSTITUCIONAL y DOCENTE, inventario, "
                + "asignaciones ADMIN y DOCENTE=" + pocas);
    }

    private ArchivoReporte generar(FormatoReporte formato, Long institucionId, Long clubId, UsuarioPrincipal usuario) {
        return reporte.generar(formato, institucionId, clubId, null, null, usuario);
    }

    private void aumento(Map<String, Hoja> ahora, String tipo, int... esperado) {
        for (int i = 0; i < esperado.length; i++) {
            String columna = COLUMNAS_DE_TOTALES.get(i);
            assertThat(Long.parseLong(ahora.get(TOTALES).valor(tipo, columna))
                    - Long.parseLong(antes.get(TOTALES).valor(tipo, columna))).as(tipo + " " + columna)
                    .isEqualTo(esperado[i]);
        }
    }

    private void verificarPantalla(String prefijo, int total, int asignadas, int disponibles, int noDisponibles) {
        RecursoResponse enLista = recursos.listar(prefijo + "-" + marca, null, null, 0, 10).contenido().get(0);
        assertThat(recursos.obtener(enLista.id())).isEqualTo(enLista);
        assertThat(List.of((long) enLista.cantidadTotal(), enLista.asignadas(), enLista.disponibles(),
                enLista.noDisponibles())).containsExactly((long) total, (long) asignadas, (long) disponibles,
                (long) noDisponibles);
    }

    private long unidades(Long institucionId, Long clubId) {
        return asignaciones.listar(null, institucionId, clubId, null, true, 0, 100, admin).contenido().stream()
                .filter(a -> a.recursoCodigo().endsWith(marca) && !a.recursoCodigo().startsWith("EXTRA"))
                .mapToLong(AsignacionRecursoResponse::cantidad).sum();
    }

    private List<List<String>> propias(Hoja hoja) {
        return hoja.filas().stream().filter(f -> f.stream().anyMatch(v -> v.endsWith("-" + marca)
                && !v.startsWith("EXTRA"))).toList();
    }

    private Long recurso(String prefijo, TipoRecurso tipo, int cantidad) {
        return recursos.crear(new RecursoRequest(prefijo + "-" + marca, tipo, "Recurso " + prefijo, null, cantidad,
                "Bodega UBICACION" + marca), admin).id();
    }

    private Long asignar(Long recurso, Long institucion, Long club, int cantidad) {
        return asignaciones.asignar(new AsignacionRecursoRequest(recurso, institucion, club, cantidad,
                hoy.minusDays(3)), admin).id();
    }

    private void devolver(Long asignacion, String novedad) {
        asignaciones.devolver(asignacion, new DevolucionRecursoRequest(hoy, novedad), admin);
    }

    private void estado(Long recurso, EstadoRecurso estado, String novedad) {
        recursos.cambiarEstado(recurso, new RecursoEstadoRequest(estado, novedad));
    }

    private String nombre(Long club) {
        return texto("select nombre from clubes where id = ?", club);
    }

    private String texto(String sql, Long id) {
        return jdbc.queryForObject(sql, String.class, id);
    }

    private static String fecha(LocalDate fecha) {
        return fecha.format(FormatoValores.FECHA);
    }

    private UsuarioPrincipal principal(Cuenta cuenta) {
        return new UsuarioPrincipal(usuarioRepository.findById(cuenta.id()).orElseThrow());
    }

    private static long consultas(Statistics estadisticas, Runnable accion) {
        estadisticas.clear();
        accion.run();
        return estadisticas.getPrepareStatementCount();
    }
}
