package ec.edu.ups.tipi.arquitectura;

import ec.edu.ups.tipi.actividades.EstadoActividad;
import ec.edu.ups.tipi.certificados.EstadoCertificado;
import ec.edu.ups.tipi.clubes.ClubService;
import ec.edu.ups.tipi.clubes.EstadoClub;
import ec.edu.ups.tipi.cursos.CursoService;
import ec.edu.ups.tipi.cursos.EstadoCurso;
import ec.edu.ups.tipi.estudiantes.EstadoAutorizacion;
import ec.edu.ups.tipi.inscripciones.EstadoInscripcion;
import ec.edu.ups.tipi.inscripciones.EstadoInscripcionCurso;
import ec.edu.ups.tipi.inscripciones.EstadoSolicitud;
import ec.edu.ups.tipi.proyectos.EstadoProyecto;
import ec.edu.ups.tipi.respaldos.EstadoRespaldo;
import ec.edu.ups.tipi.retiros.EstadoRetiro;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

class DiagramasDeEstadosTest {

    private static final Path CARPETA = Path.of("..", "docs", "diagramas");
    private static final Pattern ESTADO = Pattern.compile("^state \"(\\w+)\" as (\\w+)$");
    private static final Pattern FLECHA = Pattern.compile("^(\\w+|\\[\\*]) -\\w*-*> (\\w+|\\[\\*])(?: : .+)?$");

    static Stream<Arguments> diagramas() {
        return Stream.of(
                Arguments.of("club", "", EstadoClub.class),
                Arguments.of("curso", "", EstadoCurso.class),
                Arguments.of("autorizacion", "", EstadoAutorizacion.class),
                Arguments.of("solicitud-inscripcion", "", EstadoSolicitud.class),
                Arguments.of("inscripcion", "club_", EstadoInscripcion.class),
                Arguments.of("inscripcion", "curso_", EstadoInscripcionCurso.class),
                Arguments.of("solicitud-retiro", "", EstadoRetiro.class),
                Arguments.of("actividad", "", EstadoActividad.class),
                Arguments.of("proyecto", "", EstadoProyecto.class),
                Arguments.of("certificado", "", EstadoCertificado.class),
                Arguments.of("respaldo", "", EstadoRespaldo.class));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("diagramas")
    void losEstadosDelDiagramaSonLosDelEnum(String entidad, String prefijo, Class<? extends Enum<?>> tipo) {
        Set<String> dibujados = estadosDibujados(entidad, prefijo);
        Set<String> reales = Arrays.stream(tipo.getEnumConstants()).map(Enum::name)
                .collect(Collectors.toCollection(TreeSet::new));

        assertSoftly(comprobacion -> {
            comprobacion.assertThat(diferencia(reales, dibujados))
                    .as("Estados de %s que faltan en %s", tipo.getSimpleName(), nombre(entidad)).isEmpty();
            comprobacion.assertThat(diferencia(dibujados, reales))
                    .as("Estados que sobran en %s porque no existen en %s", nombre(entidad), tipo.getSimpleName())
                    .isEmpty();
        });
    }

    @Test
    void cadaDiagramaDeEstadosTieneSuEnum() throws IOException {
        Set<String> comprobados = diagramas().map(argumentos -> "DAS-estados-" + argumentos.get()[0] + ".puml")
                .collect(Collectors.toCollection(TreeSet::new));
        try (Stream<Path> archivos = Files.list(CARPETA)) {
            Set<String> existentes = archivos.map(archivo -> archivo.getFileName().toString())
                    .filter(archivo -> archivo.startsWith("DAS-estados-") && archivo.endsWith(".puml"))
                    .collect(Collectors.toCollection(TreeSet::new));

            assertThat(existentes).as("Diagramas de estados en docs/diagramas").isEqualTo(comprobados);
        }
    }

    @Test
    void lasTransicionesDelClubSonLasDelServicio() throws ReflectiveOperationException {
        comprobarTransiciones("club", ClubService.class);
    }

    @Test
    void lasTransicionesDelCursoSonLasDelServicio() throws ReflectiveOperationException {
        comprobarTransiciones("curso", CursoService.class);
    }

    private static void comprobarTransiciones(String entidad, Class<?> servicio) throws ReflectiveOperationException {
        Field campo = servicio.getDeclaredField("TRANSICIONES");
        campo.setAccessible(true);
        Set<String> reales = new TreeSet<>();
        ((Map<?, ?>) campo.get(null)).forEach((desde, destinos) -> ((Collection<?>) destinos)
                .forEach(hasta -> reales.add(desde + " --> " + hasta)));
        Set<String> dibujadas = new TreeSet<>();
        for (Matcher flecha : flechas(entidad)) {
            if (!"[*]".equals(flecha.group(1)) && !"[*]".equals(flecha.group(2))) {
                dibujadas.add(flecha.group(1) + " --> " + flecha.group(2));
            }
        }

        assertSoftly(comprobacion -> {
            comprobacion.assertThat(diferencia(reales, dibujadas))
                    .as("Transiciones de %s que faltan en %s", servicio.getSimpleName(), nombre(entidad)).isEmpty();
            comprobacion.assertThat(diferencia(dibujadas, reales))
                    .as("Transiciones que sobran en %s porque %s no las permite", nombre(entidad),
                            servicio.getSimpleName()).isEmpty();
        });
    }

    private static Set<String> estadosDibujados(String entidad, String prefijo) {
        Set<String> estados = new TreeSet<>();
        for (String linea : lineas(entidad)) {
            Matcher estado = ESTADO.matcher(linea);
            if (estado.matches() && estado.group(2).startsWith(prefijo)) {
                estados.add(estado.group(1));
            }
        }
        for (Matcher flecha : flechas(entidad)) {
            Stream.of(flecha.group(1), flecha.group(2))
                    .filter(extremo -> !"[*]".equals(extremo) && extremo.startsWith(prefijo))
                    .forEach(extremo -> estados.add(extremo.substring(prefijo.length())));
        }
        return estados;
    }

    private static List<Matcher> flechas(String entidad) {
        return lineas(entidad).stream().map(FLECHA::matcher).filter(Matcher::matches).toList();
    }

    private static Set<String> diferencia(Set<String> desde, Set<String> menos) {
        Set<String> resultado = new TreeSet<>(desde);
        resultado.removeAll(menos);
        return resultado;
    }

    private static String nombre(String entidad) {
        return "docs/diagramas/DAS-estados-" + entidad + ".puml";
    }

    private static List<String> lineas(String entidad) {
        try {
            return Files.readAllLines(CARPETA.resolve("DAS-estados-" + entidad + ".puml")).stream()
                    .map(String::strip).toList();
        } catch (IOException excepcion) {
            throw new UncheckedIOException("No se pudo leer " + nombre(entidad), excepcion);
        }
    }
}
