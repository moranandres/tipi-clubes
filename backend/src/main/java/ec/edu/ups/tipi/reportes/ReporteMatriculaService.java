package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.clubes.ClubService;
import ec.edu.ups.tipi.clubes.dto.ClubResponse;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.cursos.CursoService;
import ec.edu.ups.tipi.cursos.dto.CursoResponse;
import ec.edu.ups.tipi.inscripciones.EstadoInscripcion;
import ec.edu.ups.tipi.inscripciones.InscripcionService;
import ec.edu.ups.tipi.inscripciones.dto.InscripcionCursoResponse;
import ec.edu.ups.tipi.inscripciones.dto.InscripcionResponse;
import ec.edu.ups.tipi.inscripciones.dto.InscripcionResumenResponse;
import ec.edu.ups.tipi.inscripciones.dto.InscripcionVista;
import ec.edu.ups.tipi.periodos.PeriodoAcademico;
import ec.edu.ups.tipi.periodos.PeriodoRepository;
import ec.edu.ups.tipi.reportes.ApoyoReportes.InstitucionReporte;
import ec.edu.ups.tipi.security.AlcanceInstitucional;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Collator;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import static ec.edu.ups.tipi.reportes.ApoyoReportes.ACCION;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.ENTIDAD;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.ES;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.SELLO;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.ZONA;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.etiqueta;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.fila;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.generado;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.slug;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.texto;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.todas;

@Service
@RequiredArgsConstructor
public class ReporteMatriculaService {

    public static final String TITULO_RESUMEN = "TIPI 3.0 · Reporte de matrícula y cupos";
    public static final String TITULO_CLUB = "TIPI 3.0 · Nómina del club";
    public static final String NOTA_OCUPACION = "Ocupación = integrantes activos / cupo máximo. Un club suspendido "
            + "o cerrado no ofrece cupos disponibles. Puede superar el 100 % si hubo sobrecupo autorizado.";
    public static final String TODAS_LAS_INSCRIPCIONES = "Todas las inscripciones";

    static final int TAMANO_PAGINA = 100;

    private final ClubService clubService;
    private final CursoService cursoService;
    private final InscripcionService inscripcionService;
    private final PeriodoRepository periodoRepository;
    private final AlcanceInstitucional alcance;
    private final ApoyoReportes apoyo;
    private final AuditoriaService auditoria;

    public ArchivoReporte resumen(FormatoReporte formato, Integer periodoId, Long institucionId,
                                  UsuarioPrincipal usuario) {
        if (institucionId != null) {
            alcance.verificar(usuario, institucionId);
        }
        PeriodoAcademico periodo = periodo(periodoId);
        List<ClubMatricula> matricula = matricula(periodo, institucionId, usuario);
        LocalDateTime ahora = LocalDateTime.now(ZONA);
        InstitucionReporte institucion = apoyo.institucion(institucionId, usuario);

        DocumentoReporte documento = documentoResumen(periodo.getNombre(), institucion, matricula, usuario, ahora);
        byte[] contenido = apoyo.generar(documento, formato);
        String nombre = "matricula_" + slug(periodo.getNombre()) + "_" + institucion.sufijoArchivo() + "_"
                + ahora.format(SELLO) + "." + formato.extension();

        auditoria.registrar(ACCION, ENTIDAD, null, "reporte=MATRICULA_RESUMEN, formato=" + formato
                + ", periodoId=" + periodo.getId()
                + ", institucionId=" + institucion.filtroAuditoria() + ", archivo=" + nombre);
        return new ArchivoReporte(nombre, formato, contenido);
    }

    public ArchivoReporte club(FormatoReporte formato, Long clubId, EstadoInscripcion estado,
                               UsuarioPrincipal usuario) {
        ClubResponse club = clubService.obtener(clubId, usuario);
        List<CursoResponse> cursos = cursosDelClub(club.id(), usuario);
        List<InscripcionVista> inscritos = todas(pagina -> inscripcionService.listar(null, club.id(), null, null,
                estado, pagina, TAMANO_PAGINA, usuario));
        LocalDateTime ahora = LocalDateTime.now(ZONA);

        DocumentoReporte documento = documentoClub(club, estado, cursos, inscritos, usuario, ahora);
        byte[] contenido = apoyo.generar(documento, formato);
        String nombre = "nomina-club_" + club.id()
                + (estado == null ? "" : "_" + estado.name().toLowerCase(Locale.ROOT))
                + "_" + ahora.format(SELLO) + "." + formato.extension();

        auditoria.registrar(ACCION, ENTIDAD, club.id(), "reporte=MATRICULA_CLUB, formato=" + formato
                + ", clubId=" + club.id() + ", estado=" + (estado == null ? "todas" : estado.name())
                + ", archivo=" + nombre);
        return new ArchivoReporte(nombre, formato, contenido);
    }

    List<ClubMatricula> matricula(PeriodoAcademico periodo, Long institucionId, UsuarioPrincipal usuario) {
        List<ClubResponse> clubes = todas(pagina -> clubService.listar(null, institucionId, periodo.getId(), null,
                pagina, TAMANO_PAGINA, usuario));
        List<Long> ids = clubes.stream().map(ClubResponse::id).toList();
        Map<Long, Map<EstadoInscripcion, Long>> conteosPorClub = inscripcionService.contarPorClubYEstado(ids, usuario);
        Map<Long, List<CursoResponse>> cursosPorClub = cursoService.listarDeClubes(ids, usuario).stream()
                .collect(Collectors.groupingBy(CursoResponse::clubId));
        List<ClubMatricula> matricula = new ArrayList<>();
        for (ClubResponse club : clubes) {
            Map<EstadoInscripcion, Long> delClub = conteosPorClub.getOrDefault(club.id(), Map.of());
            Map<EstadoInscripcion, Long> conteos = new EnumMap<>(EstadoInscripcion.class);
            for (EstadoInscripcion estado : EstadoInscripcion.values()) {
                conteos.put(estado, delClub.getOrDefault(estado, 0L));
            }
            matricula.add(new ClubMatricula(club, cursosPorClub.getOrDefault(club.id(), List.of()), conteos));
        }
        return matricula;
    }

    DocumentoReporte documentoResumen(String periodoNombre, InstitucionReporte institucion,
                                      List<ClubMatricula> matricula, UsuarioPrincipal usuario, LocalDateTime ahora) {
        List<String> encabezado = List.of(
                "Período: " + texto(periodoNombre),
                "Institución: " + institucion.etiqueta(),
                datosAl(ahora),
                generado(usuario, ahora),
                NOTA_OCUPACION);

        Collator collator = collator();
        List<ClubMatricula> ordenados = matricula.stream()
                .sorted(Comparator.comparing((ClubMatricula m) -> texto(m.club().institucionNombre()), collator)
                        .thenComparing(m -> texto(m.club().nombre()), collator)
                        .thenComparing(m -> m.club().id()))
                .toList();

        Acumulado total = new Acumulado();
        Map<String, Acumulado> porInstitucion = new LinkedHashMap<>();
        List<List<Object>> filasClubes = new ArrayList<>();
        List<List<Object>> filasCursos = new ArrayList<>();
        for (ClubMatricula m : ordenados) {
            ClubResponse c = m.club();
            total.agregar(m);
            porInstitucion.computeIfAbsent(texto(c.institucionNombre()), k -> new Acumulado()).agregar(m);
            long cupo = cupo(c.cupoMaximo());
            filasClubes.add(fila(c.institucionNombre(), c.nombre(), c.docenteNombre(), etiqueta(c.estado()), cupo,
                    c.integrantesActivos(), c.cuposDisponibles(), porcentaje(c.integrantesActivos(), cupo),
                    m.conteo(EstadoInscripcion.RETIRADA), m.conteo(EstadoInscripcion.TRASLADADA),
                    m.conteo(EstadoInscripcion.FINALIZADA)));
            for (CursoResponse curso : ordenarCursos(m.cursos())) {
                List<Object> fila = new ArrayList<>(fila(c.institucionNombre(), c.nombre()));
                fila.addAll(filaCurso(curso));
                filasCursos.add(fila);
            }
        }

        List<SeccionReporte> secciones = new ArrayList<>();
        secciones.add(new SeccionReporte("Totales", new TablaReporte(columnasAgregadas(false),
                List.of(total.fila(false, null)))));
        if (!institucion.soloDocente() && porInstitucion.size() > 1) {
            List<List<Object>> filas = new ArrayList<>();
            porInstitucion.forEach((nombre, acumulado) -> filas.add(acumulado.fila(true, nombre)));
            secciones.add(new SeccionReporte("Por institución", new TablaReporte(columnasAgregadas(true), filas)));
        }
        secciones.add(new SeccionReporte("Clubes", new TablaReporte(List.of(
                ColumnaReporte.texto("Institución", 2.6f),
                ColumnaReporte.texto("Club", 2.2f),
                ColumnaReporte.texto("Docente", 2f),
                ColumnaReporte.centrada("Estado", 1.1f),
                ColumnaReporte.numerica("Cupo máximo", 1f),
                ColumnaReporte.numerica("Integrantes activos", 1.1f),
                ColumnaReporte.numerica("Cupos disponibles", 1.1f),
                ColumnaReporte.numerica("% ocupación", 1.1f),
                ColumnaReporte.numerica("Retiradas", 1f),
                ColumnaReporte.numerica("Trasladadas", 1.1f),
                ColumnaReporte.numerica("Finalizadas", 1.1f)), filasClubes)));
        List<ColumnaReporte> columnasCursos = new ArrayList<>(List.of(
                ColumnaReporte.texto("Institución", 2.4f),
                ColumnaReporte.texto("Club", 2f)));
        columnasCursos.addAll(columnasCurso());
        secciones.add(new SeccionReporte("Cursos", new TablaReporte(columnasCursos, filasCursos)));
        return new DocumentoReporte(TITULO_RESUMEN, encabezado, secciones, ahora);
    }

    DocumentoReporte documentoClub(ClubResponse club, EstadoInscripcion estado, List<CursoResponse> cursos,
                                   List<InscripcionVista> inscritos, UsuarioPrincipal usuario, LocalDateTime ahora) {
        List<String> encabezado = List.of(
                "Club: " + texto(club.nombre()),
                "Institución: " + texto(club.institucionNombre()),
                "Docente: " + texto(club.docenteNombre()),
                "Período: " + texto(club.periodoNombre()),
                "Estado del club: " + texto(etiqueta(club.estado())),
                "Filtro de estado: " + (estado == null ? TODAS_LAS_INSCRIPCIONES : etiqueta(estado)),
                datosAl(ahora),
                generado(usuario, ahora));

        long cupo = cupo(club.cupoMaximo());
        List<List<Object>> cupos = List.of(
                fila("Cupo máximo", cupo),
                fila("Integrantes activos", club.integrantesActivos()),
                fila("Cupos disponibles", club.cuposDisponibles()),
                fila("% ocupación", porcentaje(club.integrantesActivos(), cupo)));

        List<List<Object>> filasCursos = new ArrayList<>();
        for (CursoResponse curso : ordenarCursos(cursos)) {
            filasCursos.add(filaCurso(curso));
        }

        return new DocumentoReporte(TITULO_CLUB, encabezado, List.of(
                new SeccionReporte("Cupos del club", new TablaReporte(List.of(
                        ColumnaReporte.texto("Indicador", 3f),
                        ColumnaReporte.numerica("Valor", 1.5f)), cupos)),
                new SeccionReporte("Cursos del club", new TablaReporte(columnasCurso(), filasCursos)),
                new SeccionReporte("Inscritos", tablaInscritos(inscritos))), ahora);
    }

    private TablaReporte tablaInscritos(List<InscripcionVista> inscritos) {
        boolean conNombres = !inscritos.isEmpty()
                && inscritos.stream().allMatch(i -> i instanceof InscripcionResponse);
        List<ColumnaReporte> columnas = new ArrayList<>();
        columnas.add(ColumnaReporte.centrada("Código", 1.2f));
        if (conNombres) {
            columnas.add(ColumnaReporte.texto("Apellidos", 2.2f));
            columnas.add(ColumnaReporte.texto("Nombres", 2.2f));
        }
        columnas.add(ColumnaReporte.texto("Curso educativo", 1.6f));
        columnas.add(ColumnaReporte.centrada("Fecha de ingreso", 1.1f));
        columnas.add(ColumnaReporte.centrada("Fecha de retiro", 1.1f));
        columnas.add(ColumnaReporte.centrada("Estado", 1f));
        columnas.add(ColumnaReporte.texto("Cursos", 3f));
        if (conNombres) {
            columnas.add(ColumnaReporte.centrada("Sobrecupo autorizado", 1.1f));
        }

        Collator collator = collator();
        List<List<Object>> filas = new ArrayList<>();
        if (conNombres) {
            List<InscripcionResponse> completas = inscritos.stream().map(InscripcionResponse.class::cast)
                    .sorted(Comparator.comparing((InscripcionResponse i) -> valor(i.estudianteApellidos()), collator)
                            .thenComparing(i -> valor(i.estudianteNombres()), collator)
                            .thenComparing(i -> valor(i.estudianteCodigo())))
                    .toList();
            for (InscripcionResponse i : completas) {
                List<Object> fila = new ArrayList<>(fila(i.estudianteCodigo(), i.estudianteApellidos(),
                        i.estudianteNombres()));
                fila.addAll(datosInscripcion(i.cursoEducativoEtiqueta(), i.fechaIngreso(), i.fechaRetiro(),
                        i.estado(), i.cursos()));
                fila.add(i.sobrecupoAutorizado() ? "Sí" : "No");
                filas.add(fila);
            }
        } else {
            List<InscripcionVista> ordenadas = inscritos.stream()
                    .sorted(Comparator.comparing(ReporteMatriculaService::codigo))
                    .toList();
            for (InscripcionVista vista : ordenadas) {
                List<Object> fila = new ArrayList<>();
                fila.add(codigo(vista));
                if (vista instanceof InscripcionResumenResponse r) {
                    fila.addAll(datosInscripcion(r.cursoEducativoEtiqueta(), r.fechaIngreso(), r.fechaRetiro(),
                            r.estado(), r.cursos()));
                } else if (vista instanceof InscripcionResponse i) {
                    fila.addAll(datosInscripcion(i.cursoEducativoEtiqueta(), i.fechaIngreso(), i.fechaRetiro(),
                            i.estado(), i.cursos()));
                }
                filas.add(fila);
            }
        }
        return new TablaReporte(columnas, filas);
    }

    private static List<Object> datosInscripcion(String cursoEducativo, LocalDate ingreso, LocalDate retiro,
                                                 EstadoInscripcion estado, List<InscripcionCursoResponse> cursos) {
        String cursosTexto = cursos == null || cursos.isEmpty() ? null : cursos.stream()
                .map(c -> texto(c.cursoNombre()) + " (" + texto(etiqueta(c.estado())) + ")")
                .collect(Collectors.joining("; "));
        return fila(cursoEducativo, ingreso, retiro, etiqueta(estado), cursosTexto);
    }

    private static String codigo(InscripcionVista vista) {
        if (vista instanceof InscripcionResponse i) {
            return valor(i.estudianteCodigo());
        }
        if (vista instanceof InscripcionResumenResponse r) {
            return valor(r.estudianteCodigo());
        }
        return "";
    }

    private List<CursoResponse> cursosDelClub(Long clubId, UsuarioPrincipal usuario) {
        return todas(pagina -> cursoService.listar(null, null, clubId, null, null, null, pagina, TAMANO_PAGINA,
                usuario));
    }

    private List<CursoResponse> ordenarCursos(List<CursoResponse> cursos) {
        Collator collator = collator();
        return cursos.stream()
                .sorted(Comparator.comparing(CursoResponse::fechaInicio, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(c -> valor(c.nombre()), collator))
                .toList();
    }

    private static List<ColumnaReporte> columnasCurso() {
        return List.of(
                ColumnaReporte.texto("Curso", 2.4f),
                ColumnaReporte.centrada("Nivel", 1.2f),
                ColumnaReporte.centrada("Modalidad", 1.1f),
                ColumnaReporte.centrada("Estado", 1.1f),
                ColumnaReporte.centrada("Fecha de inicio", 1.1f),
                ColumnaReporte.centrada("Fecha de fin", 1.1f),
                ColumnaReporte.numerica("Cupo máximo", 1f),
                ColumnaReporte.numerica("Inscritos activos", 1.1f),
                ColumnaReporte.numerica("Cupos disponibles", 1.1f),
                ColumnaReporte.numerica("% ocupación", 1.1f));
    }

    private static List<Object> filaCurso(CursoResponse curso) {
        long cupo = cupo(curso.cupoMaximo());
        return fila(curso.nombre(), etiqueta(curso.nivel()), etiqueta(curso.modalidad()), etiqueta(curso.estado()),
                curso.fechaInicio(), curso.fechaFin(), cupo, curso.inscritosActivos(), curso.cuposDisponibles(),
                porcentaje(curso.inscritosActivos(), cupo));
    }

    private List<ColumnaReporte> columnasAgregadas(boolean conInstitucion) {
        List<ColumnaReporte> columnas = new ArrayList<>();
        if (conInstitucion) {
            columnas.add(ColumnaReporte.texto("Institución", 3.2f));
        }
        columnas.add(ColumnaReporte.numerica("Clubes", 0.9f));
        columnas.add(ColumnaReporte.numerica("Cursos", 0.9f));
        columnas.add(ColumnaReporte.numerica("Cupo total de clubes", 1.1f));
        columnas.add(ColumnaReporte.numerica("Integrantes activos", 1.1f));
        columnas.add(ColumnaReporte.numerica("Cupos disponibles", 1.1f));
        columnas.add(ColumnaReporte.numerica("% ocupación", 1.1f));
        columnas.add(ColumnaReporte.numerica("Inscripciones activas", 1.1f));
        columnas.add(ColumnaReporte.numerica("Retiradas", 1f));
        columnas.add(ColumnaReporte.numerica("Trasladadas", 1.1f));
        columnas.add(ColumnaReporte.numerica("Finalizadas", 1.1f));
        return columnas;
    }

    private PeriodoAcademico periodo(Integer periodoId) {
        if (periodoId != null) {
            return periodoRepository.findById(periodoId).orElseThrow(() ->
                    new ApiException(HttpStatus.BAD_REQUEST, "El período académico indicado no existe."));
        }
        return periodoRepository.findByActivoTrue().orElseThrow(() ->
                new ApiException(HttpStatus.BAD_REQUEST,
                        "No hay un período académico activo; indique el período en «periodoId»."));
    }

    private static String datosAl(LocalDateTime ahora) {
        return "Datos al " + FormatoValores.fechaHora(ahora);
    }

    private static long cupo(Integer cupoMaximo) {
        return cupoMaximo == null ? 0L : cupoMaximo.longValue();
    }

    private static String valor(String texto) {
        return texto == null ? "" : texto;
    }

    private static Collator collator() {
        Collator collator = Collator.getInstance(ES);
        collator.setStrength(Collator.SECONDARY);
        return collator;
    }

    static Porcentaje porcentaje(long numerador, long denominador) {
        if (denominador <= 0) {
            return null;
        }
        return new Porcentaje(BigDecimal.valueOf(numerador).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(denominador), 1, RoundingMode.HALF_UP).doubleValue());
    }

    record ClubMatricula(ClubResponse club, List<CursoResponse> cursos, Map<EstadoInscripcion, Long> conteos) {

        long conteo(EstadoInscripcion estado) {
            return conteos.getOrDefault(estado, 0L);
        }
    }

    private static final class Acumulado {

        private long clubes;
        private long cursos;
        private long cupo;
        private long integrantes;
        private long disponibles;
        private long activas;
        private long retiradas;
        private long trasladadas;
        private long finalizadas;

        private void agregar(ClubMatricula m) {
            clubes++;
            cursos += m.cursos().size();
            cupo += cupo(m.club().cupoMaximo());
            integrantes += m.club().integrantesActivos();
            disponibles += m.club().cuposDisponibles();
            activas += m.conteo(EstadoInscripcion.ACTIVA);
            retiradas += m.conteo(EstadoInscripcion.RETIRADA);
            trasladadas += m.conteo(EstadoInscripcion.TRASLADADA);
            finalizadas += m.conteo(EstadoInscripcion.FINALIZADA);
        }

        private List<Object> fila(boolean conInstitucion, String institucion) {
            List<Object> fila = new ArrayList<>();
            if (conInstitucion) {
                fila.add(institucion);
            }
            fila.addAll(List.of(clubes, cursos, cupo, integrantes, disponibles));
            fila.add(porcentaje(integrantes, cupo));
            fila.addAll(List.of(activas, retiradas, trasladadas, finalizadas));
            return fila;
        }
    }
}
