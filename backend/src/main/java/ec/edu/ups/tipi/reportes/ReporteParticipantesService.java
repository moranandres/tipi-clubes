package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.clubes.dto.ClubResponse;
import ec.edu.ups.tipi.estudiantes.CursoEducativo;
import ec.edu.ups.tipi.inscripciones.ConteoParticipantes;
import ec.edu.ups.tipi.inscripciones.EstadoInscripcion;
import ec.edu.ups.tipi.inscripciones.InscripcionService;
import ec.edu.ups.tipi.reportes.AmbitoReportes.Ambito;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static ec.edu.ups.tipi.reportes.ApoyoReportes.ACCION;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.ENTIDAD;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.ZONA;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.datosAl;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.etiqueta;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.fila;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.generado;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.texto;

@Service
@RequiredArgsConstructor
public class ReporteParticipantesService {

    public static final String TITULO = "TIPI 3.0 · Reporte de participantes";
    public static final String TODOS_LOS_ESTADOS = "Todos los estados";
    public static final String NOTA_UNICOS = "Estudiantes únicos = personas distintas con alguna inscripción en los "
            + "clubes del período que no están en estado Planificado. Cada persona cuenta una vez en el total y en su "
            + "institución, y una vez en cada club.";
    public static final String NOTA_NIVEL = "El nivel y el curso educativo son los que el estudiante tiene "
            + "actualmente. En las tablas por institución y por club, las columnas de nivel cuentan estudiantes únicos.";

    private static final List<String> NIVELES = Arrays.stream(CursoEducativo.values()).map(CursoEducativo::getNivel)
            .distinct().toList();

    private final AmbitoReportes ambitos;
    private final InscripcionService inscripcionService;
    private final ApoyoReportes apoyo;
    private final AuditoriaService auditoria;

    public ArchivoReporte generar(FormatoReporte formato, Integer periodoId, Long institucionId, Long clubId,
                                  EstadoInscripcion estado, UsuarioPrincipal usuario) {
        Ambito ambito = ambitos.resolver(periodoId, institucionId, clubId, usuario);
        List<ConteoParticipantes> conteos = inscripcionService.contarParticipantes(
                ambito.clubesIniciados().stream().map(ClubResponse::id).toList(), estado, usuario);
        LocalDateTime ahora = LocalDateTime.now(ZONA);

        DocumentoReporte documento = documento(ambito, estado, conteos, usuario, ahora);
        byte[] contenido = apoyo.generar(documento, formato);
        String nombre = ambito.nombreArchivo("participantes", ahora, formato);

        auditoria.registrar(ACCION, ENTIDAD, ambito.clubId(), "reporte=PARTICIPANTES, formato=" + formato + ", "
                + ambito.filtrosAuditoria() + ", estado=" + (estado == null ? "todos" : estado.name())
                + ", archivo=" + nombre);
        return new ArchivoReporte(nombre, formato, contenido);
    }

    DocumentoReporte documento(Ambito ambito, EstadoInscripcion estado, List<ConteoParticipantes> conteos,
                               UsuarioPrincipal usuario, LocalDateTime ahora) {
        List<String> encabezado = List.of(
                "Período: " + texto(ambito.periodoNombre()),
                "Institución: " + ambito.institucion().etiqueta(),
                "Club: " + ambito.etiquetaClub(),
                "Estado de la inscripción: " + (estado == null ? TODOS_LOS_ESTADOS : etiqueta(estado)),
                datosAl(ahora),
                generado(usuario, ahora),
                NOTA_UNICOS,
                NOTA_NIVEL);

        Participantes total = participantes(conteos, null, null);
        List<List<Object>> porNivel = new ArrayList<>();
        for (String nivel : NIVELES) {
            porNivel.add(fila(nivel, total.inscripciones(nivel), total.estudiantes(nivel)));
        }
        porNivel.add(fila("Total", total.inscripciones(), total.estudiantes()));
        List<List<Object>> porCurso = total.cursos().entrySet().stream()
                .map(e -> fila(e.getKey().getNivel(), e.getKey().getEtiqueta(), e.getValue().inscripciones(),
                        e.getValue().estudiantes()))
                .toList();

        List<SeccionReporte> secciones = new ArrayList<>();
        secciones.add(new SeccionReporte("Totales", new TablaReporte(List.of(
                ColumnaReporte.numerica("Clubes", 1f),
                ColumnaReporte.numerica("Inscripciones", 1f),
                ColumnaReporte.numerica("Estudiantes únicos", 1f)),
                List.of(fila((long) ambito.clubesIniciados().size(), total.inscripciones(), total.estudiantes())))));
        secciones.add(new SeccionReporte("Por nivel educativo", new TablaReporte(List.of(
                ColumnaReporte.texto("Nivel educativo", 3f),
                ColumnaReporte.numerica("Inscripciones", 1.2f),
                ColumnaReporte.numerica("Estudiantes únicos", 1.2f)), porNivel)));
        secciones.add(new SeccionReporte("Por curso educativo", new TablaReporte(List.of(
                ColumnaReporte.texto("Nivel educativo", 3f),
                ColumnaReporte.texto("Curso educativo", 2f),
                ColumnaReporte.numerica("Inscripciones", 1.2f),
                ColumnaReporte.numerica("Estudiantes únicos", 1.2f)), porCurso)));
        if (ambito.porInstitucion()) {
            Map<Long, String> instituciones = new LinkedHashMap<>();
            ambito.clubesIniciados().forEach(c -> instituciones.putIfAbsent(c.institucionId(), c.institucionNombre()));
            List<List<Object>> filas = new ArrayList<>();
            instituciones.forEach((id, nombre) ->
                    filas.add(filaPorNiveles(fila(nombre), participantes(conteos, id, null))));
            secciones.add(new SeccionReporte("Por institución y nivel", new TablaReporte(
                    columnasPorNiveles(List.of(ColumnaReporte.texto("Institución", 3.2f))), filas)));
        }
        List<List<Object>> filasClub = new ArrayList<>();
        for (ClubResponse club : ambito.clubesIniciados()) {
            filasClub.add(filaPorNiveles(fila(club.institucionNombre(), club.nombre()),
                    participantes(conteos, null, club.id())));
        }
        secciones.add(new SeccionReporte("Por club y nivel", new TablaReporte(columnasPorNiveles(List.of(
                ColumnaReporte.texto("Institución", 2.6f),
                ColumnaReporte.texto("Club", 2.2f))), filasClub)));
        return new DocumentoReporte(TITULO, encabezado, secciones, ahora);
    }

    private static List<ColumnaReporte> columnasPorNiveles(List<ColumnaReporte> primeras) {
        List<ColumnaReporte> columnas = new ArrayList<>(primeras);
        NIVELES.forEach(nivel -> columnas.add(ColumnaReporte.numerica(nivel, 1.1f)));
        columnas.add(ColumnaReporte.numerica("Estudiantes únicos", 1.1f));
        columnas.add(ColumnaReporte.numerica("Inscripciones", 1.1f));
        return columnas;
    }

    private static List<Object> filaPorNiveles(List<Object> primeras, Participantes participantes) {
        List<Object> fila = new ArrayList<>(primeras);
        NIVELES.forEach(nivel -> fila.add(participantes.estudiantes(nivel)));
        fila.add(participantes.estudiantes());
        fila.add(participantes.inscripciones());
        return fila;
    }

    private static Participantes participantes(List<ConteoParticipantes> conteos, Long institucionId, Long clubId) {
        long inscripciones = 0;
        long estudiantes = 0;
        Map<CursoEducativo, ConteoParticipantes> cursos = new EnumMap<>(CursoEducativo.class);
        for (ConteoParticipantes c : conteos) {
            if (!Objects.equals(c.institucionId(), institucionId) || !Objects.equals(c.clubId(), clubId)) {
                continue;
            }
            if (c.curso() == null) {
                inscripciones = c.inscripciones();
                estudiantes = c.estudiantes();
            } else {
                cursos.put(c.curso(), c);
            }
        }
        return new Participantes(inscripciones, estudiantes, cursos);
    }

    private record Participantes(long inscripciones, long estudiantes,
                                 Map<CursoEducativo, ConteoParticipantes> cursos) {

        private long inscripciones(String nivel) {
            return cursos.values().stream().filter(c -> c.curso().getNivel().equals(nivel))
                    .mapToLong(ConteoParticipantes::inscripciones).sum();
        }

        private long estudiantes(String nivel) {
            return cursos.values().stream().filter(c -> c.curso().getNivel().equals(nivel))
                    .mapToLong(ConteoParticipantes::estudiantes).sum();
        }
    }
}
