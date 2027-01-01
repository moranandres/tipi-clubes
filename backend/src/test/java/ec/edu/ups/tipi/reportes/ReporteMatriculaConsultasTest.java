package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.DatosDePrueba.Cuenta;
import ec.edu.ups.tipi.clubes.ClubRepository;
import ec.edu.ups.tipi.clubes.ClubService;
import ec.edu.ups.tipi.clubes.dto.ClubResponse;
import ec.edu.ups.tipi.cursos.CursoService;
import ec.edu.ups.tipi.cursos.dto.CursoResponse;
import ec.edu.ups.tipi.inscripciones.EstadoInscripcion;
import ec.edu.ups.tipi.inscripciones.InscripcionService;
import ec.edu.ups.tipi.periodos.PeriodoAcademico;
import ec.edu.ups.tipi.periodos.PeriodoRepository;
import ec.edu.ups.tipi.reportes.ApoyoReportes.InstitucionReporte;
import ec.edu.ups.tipi.reportes.ReporteMatriculaService.ClubMatricula;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static ec.edu.ups.tipi.reportes.ApoyoReportes.todas;
import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("test")
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ReporteMatriculaConsultasTest {

    private static final int MAXIMO_CONSULTAS = 20;
    private static final LocalDateTime AHORA = LocalDateTime.of(2026, 12, 10, 21, 30);

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder codificador;

    @Value("${tipi.storage.directorio}")
    private String directorio;

    @Autowired
    private ReporteMatriculaService reporte;

    @Autowired
    private ApoyoReportes apoyo;

    @Autowired
    private ClubService clubService;

    @Autowired
    private CursoService cursoService;

    @Autowired
    private InscripcionService inscripcionService;

    @Autowired
    private ClubRepository clubRepository;

    @Autowired
    private PeriodoRepository periodoRepository;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private EntityManagerFactory emf;

    private DatosDePrueba datos;
    private Long institucionA;
    private Long institucionB;
    private Long docenteUno;
    private Long docenteDos;
    private Long docenteTres;
    private Cuenta responsableA;
    private Cuenta cuentaDocenteUno;
    private Cuenta cuentaDocenteDos;
    private Cuenta cuentaDocenteTres;
    private UsuarioPrincipal admin;
    private UsuarioPrincipal coordinador;
    private UsuarioPrincipal consulta;
    private UsuarioPrincipal responsable;
    private UsuarioPrincipal docente;
    private Escenario periodoA;
    private Escenario periodoB;

    @BeforeAll
    void preparar() {
        datos = new DatosDePrueba(jdbc, codificador, directorio);
        institucionA = datos.institucion();
        institucionB = datos.institucion();
        responsableA = datos.usuario("RESP_INSTITUCIONAL", institucionA);
        cuentaDocenteUno = datos.usuario("DOCENTE", institucionA);
        cuentaDocenteDos = datos.usuario("DOCENTE", institucionA);
        cuentaDocenteTres = datos.usuario("DOCENTE", institucionB);
        docenteUno = datos.docente(institucionA, cuentaDocenteUno.id());
        docenteDos = datos.docente(institucionA, cuentaDocenteDos.id());
        docenteTres = datos.docente(institucionB, cuentaDocenteTres.id());

        admin = principal(datos.usuario("ADMIN", null));
        coordinador = principal(datos.usuario("COORDINADOR", null));
        consulta = principal(datos.usuario("CONSULTA", null));
        responsable = principal(responsableA);
        docente = principal(cuentaDocenteUno);

        periodoA = new Escenario(datos.periodo());
        periodoA.clubes.add(clubConCuatroEstados(periodoA.id, institucionA, docenteUno));
        periodoA.clubes.add(clubCerradoSinCursos(periodoA.id, institucionA, docenteDos));
        periodoA.clubes.add(clubSinInscripciones(periodoA.id, institucionB, docenteTres));

        periodoB = new Escenario(datos.periodo());
        periodoB.clubes.add(clubConCuatroEstados(periodoB.id, institucionA, docenteUno));
        periodoB.clubes.add(clubCerradoSinCursos(periodoB.id, institucionA, docenteDos));
        periodoB.clubes.add(clubSinInscripciones(periodoB.id, institucionB, docenteTres));
        periodoB.clubes.add(clubActivoConCurso(periodoB.id, institucionA, docenteDos));
        periodoB.clubes.add(clubConTraslados(periodoB.id, institucionB, docenteTres));
        periodoB.clubes.add(clubSinCursosConActivas(periodoB.id, institucionB, docenteTres));
    }

    @Test
    void elConsolidadoEsIgualAlDelCaminoAnteriorParaCadaRol() {
        for (Escenario escenario : List.of(periodoA, periodoB)) {
            PeriodoAcademico periodo = periodoRepository.findById(escenario.id).orElseThrow();
            List<Caso> casos = List.of(
                    new Caso("ADMIN sin filtro", admin, null, escenario.clubes.size()),
                    new Caso("ADMIN con institución", admin, institucionA, escenario == periodoA ? 2 : 3),
                    new Caso("COORDINADOR", coordinador, null, escenario.clubes.size()),
                    new Caso("CONSULTA", consulta, null, escenario.clubes.size()),
                    new Caso("RESP_INSTITUCIONAL", responsable, null, escenario == periodoA ? 2 : 3),
                    new Caso("DOCENTE", docente, null, 1));
            for (Caso caso : casos) {
                String etiqueta = caso.nombre() + " en el período con " + escenario.clubes.size() + " clubes";
                List<ClubMatricula> actual = reporte.matricula(periodo, caso.institucionId(), null,
                        caso.usuario());
                List<ClubMatricula> anterior = caminoAnterior(periodo, caso.institucionId(), caso.usuario());

                assertThat(actual).as(etiqueta).hasSize(caso.clubes());
                assertThat(actual).as(etiqueta).isEqualTo(anterior);
                assertThat(actual).as(etiqueta)
                        .allSatisfy(m -> assertThat(m.conteos()).containsOnlyKeys(EstadoInscripcion.values()));

                InstitucionReporte institucion = apoyo.institucion(caso.institucionId(), caso.usuario());
                assertThat(reporte.documentoResumen(periodo.getNombre(), institucion, null, actual,
                        caso.usuario(), AHORA))
                        .as(etiqueta)
                        .isEqualTo(reporte.documentoResumen(periodo.getNombre(), institucion, null, anterior,
                                caso.usuario(), AHORA));
            }

            List<ClubMatricula> global = caminoAnterior(periodo, null, admin);
            for (EstadoInscripcion estado : EstadoInscripcion.values()) {
                assertThat(global.stream().mapToLong(m -> m.conteo(estado)).sum())
                        .as("El período con " + escenario.clubes.size() + " clubes tiene inscripciones " + estado)
                        .isPositive();
            }
            assertThat(global).anyMatch(m -> m.cursos().isEmpty() && m.conteo(EstadoInscripcion.FINALIZADA) > 0);
            assertThat(global).anyMatch(m -> !m.cursos().isEmpty()
                    && m.conteos().values().stream().allMatch(v -> v == 0L));
            assertThat(global).anyMatch(m -> m.cursos().stream().anyMatch(c -> c.inscritosActivos() > 0));
        }
    }

    @Test
    void elNumeroDeConsultasNoCreceConLosClubes() {
        Statistics estadisticas = estadisticas();
        long conTres = consultas(estadisticas, () -> reporte.resumen(FormatoReporte.XLSX, periodoA.id, null, null, admin));
        long conSeis = consultas(estadisticas, () -> reporte.resumen(FormatoReporte.XLSX, periodoB.id, null, null, admin));
        long responsableConSeis = consultas(estadisticas,
                () -> reporte.resumen(FormatoReporte.XLSX, periodoB.id, null, null, responsable));
        long docenteConSeis = consultas(estadisticas,
                () -> reporte.resumen(FormatoReporte.XLSX, periodoB.id, null, null, docente));
        System.out.println("B11 consultas del consolidado: ADMIN con 3 clubes=" + conTres + ", ADMIN con 6 clubes="
                + conSeis + ", RESP_INSTITUCIONAL con 6 clubes=" + responsableConSeis
                + ", DOCENTE con 6 clubes=" + docenteConSeis);

        assertThat(conSeis)
                .as("Consultas del consolidado con 3 clubes (" + conTres + ") y con 6 clubes (" + conSeis + ")")
                .isEqualTo(conTres);
        assertThat(conTres).isLessThanOrEqualTo(MAXIMO_CONSULTAS);
        assertThat(responsableConSeis).isLessThanOrEqualTo(MAXIMO_CONSULTAS);
        assertThat(docenteConSeis).isLessThanOrEqualTo(MAXIMO_CONSULTAS);
    }

    @Test
    void lasConsultasNativasEntranEnLaCuenta() {
        Statistics estadisticas = estadisticas();
        long nativas = consultas(estadisticas, () -> clubRepository.contarIntegrantesActivos(periodoA.clubes));
        assertThat(nativas).isEqualTo(1);
    }

    @Test
    void unResponsableNoRecibeConteosNiCursosDeClubesDeOtraInstitucion() {
        Long propio = periodoB.clubes.get(0);
        List<Long> ajenos = List.of(periodoB.clubes.get(2), periodoB.clubes.get(4), periodoB.clubes.get(5));

        assertThat(inscripcionService.contarPorClubYEstado(ajenos, responsable)).isEmpty();
        assertThat(cursoService.listarDeClubes(ajenos, responsable)).isEmpty();

        List<Long> mezclados = new ArrayList<>(ajenos);
        mezclados.add(propio);
        assertThat(inscripcionService.contarPorClubYEstado(mezclados, responsable)).containsOnlyKeys(propio);
        assertThat(cursoService.listarDeClubes(mezclados, responsable)).isNotEmpty()
                .allSatisfy(c -> assertThat(c.clubId()).isEqualTo(propio));
        assertThat(inscripcionService.contarPorClubYEstado(ajenos, admin)).containsOnlyKeys(periodoB.clubes.get(4),
                periodoB.clubes.get(5));
        assertThat(cursoService.listarDeClubes(ajenos, admin)).isNotEmpty();
    }

    @Test
    void unDocenteNoRecibeConteosNiCursosDeClubesDeOtroDocente() {
        Long propio = periodoB.clubes.get(0);
        List<Long> deOtroDocente = List.of(periodoB.clubes.get(1), periodoB.clubes.get(3));

        assertThat(inscripcionService.contarPorClubYEstado(deOtroDocente, docente)).isEmpty();
        assertThat(cursoService.listarDeClubes(deOtroDocente, docente)).isEmpty();

        List<Long> mezclados = new ArrayList<>(deOtroDocente);
        mezclados.add(propio);
        assertThat(inscripcionService.contarPorClubYEstado(mezclados, docente)).containsOnlyKeys(propio);
        assertThat(cursoService.listarDeClubes(mezclados, docente)).isNotEmpty()
                .allSatisfy(c -> assertThat(c.clubId()).isEqualTo(propio));
        assertThat(inscripcionService.contarPorClubYEstado(deOtroDocente, responsable))
                .containsOnlyKeys(deOtroDocente.toArray(Long[]::new));
        assertThat(cursoService.listarDeClubes(deOtroDocente, responsable)).isNotEmpty();
    }

    @Test
    void sinClubesNoSeConsultaLaBase() {
        Statistics estadisticas = estadisticas();
        assertThat(consultas(estadisticas, () -> inscripcionService.contarPorClubYEstado(List.of(), docente)))
                .isZero();
        assertThat(consultas(estadisticas, () -> cursoService.listarDeClubes(List.of(), docente))).isZero();
    }

    private List<ClubMatricula> caminoAnterior(PeriodoAcademico periodo, Long institucionId,
                                               UsuarioPrincipal usuario) {
        List<ClubResponse> clubes = todas(pagina -> clubService.listar(null, institucionId, periodo.getId(), null,
                pagina, ReporteMatriculaService.TAMANO_PAGINA, usuario));
        List<ClubMatricula> matricula = new ArrayList<>();
        for (ClubResponse club : clubes) {
            Map<EstadoInscripcion, Long> conteos = new EnumMap<>(EstadoInscripcion.class);
            for (EstadoInscripcion estado : EstadoInscripcion.values()) {
                conteos.put(estado, inscripcionService.listar(null, club.id(), null, null, estado, 0, 1, usuario)
                        .totalElementos());
            }
            List<CursoResponse> cursos = todas(pagina -> cursoService.listar(null, null, club.id(), null, null, null,
                    pagina, ReporteMatriculaService.TAMANO_PAGINA, usuario));
            matricula.add(new ClubMatricula(club, cursos, conteos));
        }
        return matricula;
    }

    private Long clubConCuatroEstados(Integer periodo, Long institucion, Long docenteId) {
        Long club = datos.club(institucion, periodo, docenteId, 12);
        Long cursoConInscritos = datos.curso(club, institucion, 6);
        datos.curso(club, institucion, 4);
        for (int i = 0; i < 3; i++) {
            Long estudiante = datos.estudianteAutorizado(institucion);
            datos.inscripcion(estudiante, club, institucion, periodo);
            inscribirEnCurso(estudiante, cursoConInscritos, club);
        }
        retirar(inscribir(club, institucion, periodo), institucion);
        retirar(inscribir(club, institucion, periodo), institucion);
        trasladar(inscribir(club, institucion, periodo));
        return club;
    }

    private Long clubCerradoSinCursos(Integer periodo, Long institucion, Long docenteId) {
        Long club = datos.club(institucion, periodo, docenteId, 10);
        inscribir(club, institucion, periodo);
        inscribir(club, institucion, periodo);
        retirar(inscribir(club, institucion, periodo), institucion);
        trasladar(inscribir(club, institucion, periodo));
        jdbc.update("""
                with contexto as (select set_config('tipi.motivo_cambio_estado', 'Cierre de prueba', true))
                update clubes set estado = 'CERRADO' from contexto where id = ?
                """, club);
        return club;
    }

    private Long clubSinInscripciones(Integer periodo, Long institucion, Long docenteId) {
        Long club = datos.club(institucion, periodo, docenteId, 8);
        datos.curso(club, institucion, 8);
        return club;
    }

    private Long clubActivoConCurso(Integer periodo, Long institucion, Long docenteId) {
        Long club = datos.club(institucion, periodo, docenteId, 10);
        Long curso = datos.curso(club, institucion, 5);
        for (int i = 0; i < 2; i++) {
            Long estudiante = datos.estudianteAutorizado(institucion);
            datos.inscripcion(estudiante, club, institucion, periodo);
            inscribirEnCurso(estudiante, curso, club);
        }
        return club;
    }

    private Long clubConTraslados(Integer periodo, Long institucion, Long docenteId) {
        Long club = datos.club(institucion, periodo, docenteId, 15);
        Long curso = datos.curso(club, institucion, 7);
        datos.curso(club, institucion, 3);
        Long estudiante = datos.estudianteAutorizado(institucion);
        datos.inscripcion(estudiante, club, institucion, periodo);
        inscribirEnCurso(estudiante, curso, club);
        trasladar(inscribir(club, institucion, periodo));
        trasladar(inscribir(club, institucion, periodo));
        return club;
    }

    private Long clubSinCursosConActivas(Integer periodo, Long institucion, Long docenteId) {
        Long club = datos.club(institucion, periodo, docenteId, 6);
        inscribir(club, institucion, periodo);
        retirar(inscribir(club, institucion, periodo), institucion);
        return club;
    }

    private Long inscribir(Long club, Long institucion, Integer periodo) {
        return datos.inscripcion(datos.estudianteAutorizado(institucion), club, institucion, periodo);
    }

    private void inscribirEnCurso(Long estudiante, Long curso, Long club) {
        jdbc.update("""
                insert into inscripciones_curso (estudiante_id, curso_id, club_id, fecha_ingreso)
                values (?, ?, ?, current_date - 5)
                """, estudiante, curso, club);
    }

    private void retirar(Long inscripcion, Long institucion) {
        Long solicitud = jdbc.queryForObject("""
                insert into solicitudes_retiro (inscripcion_id, institucion_id, motivo, solicitado_por)
                values (?, ?, 'Cambio de horario de la familia', ?) returning id
                """, Long.class, inscripcion, institucion, cuentaDocenteUno.id());
        jdbc.update("update inscripciones set estado = 'RETIRADA', fecha_retiro = current_date where id = ?",
                inscripcion);
        jdbc.update("""
                update solicitudes_retiro set estado = 'APROBADA', resuelto_por = ?, fecha_resolucion = now(),
                    fecha_retiro = current_date
                where id = ?
                """, responsableA.id(), solicitud);
    }

    private void trasladar(Long inscripcion) {
        jdbc.update("update inscripciones set estado = 'TRASLADADA', fecha_retiro = current_date where id = ?",
                inscripcion);
    }

    private UsuarioPrincipal principal(Cuenta cuenta) {
        return new UsuarioPrincipal(usuarioRepository.findById(cuenta.id()).orElseThrow());
    }

    private Statistics estadisticas() {
        Statistics estadisticas = emf.unwrap(SessionFactory.class).getStatistics();
        assertThat(estadisticas.isStatisticsEnabled()).isTrue();
        return estadisticas;
    }

    private static long consultas(Statistics estadisticas, Runnable accion) {
        estadisticas.clear();
        accion.run();
        return estadisticas.getPrepareStatementCount();
    }

    private static final class Escenario {

        private final Integer id;
        private final List<Long> clubes = new ArrayList<>();

        private Escenario(Integer id) {
            this.id = id;
        }
    }

    private record Caso(String nombre, UsuarioPrincipal usuario, Long institucionId, int clubes) {
    }
}
