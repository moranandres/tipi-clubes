package ec.edu.ups.tipi.arquitectura;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.library.plantuml.rules.PlantUmlArchCondition.Configuration.consideringOnlyDependenciesInAnyPackage;
import static com.tngtech.archunit.library.plantuml.rules.PlantUmlArchCondition.adhereToPlantUmlDiagram;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

@AnalyzeClasses(packages = "ec.edu.ups.tipi", importOptions = ImportOption.DoNotIncludeTests.class)
class DiagramaDeArquitecturaTest {

    private static final String PAQUETE_RAIZ = "ec.edu.ups.tipi";
    private static final String NOMBRE = "docs/diagramas/DAS-arquitectura-backend.puml";
    private static final Path DIAGRAMA = Path.of("..", "docs", "diagramas", "DAS-arquitectura-backend.puml");
    private static final Pattern COMPONENTE = Pattern.compile("^\\[(ARQ-\\d{2})[^]]*]\\s*(.*?)\\s+as\\s+(\\w+)$");
    private static final Pattern MODULO = Pattern.compile("<<\\.\\.tipi\\.(\\w+)\\.\\.>>");
    private static final Pattern FLECHA = Pattern.compile("^(\\w+)\\s+-+>\\s+(\\w+)$");

    @ArchTest
    static void ningunComponenteUsaAOtroSinUnaFlechaEnElDiagrama(JavaClasses clases) {
        classes().that().resideOutsideOfPackage(PAQUETE_RAIZ)
                .should(adhereToPlantUmlDiagram(DIAGRAMA,
                        consideringOnlyDependenciesInAnyPackage(PAQUETE_RAIZ + "..")))
                .because("cada dependencia entre componentes se dibuja en " + NOMBRE
                        + ": agregue la flecha que falta o quite la dependencia del código")
                .check(clases);
    }

    @ArchTest
    static void cadaModuloDelBackendApareceExactamenteUnaVez(JavaClasses clases) {
        List<String> dibujados = modulosDibujados();
        Set<String> repetidos = new TreeSet<>();
        Set<String> unicos = new TreeSet<>();
        dibujados.forEach(modulo -> {
            if (!unicos.add(modulo)) {
                repetidos.add(modulo);
            }
        });
        Set<String> reales = new TreeSet<>();
        clases.stream().map(DiagramaDeArquitecturaTest::moduloDe).filter(modulo -> !modulo.isEmpty())
                .forEach(reales::add);

        assertSoftly(comprobacion -> {
            comprobacion.assertThat(diferencia(reales, unicos))
                    .as("Módulos del código que faltan en %s", NOMBRE).isEmpty();
            comprobacion.assertThat(diferencia(unicos, reales))
                    .as("Módulos que sobran en %s porque no existen en el código", NOMBRE).isEmpty();
            comprobacion.assertThat(repetidos)
                    .as("Módulos que están en más de un componente de %s", NOMBRE).isEmpty();
        });
    }

    @ArchTest
    static void lasFlechasDelDiagramaSonLasDependenciasReales(JavaClasses clases) {
        Map<String, String> componentePorModulo = componentePorModulo();
        Set<String> reales = new TreeSet<>();
        for (JavaClass clase : clases) {
            String origen = componentePorModulo.get(moduloDe(clase));
            for (Dependency dependencia : clase.getDirectDependenciesFromSelf()) {
                String destino = componentePorModulo.get(moduloDe(dependencia.getTargetClass().getBaseComponentType()));
                if (origen != null && destino != null && !origen.equals(destino)) {
                    reales.add(origen + " --> " + destino);
                }
            }
        }
        List<String> dibujadas = flechasDibujadas();

        assertThat(dibujadas).as("Flechas de %s", NOMBRE).isNotEmpty().doesNotHaveDuplicates();
        assertSoftly(comprobacion -> {
            comprobacion.assertThat(diferencia(reales, new TreeSet<>(dibujadas)))
                    .as("Flechas que faltan en %s", NOMBRE).isEmpty();
            comprobacion.assertThat(diferencia(new TreeSet<>(dibujadas), reales))
                    .as("Flechas que sobran en %s porque el código no tiene esa dependencia", NOMBRE).isEmpty();
        });
    }

    private static String moduloDe(JavaClass clase) {
        String prefijo = PAQUETE_RAIZ + ".";
        String paquete = clase.getPackageName();
        return paquete.startsWith(prefijo) ? paquete.substring(prefijo.length()).split("\\.")[0] : "";
    }

    private static List<String> modulosDibujados() {
        List<String> modulos = new ArrayList<>();
        for (String linea : lineas()) {
            Matcher componente = COMPONENTE.matcher(linea);
            if (componente.matches()) {
                MODULO.matcher(componente.group(2)).results().forEach(modulo -> modulos.add(modulo.group(1)));
            }
        }
        return modulos;
    }

    private static Map<String, String> componentePorModulo() {
        Map<String, String> componentes = new TreeMap<>();
        for (String linea : lineas()) {
            Matcher componente = COMPONENTE.matcher(linea);
            if (componente.matches()) {
                MODULO.matcher(componente.group(2)).results()
                        .forEach(modulo -> componentes.put(modulo.group(1), componente.group(3)));
            }
        }
        return componentes;
    }

    private static List<String> flechasDibujadas() {
        List<String> flechas = new ArrayList<>();
        for (String linea : lineas()) {
            Matcher flecha = FLECHA.matcher(linea);
            if (flecha.matches()) {
                flechas.add(flecha.group(1) + " --> " + flecha.group(2));
            }
        }
        return flechas;
    }

    private static Set<String> diferencia(Set<String> desde, Set<String> menos) {
        Set<String> resultado = new TreeSet<>(desde);
        resultado.removeAll(menos);
        return resultado;
    }

    private static List<String> lineas() {
        try {
            return Files.readAllLines(DIAGRAMA).stream().map(String::strip).toList();
        } catch (IOException excepcion) {
            throw new UncheckedIOException("No se pudo leer " + NOMBRE, excepcion);
        }
    }
}
