package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.DatosDePrueba.Cuenta;
import ec.edu.ups.tipi.avances.ResultadosService;
import ec.edu.ups.tipi.avances.dto.ResumenResultadosResponse;
import ec.edu.ups.tipi.clubes.EstadoClub;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.evidencias.EstadoEvidencia;
import ec.edu.ups.tipi.evidencias.EvidenciaService;
import ec.edu.ups.tipi.evidencias.TipoEvidencia;
import ec.edu.ups.tipi.evidencias.dto.ResumenEvidenciasResponse;
import ec.edu.ups.tipi.inscripciones.EstadoInscripcion;
import ec.edu.ups.tipi.instituciones.EstadoAdhesion;
import ec.edu.ups.tipi.reportes.LectorReportes.Hoja;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.usuarios.UsuarioRepository;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static ec.edu.ups.tipi.reportes.LectorReportes.hojas;
import static ec.edu.ups.tipi.reportes.LectorReportes.textoPdf;
import static ec.edu.ups.tipi.reportes.LectorReportes.textoXlsx;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ActiveProfiles("test")
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ReportesConsolidadosTest {

    private static final FormatoReporte XLSX = FormatoReporte.XLSX;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder codificador;

    @Value("${tipi.storage.directorio}")
    private String directorio;

    @Autowired
    private ReporteInstitucionesService instituciones;

    @Autowired
    private ReporteParticipantesService participantes;

    @Autowired
    private ReporteEvidenciasService evidencias;

    @Autowired
    private ReporteResultadosService resultados;

    @Autowired
    private ReporteConsolidadoService consolidado;

    @Autowired
    private ReporteAsistenciaService asistencia;

    @Autowired
    private ReporteSeguimientoService seguimiento;

    @Autowired
    private ReporteMatriculaService matricula;

    @Autowired
    private ResultadosService resultadosService;

    @Autowired
    private EvidenciaService evidenciaService;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private EntityManagerFactory emf;

    private DatosDePrueba datos;
    private EscenarioReportes e;
    private UsuarioPrincipal admin;
    private UsuarioPrincipal coordinador;
    private UsuarioPrincipal consulta;
    private UsuarioPrincipal responsable;
    private UsuarioPrincipal docente;

    @BeforeAll
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        e = new EscenarioReportes(datos);
        admin = principal(datos.usuario("ADMIN", null));
        coordinador = principal(datos.usuario("COORDINADOR", null));
        consulta = principal(datos.usuario("CONSULTA", null));
        responsable = principal(e.responsableA);
        docente = principal(e.cuentaDocenteUno);
    }

    @Test
    void elConsolidadoTieneLosNumerosCalculadosAMano() {
        Map<String, Hoja> hojas = hojas(consolidado.generar(XLSX, e.periodo, null, admin));

        assertThat(hojas).containsOnlyKeys("Cobertura", "Participación", "Ejecución", "Resultados",
                "Por institución", "Cómo se calcula");
        Map<String, String> cobertura = new LinkedHashMap<>(hojas.get("Cobertura").indicadores());
        assertThat(Long.valueOf(cobertura.remove("Instituciones adheridas"))).isEqualTo(jdbc.queryForObject(
                "select count(*) from instituciones where estado_adhesion = 'ADHERIDA'", Long.class));
        assertThat(cobertura).containsExactly(
                Map.entry("Instituciones con clubes en el período", "2"),
                Map.entry("Clubes creados", "4"),
                Map.entry("Clubes activos", "2"),
                Map.entry("Clubes cerrados", "1"),
                Map.entry("Clubes suspendidos", "0"),
                Map.entry("Clubes planificados", "1"),
                Map.entry("Estudiantes únicos", "6"),
                Map.entry("Docentes responsables", "3"));
        assertThat(hojas.get("Participación").indicadores()).containsExactly(
                Map.entry("% de asistencia", "77.8 %"), Map.entry("Presentes", "6"), Map.entry("Atrasados", "1"),
                Map.entry("Ausentes", "2"), Map.entry("Justificados", "1"));
        assertThat(hojas.get("Ejecución").indicadores()).containsExactly(
                Map.entry("Actividades planificadas", "7"), Map.entry("Actividades canceladas", "1"),
                Map.entry("Actividades ejecutadas", "5"), Map.entry("Actividades pendientes", "1"),
                Map.entry("% de ejecución", "83.3 %"));
        assertThat(hojas.get("Resultados").indicadores()).containsExactly(
                Map.entry("Proyectos desarrollados", "2"), Map.entry("Prototipos desarrollados", "1"),
                Map.entry("Avances registrados", "4"), Map.entry("Clubes con evidencias", "2"),
                Map.entry("% de clubes con evidencias", "66.7 %"));
        assertThat(hojas.get("Por institución").filas()).containsExactlyInAnyOrder(
                List.of(e.nombreA, "3", "1", "1", "4", "2", "80.0 %", "3", "75.0 %", "2", "1", "3", "2", "100.0 %"),
                List.of(e.nombreB, "1", "1", "0", "2", "1", "75.0 %", "2", "100.0 %", "0", "0", "1", "0", "0.0 %"));
    }

    @Test
    void lasCifrasDelConsolidadoSonLasDeCadaReporteYCadaPantalla() {
        List<UsuarioPrincipal> usuarios = List.of(admin, coordinador, consulta, responsable, docente);
        for (UsuarioPrincipal usuario : usuarios) {
            cuadrar(null, usuario);
        }
        cuadrar(e.institucionA, admin);
        cuadrar(e.institucionB, admin);
    }

    @Test
    void lasFilasPorInstitucionCuadranConLosReportesPropios() {
        Hoja general = hojas(consolidado.generar(XLSX, e.periodo, null, admin)).get("Por institución");
        Hoja porNivel = hojas(participantes.generar(XLSX, e.periodo, null, null, null, admin))
                .get("Por institución y nivel");
        Hoja porAsistencia = hojas(asistencia.resumen(XLSX, e.periodo, null, null, null, admin))
                .get("Por institución");
        Hoja porEjecucion = hojas(seguimiento.resumen(XLSX, e.periodo, null, null, null, admin))
                .get("Por institución");
        Hoja porResultados = hojas(resultados.generar(XLSX, e.periodo, null, null, admin)).get("Por institución");
        Hoja porEvidencias = hojas(evidencias.generar(XLSX, e.periodo, null, null, null, null, null, null, admin))
                .get("Por institución");

        for (String nombre : List.of(e.nombreA, e.nombreB)) {
            assertThat(general.valor(nombre, "Estudiantes únicos"))
                    .isEqualTo(porNivel.valor(nombre, "Estudiantes únicos"));
            assertThat(general.valor(nombre, "% de asistencia"))
                    .isEqualTo(porAsistencia.valor(nombre, "% asistencia"));
            assertThat(general.valor(nombre, "Actividades ejecutadas"))
                    .isEqualTo(porEjecucion.valor(nombre, "Ejecutadas"));
            assertThat(general.valor(nombre, "% de ejecución")).isEqualTo(porEjecucion.valor(nombre, "% ejecución"));
            assertThat(general.valor(nombre, "Proyectos desarrollados"))
                    .isEqualTo(porResultados.valor(nombre, "Proyectos finalizados"));
            assertThat(general.valor(nombre, "Prototipos desarrollados"))
                    .isEqualTo(porResultados.valor(nombre, "Prototipos finalizados"));
            assertThat(general.valor(nombre, "Clubes con evidencias"))
                    .isEqualTo(porEvidencias.valor(nombre, "Clubes con evidencias"));
            assertThat(general.valor(nombre, "% de clubes con evidencias"))
                    .isEqualTo(porEvidencias.valor(nombre, "% de clubes con evidencias"));
        }
    }

    @Test
    void participantesCuentaPorNivelCursoInstitucionYClub() {
        Map<String, Hoja> hojas = hojas(participantes.generar(XLSX, e.periodo, null, null, null, admin));

        assertThat(hojas).containsOnlyKeys("Totales", "Por nivel educativo", "Por curso educativo",
                "Por institución y nivel", "Por club y nivel");
        assertThat(hojas.get("Totales").filas()).containsExactly(List.of("3", "7", "6"));
        assertThat(hojas.get("Por nivel educativo").filas()).containsExactly(
                List.of("Educación Inicial", "0", "0"),
                List.of("Preparatoria", "0", "0"),
                List.of("Básica Elemental", "0", "0"),
                List.of("Básica Media", "1", "1"),
                List.of("Básica Superior", "4", "3"),
                List.of("Bachillerato General Unificado", "2", "2"),
                List.of("Total", "7", "6"));
        assertThat(hojas.get("Por curso educativo").filas()).containsExactly(
                List.of("Básica Media", "5.º EGB", "1", "1"),
                List.of("Básica Superior", "8.º EGB", "3", "2"),
                List.of("Básica Superior", "9.º EGB", "1", "1"),
                List.of("Bachillerato General Unificado", "1.º BGU", "2", "2"));
        assertThat(hojas.get("Por institución y nivel").filas()).containsExactlyInAnyOrder(
                List.of(e.nombreA, "0", "0", "0", "1", "2", "1", "4", "5"),
                List.of(e.nombreB, "0", "0", "0", "0", "1", "1", "2", "2"));
        assertThat(hojas.get("Por club y nivel").filas()).containsExactlyInAnyOrder(
                List.of(e.nombreA, e.nombreClub(e.clubUno), "0", "0", "0", "0", "2", "1", "3", "3"),
                List.of(e.nombreA, e.nombreClub(e.clubCerrado), "0", "0", "0", "1", "1", "0", "2", "2"),
                List.of(e.nombreB, e.nombreClub(e.clubB), "0", "0", "0", "0", "1", "1", "2", "2"));
    }

    @Test
    void participantesFiltraPorEstadoPorInstitucionYPorClub() {
        assertThat(hojas(participantes.generar(XLSX, e.periodo, null, null, EstadoInscripcion.RETIRADA, admin))
                .get("Totales").filas()).containsExactly(List.of("3", "1", "1"));
        Map<String, Hoja> deB = hojas(participantes.generar(XLSX, e.periodo, e.institucionB, null, null, admin));
        assertThat(deB.get("Totales").filas()).containsExactly(List.of("1", "2", "2"));
        assertThat(deB).doesNotContainKey("Por institución y nivel");
        ArchivoReporte delClub = participantes.generar(XLSX, null, null, e.clubCerrado, null, admin);
        assertThat(hojas(delClub).get("Totales").filas()).containsExactly(List.of("1", "2", "2"));
        assertThat(delClub.nombre()).contains("_club-" + e.clubCerrado + "_");
        Map<String, Hoja> planificado = hojas(participantes.generar(XLSX, null, null, e.clubPlanificado, null,
                admin));
        assertThat(planificado.get("Totales").filas()).containsExactly(List.of("0", "0", "0"));
    }

    @Test
    void evidenciasCuentaDetallaYFiltra() {
        Map<String, Hoja> hojas = hojas(evidencias.generar(XLSX, e.periodo, null, null, null, null, null, null,
                admin));

        assertThat(hojas).containsOnlyKeys("Totales por tipo", "Clubes con evidencias", "Por institución",
                "Por club", "Evidencias");
        assertThat(hojas.get("Totales por tipo").filas()).containsExactly(List.of("Fotografía", "0"),
                List.of("Documento", "1"), List.of("Enlace", "1"), List.of("Producto", "1"), List.of("Total", "3"));
        assertThat(hojas.get("Clubes con evidencias").filas()).containsExactly(List.of("3", "2", "66.7 %"));
        assertThat(hojas.get("Por institución").filas()).containsExactlyInAnyOrder(
                List.of(e.nombreA, "0", "1", "1", "1", "3", "2", "2", "100.0 %"),
                List.of(e.nombreB, "0", "0", "0", "0", "0", "1", "0", "0.0 %"));
        Hoja detalle = hojas.get("Evidencias");
        assertThat(detalle.columnas()).containsExactly("Institución", "Club", "Actividad", "Fecha", "Tipo", "Título",
                "Descripción", "Responsable de la actividad", "Enlace o referencia");
        assertThat(detalle.columna("Título")).containsExactlyInAnyOrder("Informe de armado", "Video de la sesión",
                "Maqueta del reemplazo");
        assertThat(detalle.columna("Enlace o referencia")).contains("https://videos.prueba.tipi.test/uno",
                "https://productos.prueba.tipi.test/dos").anyMatch(r -> r.matches(
                "Evidencia N\\.º \\d+ · informe-reservado\\.pdf"));

        assertThat(titulos(null, null, TipoEvidencia.ENLACE, null, null, null)).containsExactly("Video de la sesión");
        assertThat(titulos(null, null, null, EstadoEvidencia.RETIRADA, null, null))
                .containsExactlyInAnyOrder("Informe retirado", "Enlace retirado");
        assertThat(titulos(null, null, null, null, LocalDate.now().minusDays(4), null))
                .containsExactly("Maqueta del reemplazo");
        assertThat(titulos(null, null, null, null, null, LocalDate.now().minusDays(4)))
                .containsExactlyInAnyOrder("Informe de armado", "Video de la sesión");
        assertThat(titulos(null, e.clubCerrado, null, null, null, null)).containsExactly("Maqueta del reemplazo");
        assertThat(titulos(e.institucionB, null, null, null, null, null)).isEmpty();
        assertThat(hojas(evidencias.generar(XLSX, e.periodo, e.institucionA, null, null, EstadoEvidencia.RETIRADA,
                null, null, admin)).get("Evidencias").columna("Enlace o referencia"))
                .singleElement().asString().endsWith("informe-reservado.pdf (archivo eliminado)");
    }

    @Test
    void evidenciasOcultaLoQueElRolNoPuedeVerYLoDice() {
        for (UsuarioPrincipal usuario : List.of(coordinador, consulta)) {
            ArchivoReporte xlsx = evidencias.generar(XLSX, e.periodo, null, null, null, null, null, null, usuario);
            ArchivoReporte pdf = evidencias.generar(FormatoReporte.PDF, e.periodo, null, null, null, null, null,
                    null, usuario);
            Hoja detalle = hojas(xlsx).get("Evidencias");
            assertThat(detalle.columnas()).doesNotContain("Descripción").contains("Enlace o referencia");
            assertThat(detalle.filas()).hasSize(3);
            assertThat(detalle.encabezado()).contains(ReporteEvidenciasService.NOTA_DATOS_MINIMOS);
            for (String texto : List.of(textoXlsx(xlsx), textoPdf(pdf))) {
                assertThat(texto).doesNotContain("Detalle reservado", "informe-reservado");
            }
        }
        assertThat(hojas(evidencias.generar(XLSX, e.periodo, null, null, null, null, null, null, responsable))
                .get("Evidencias").encabezado()).doesNotContain(ReporteEvidenciasService.NOTA_DATOS_MINIMOS);
    }

    @Test
    void resultadosCuentaCompetenciasProyectosYAvances() {
        Map<String, Hoja> hojas = hojas(resultados.generar(XLSX, e.periodo, null, null, admin));

        assertThat(hojas).containsOnlyKeys("Totales", "Por institución", "Por club", "Competencias", "Proyectos");
        assertThat(hojas.get("Totales").indicadores()).containsEntry("Clubes", "3")
                .containsEntry("Estudiantes únicos", "6").containsEntry("Proyectos en desarrollo", "1")
                .containsEntry("Proyectos finalizados", "2").containsEntry("Prototipos finalizados", "1")
                .containsEntry("Proyectos cancelados", "1").containsEntry("% de finalización", "66.7 %")
                .containsEntry("Avances del club", "1").containsEntry("Avances de estudiantes", "2")
                .containsEntry("Avances de proyectos", "1").containsEntry("Total de avances", "4")
                .containsEntry("Estudiantes con avance", "2");
        assertThat(hojas.get("Competencias").filas()).singleElement().satisfies(f ->
                assertThat(f.subList(2, 9)).containsExactly("0", "2", "0", "1", "1", "0", "50.0 %"));
        assertThat(hojas.get("Proyectos").columna("Proyecto")).containsExactlyInAnyOrder("Brazo robótico",
                "Juego educativo", "Panel de sensores", "Carro seguidor");
        assertThat(hojas.get("Por club").filas()).hasSize(3);

        Map<String, Hoja> delClub = hojas(resultados.generar(XLSX, null, null, e.clubUno, admin));
        assertThat(delClub.get("Totales").indicadores()).containsEntry("Clubes", "1")
                .containsEntry("Estudiantes únicos", "3").containsEntry("Proyectos finalizados", "1")
                .containsEntry("Total de avances", "3");
        assertThat(delClub.get("Proyectos").columna("Proyecto")).containsExactlyInAnyOrder("Brazo robótico",
                "Juego educativo");
    }

    @Test
    void elDocenteSoloVeLosClubesQueCoordina() {
        assertThat(hojas(participantes.generar(XLSX, e.periodo, null, null, null, docente)).get("Totales").filas())
                .containsExactly(List.of("1", "3", "3"));
        assertThat(hojas(evidencias.generar(XLSX, e.periodo, null, null, null, null, null, null, docente))
                .get("Evidencias").columna("Título"))
                .containsExactlyInAnyOrder("Informe de armado", "Video de la sesión");
        assertThat(hojas(resultados.generar(XLSX, e.periodo, null, null, docente)).get("Proyectos")
                .columna("Proyecto")).containsExactlyInAnyOrder("Brazo robótico", "Juego educativo");
        Map<String, Hoja> informe = hojas(consolidado.generar(XLSX, e.periodo, null, docente));
        assertThat(informe).doesNotContainKey("Por institución");
        assertThat(informe.get("Cobertura").indicadores()).containsEntry("Instituciones adheridas", "1")
                .containsEntry("Clubes creados", "2").containsEntry("Clubes planificados", "1")
                .containsEntry("Estudiantes únicos", "3").containsEntry("Docentes responsables", "1");
        assertThat(informe.get("Cobertura").encabezado()).contains("Institución: Clubes que coordina el docente");
    }

    @Test
    void elResponsableSoloVeSuInstitucion() {
        for (Map<String, Hoja> hojas : List.of(
                hojas(participantes.generar(XLSX, e.periodo, null, null, null, responsable)),
                hojas(evidencias.generar(XLSX, e.periodo, null, null, null, null, null, null, responsable)),
                hojas(resultados.generar(XLSX, e.periodo, null, null, responsable)),
                hojas(consolidado.generar(XLSX, e.periodo, null, responsable)),
                hojas(instituciones.generar(XLSX, null, null, responsable)))) {
            hojas.values().forEach(h -> {
                assertThat(h.encabezado()).contains("Institución: " + e.nombreA);
                assertThat(h.filas().toString()).doesNotContain(e.nombreB, e.nombreClub(e.clubB));
            });
            assertThat(hojas).doesNotContainKeys("Por institución", "Por institución y nivel");
        }
    }

    @Test
    void pedirOtraInstitucionUOtroClubEstaProhibido() {
        for (UsuarioPrincipal usuario : List.of(responsable, docente)) {
            prohibido(() -> instituciones.generar(XLSX, e.institucionB, null, usuario));
            prohibido(() -> participantes.generar(XLSX, e.periodo, e.institucionB, null, null, usuario));
            prohibido(() -> participantes.generar(XLSX, null, null, e.clubB, null, usuario));
            prohibido(() -> evidencias.generar(XLSX, e.periodo, e.institucionB, null, null, null, null, null,
                    usuario));
            prohibido(() -> evidencias.generar(XLSX, null, null, e.clubB, null, null, null, null, usuario));
            prohibido(() -> resultados.generar(XLSX, e.periodo, e.institucionB, null, usuario));
            prohibido(() -> resultados.generar(XLSX, null, null, e.clubB, usuario));
            prohibido(() -> consolidado.generar(XLSX, e.periodo, e.institucionB, usuario));
        }
        prohibido(() -> participantes.generar(XLSX, null, null, e.clubCerrado, null, docente));
        prohibido(() -> evidencias.generar(XLSX, null, null, e.clubCerrado, null, null, null, null, docente));
        prohibido(() -> resultados.generar(XLSX, null, null, e.clubCerrado, docente));
    }

    @Test
    void institucionesMuestraElEstadoActualElResponsableYLosTotales() {
        ArchivoReporte archivo = instituciones.generar(XLSX, e.institucionA, null, admin);
        Map<String, Hoja> hojas = hojas(archivo);
        assertThat(hojas).containsOnlyKeys("Totales por estado", "Instituciones");
        assertThat(hojas.get("Totales por estado").indicadores()).containsEntry("Adherida", "1")
                .containsEntry("Total", "1").hasSize(EstadoAdhesion.values().length + 1);
        Hoja lista = hojas.get("Instituciones");
        assertThat(lista.columnas()).containsExactly("Código AMIE", "Nombre", "Provincia", "Cantón", "Dirección",
                "Responsable institucional", "Fecha de adhesión", "Estado");
        String nombreResponsable = jdbc.queryForObject("select apellidos || ' ' || nombres from usuarios where id = ?",
                String.class, e.responsableA.id());
        assertThat(lista.filas()).singleElement().satisfies(f -> assertThat(f.subList(1, 8)).containsExactly(
                e.nombreA, "Guayas", "Guayaquil", "Av. Principal 123", nombreResponsable,
                LocalDate.now().minusDays(90).format(FormatoValores.FECHA), "Adherida"));
        assertThat(lista.encabezado()).contains(ReporteInstitucionesService.NOTA)
                .noneMatch(l -> l.startsWith("Período:"));
        assertThat(textoXlsx(archivo)).doesNotContain(e.responsableA.usuario());

        assertThat(hojas(instituciones.generar(XLSX, e.institucionB, null, admin)).get("Instituciones")
                .columna("Responsable institucional")).containsExactly("Sin asignar");
        assertThat(hojas(instituciones.generar(XLSX, e.institucionA, EstadoAdhesion.SUSPENDIDA, admin))
                .get("Instituciones").filas()).isEmpty();
        Map<String, Hoja> adheridas = hojas(instituciones.generar(XLSX, null, EstadoAdhesion.ADHERIDA, admin));
        assertThat(adheridas.get("Instituciones").columna("Estado")).containsOnly("Adherida");
        assertThat(adheridas.get("Instituciones").columna("Nombre")).contains(e.nombreA, e.nombreB);
        Map<String, Hoja> delDocente = hojas(instituciones.generar(XLSX, null, null, docente));
        assertThat(delDocente.get("Instituciones").columna("Nombre")).containsExactly(e.nombreA);
        assertThat(delDocente.get("Instituciones").encabezado()).contains("Institución: " + e.nombreA);
    }

    @Test
    void matriculaFiltraPorEstadoDelClubYSinFiltroNoLoMenciona() {
        ArchivoReporte todos = matricula.resumen(XLSX, e.periodo, null, null, admin);
        assertThat(hojas(todos).get("Clubes").filas()).hasSize(4);
        assertThat(hojas(todos).get("Clubes").encabezado()).noneMatch(l -> l.startsWith("Estado del club:"));
        ArchivoReporte cerrados = matricula.resumen(XLSX, e.periodo, null, EstadoClub.CERRADO, admin);
        Hoja clubes = hojas(cerrados).get("Clubes");
        assertThat(clubes.columna("Club")).containsExactly(e.nombreClub(e.clubCerrado));
        assertThat(clubes.encabezado()).contains("Estado del club: Cerrado");
    }

    @Test
    void ningunArchivoTieneDatosDeEstudiantesNiTextosLibresQueLosNombren() {
        for (UsuarioPrincipal usuario : List.of(admin, coordinador, consulta, responsable, docente)) {
            for (Function<FormatoReporte, ArchivoReporte> reporte : reportes(usuario)) {
                ArchivoReporte xlsx = reporte.apply(XLSX);
                ArchivoReporte pdf = reporte.apply(FormatoReporte.PDF);
                sinDatosDeEstudiantes(textoXlsx(xlsx));
                sinDatosDeEstudiantes(textoPdf(pdf).replaceAll("\\s+", ""));
            }
        }
    }

    @Test
    void laAuditoriaGuardaFiltrosYArchivoSinDatosDeEstudiantes() {
        Map<String, ArchivoReporte> generados = new LinkedHashMap<>();
        Long ultimo = jdbc.queryForObject("select coalesce(max(id), 0) from auditoria", Long.class);
        generados.put("reporte=INSTITUCIONES, formato=XLSX, institucionId=todas, estado=ADHERIDA",
                instituciones.generar(XLSX, null, EstadoAdhesion.ADHERIDA, admin));
        generados.put("reporte=PARTICIPANTES, formato=XLSX, periodoId=" + e.periodo + ", institucionId="
                        + e.institucionA + ", clubId=" + e.clubUno + ", estado=ACTIVA",
                participantes.generar(XLSX, null, null, e.clubUno, EstadoInscripcion.ACTIVA, admin));
        generados.put("reporte=EVIDENCIAS, formato=XLSX, periodoId=" + e.periodo
                        + ", institucionId=todas, clubId=todos, tipo=ENLACE, estado=ACTIVA, desde=null, hasta=null",
                evidencias.generar(XLSX, e.periodo, null, null, TipoEvidencia.ENLACE, null, null, null, admin));
        generados.put("reporte=RESULTADOS, formato=XLSX, periodoId=" + e.periodo
                        + ", institucionId=todas, clubId=todos",
                resultados.generar(XLSX, e.periodo, null, null, admin));
        generados.put("reporte=CONSOLIDADO, formato=XLSX, periodoId=" + e.periodo + ", institucionId=todas",
                consolidado.generar(XLSX, e.periodo, null, admin));

        List<String> esperados = new ArrayList<>();
        generados.forEach((filtros, archivo) -> esperados.add(filtros + ", archivo=" + archivo.nombre()));
        List<String> detalles = jdbc.queryForList("""
                select detalle from auditoria where id > ? and accion = 'REPORTE_EXPORTADO' order by id
                """, String.class, ultimo);
        assertThat(detalles).containsExactlyElementsOf(esperados);
        detalles.forEach(this::sinDatosDeEstudiantes);
    }

    @Test
    void unPeriodoSinDatosGeneraElArchivoConElTextoDeSiempre() {
        Integer vacio = datos.periodo();
        for (Function<FormatoReporte, ArchivoReporte> reporte : List.<Function<FormatoReporte, ArchivoReporte>>of(
                f -> participantes.generar(f, vacio, null, null, null, admin),
                f -> evidencias.generar(f, vacio, null, null, null, null, null, null, admin),
                f -> resultados.generar(f, vacio, null, null, admin),
                f -> instituciones.generar(f, e.institucionA, EstadoAdhesion.SUSPENDIDA, admin))) {
            assertThat(reporte.apply(XLSX).contenido()).isNotEmpty();
            assertThat(textoPdf(reporte.apply(FormatoReporte.PDF))).contains("Sin datos para los filtros");
        }
        Map<String, Hoja> informe = hojas(consolidado.generar(XLSX, vacio, null, admin));
        assertThat(informe.get("Participación").indicadores()).containsEntry("% de asistencia", "—");
        assertThat(informe.get("Ejecución").indicadores()).containsEntry("% de ejecución", "—");
        assertThat(informe.get("Resultados").indicadores()).containsEntry("% de clubes con evidencias", "—");
    }

    @Test
    void lasConsultasNoCrecenConLasEvidenciasLosProyectosNiLosEstudiantes() {
        EscenarioReportes grande = new EscenarioReportes(datos);
        List<Long> antes = consultas(grande);
        grande.agregarVolumen(30);
        assertThat(consultas(grande)).isEqualTo(antes);
        assertThat(antes).allMatch(n -> n <= 40);
    }

    private List<Long> consultas(EscenarioReportes escenario) {
        Integer periodo = escenario.periodo;
        Long institucion = escenario.institucionA;
        Statistics estadisticas = emf.unwrap(SessionFactory.class).getStatistics();
        List<Long> cantidades = new ArrayList<>();
        for (Runnable reporte : List.<Runnable>of(
                () -> participantes.generar(XLSX, periodo, institucion, null, null, admin),
                () -> evidencias.generar(XLSX, periodo, institucion, null, null, null, null, null, admin),
                () -> resultados.generar(XLSX, periodo, institucion, null, admin),
                () -> consolidado.generar(XLSX, periodo, institucion, admin))) {
            estadisticas.clear();
            reporte.run();
            cantidades.add(estadisticas.getPrepareStatementCount());
        }
        return cantidades;
    }

    private void cuadrar(Long institucionId, UsuarioPrincipal usuario) {
        Map<String, Hoja> informe = hojas(consolidado.generar(XLSX, e.periodo, institucionId, usuario));
        Map<String, String> cobertura = informe.get("Cobertura").indicadores();
        Map<String, String> participacion = informe.get("Participación").indicadores();
        Map<String, String> ejecucion = informe.get("Ejecución").indicadores();
        Map<String, String> logros = informe.get("Resultados").indicadores();

        assertThat(cobertura.get("Instituciones adheridas")).isEqualTo(hojas(instituciones.generar(XLSX,
                institucionId, EstadoAdhesion.ADHERIDA, usuario)).get("Totales por estado").indicadores()
                .get("Total"));
        Hoja personas = hojas(participantes.generar(XLSX, e.periodo, institucionId, null, null, usuario))
                .get("Totales");
        assertThat(cobertura.get("Estudiantes únicos")).isEqualTo(personas.columna("Estudiantes únicos").get(0));
        assertThat(cobertura.get("Clubes creados")).isEqualTo(String.valueOf(hojas(matricula.resumen(XLSX, e.periodo,
                institucionId, null, usuario)).get("Clubes").filas().size()));

        Hoja presencia = hojas(asistencia.resumen(XLSX, e.periodo, institucionId, null, null, usuario))
                .get("Totales");
        assertThat(participacion.get("% de asistencia")).isEqualTo(presencia.columna("% asistencia").get(0));
        for (String columna : List.of("Presentes", "Atrasados", "Ausentes", "Justificados")) {
            assertThat(participacion.get(columna)).isEqualTo(presencia.columna(columna).get(0));
        }

        Map<String, String> plan = hojas(seguimiento.resumen(XLSX, e.periodo, institucionId, null, null, usuario))
                .get("Totales").indicadores();
        assertThat(plan).containsAllEntriesOf(ejecucion);

        Map<String, String> propios = hojas(resultados.generar(XLSX, e.periodo, institucionId, null, usuario))
                .get("Totales").indicadores();
        assertThat(logros.get("Proyectos desarrollados")).isEqualTo(propios.get("Proyectos finalizados"));
        assertThat(logros.get("Prototipos desarrollados")).isEqualTo(propios.get("Prototipos finalizados"));
        assertThat(logros.get("Avances registrados")).isEqualTo(propios.get("Total de avances"));
        ResumenResultadosResponse pantalla = resultadosService.resumen(e.periodo, institucionId, usuario);
        assertThat(cobertura.get("Estudiantes únicos")).isEqualTo(String.valueOf(pantalla.participantesUnicos()));
        assertThat(logros.get("Proyectos desarrollados"))
                .isEqualTo(String.valueOf(pantalla.proyectosDesarrollados()));
        assertThat(logros.get("Avances registrados")).isEqualTo(String.valueOf(pantalla.avances().total()));

        Map<String, Hoja> pruebas = hojas(evidencias.generar(XLSX, e.periodo, institucionId, null, null, null, null,
                null, usuario));
        ResumenEvidenciasResponse resumen = evidenciaService.resumen(e.periodo, institucionId, usuario);
        List<String> clubes = pruebas.get("Clubes con evidencias").filas().get(0);
        assertThat(clubes.get(0)).isEqualTo(String.valueOf(resumen.totalClubes()));
        assertThat(clubes.get(1)).isEqualTo(String.valueOf(resumen.clubesConEvidencia()))
                .isEqualTo(logros.get("Clubes con evidencias"));
        assertThat(clubes.get(2)).isEqualTo(logros.get("% de clubes con evidencias"));
        assertThat(pruebas.get("Totales por tipo").indicadores().values()).containsExactly(
                String.valueOf(resumen.conteo().fotografias()), String.valueOf(resumen.conteo().documentos()),
                String.valueOf(resumen.conteo().enlaces()), String.valueOf(resumen.conteo().productos()),
                String.valueOf(pruebas.get("Evidencias").filas().size()));
    }

    private List<Function<FormatoReporte, ArchivoReporte>> reportes(UsuarioPrincipal usuario) {
        return List.of(
                f -> instituciones.generar(f, null, null, usuario),
                f -> participantes.generar(f, e.periodo, null, null, null, usuario),
                f -> evidencias.generar(f, e.periodo, null, null, null, null, null, null, usuario),
                f -> evidencias.generar(f, e.periodo, null, null, null, EstadoEvidencia.RETIRADA, null, null, usuario),
                f -> resultados.generar(f, e.periodo, null, null, usuario),
                f -> consolidado.generar(f, e.periodo, null, usuario));
    }

    private List<String> titulos(Long institucionId, Long clubId, TipoEvidencia tipo, EstadoEvidencia estado,
                                 LocalDate desde, LocalDate hasta) {
        return hojas(evidencias.generar(XLSX, e.periodo, institucionId, clubId, tipo, estado, desde, hasta, admin))
                .get("Evidencias").columna("Título");
    }

    private void sinDatosDeEstudiantes(String texto) {
        e.datosDeEstudiantes.forEach(d -> assertThat(texto).doesNotContain(d));
    }

    private static void prohibido(Runnable accion) {
        assertThatThrownBy(accion::run).isInstanceOfSatisfying(ApiException.class,
                x -> assertThat(x.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    private UsuarioPrincipal principal(Cuenta cuenta) {
        return new UsuarioPrincipal(usuarioRepository.findById(cuenta.id()).orElseThrow());
    }
}
