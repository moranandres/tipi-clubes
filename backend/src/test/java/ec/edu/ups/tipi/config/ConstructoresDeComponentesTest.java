package ec.edu.ups.tipi.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.env.Profiles;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.Resource;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ConstructoresDeComponentesTest {

    private static final String PAQUETE = "ec.edu.ups.tipi";

    @Test
    void encuentraLosComponentesDeLaAplicacion() {
        assertThat(componentesDeLaAplicacion())
                .hasSizeGreaterThan(50)
                .contains(ValidacionConfiguracionProduccion.class, SecurityConfig.class, DataInitializer.class);
    }

    @Test
    void ningunComponenteDejaASpringSinSaberQueConstructorUsar() {
        List<String> ambiguos = componentesDeLaAplicacion().stream()
                .filter(ConstructoresDeComponentesTest::esAmbiguo)
                .map(Class::getName)
                .sorted()
                .toList();
        assertThat(ambiguos)
                .as("Componentes con más de un constructor y ninguno con @Autowired; Spring buscaría uno sin "
                        + "parámetros y fallaría con \"No default constructor found\"")
                .isEmpty();
    }

    @Test
    void detectaElCasoQueImpediaArrancarEnProduccion() {
        assertThat(esAmbiguo(ConDosConstructoresSinAutowired.class)).isTrue();
        assertThat(esAmbiguo(ConDosConstructoresYUnoAutowired.class)).isFalse();
        assertThat(esAmbiguo(ValidacionConfiguracionProduccion.class)).isFalse();
    }

    static boolean esAmbiguo(Class<?> clase) {
        List<Constructor<?>> constructores = Arrays.stream(clase.getDeclaredConstructors())
                .filter(constructor -> !constructor.isSynthetic())
                .toList();
        return constructores.size() > 1
                && constructores.stream().noneMatch(constructor -> constructor.isAnnotationPresent(Autowired.class));
    }

    private static List<Class<?>> componentesDeLaAplicacion() {
        ClassPathScanningCandidateComponentProvider escaner =
                new ClassPathScanningCandidateComponentProvider(false, new EntornoConTodosLosPerfiles());
        escaner.addIncludeFilter(new AnnotationTypeFilter(Component.class));
        Set<BeanDefinition> candidatos = escaner.findCandidateComponents(PAQUETE);
        return candidatos.stream()
                .filter(ConstructoresDeComponentesTest::esCodigoPrincipal)
                .<Class<?>>map(candidato -> ClassUtils.resolveClassName(candidato.getBeanClassName(),
                        ConstructoresDeComponentesTest.class.getClassLoader()))
                .toList();
    }

    private static boolean esCodigoPrincipal(BeanDefinition candidato) {
        Resource recurso = (Resource) candidato.getSource();
        if (recurso == null) {
            return true;
        }
        try {
            return !recurso.getURI().toString().contains("/test-classes/");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static class EntornoConTodosLosPerfiles extends StandardEnvironment {

        @Override
        public boolean acceptsProfiles(Profiles perfiles) {
            return true;
        }

        @Override
        public boolean matchesProfiles(String... perfiles) {
            return true;
        }
    }

    static class ConDosConstructoresSinAutowired {

        ConDosConstructoresSinAutowired(String valor) {
        }

        ConDosConstructoresSinAutowired(String valor, int otro) {
        }
    }

    static class ConDosConstructoresYUnoAutowired {

        @Autowired
        ConDosConstructoresYUnoAutowired(String valor) {
        }

        ConDosConstructoresYUnoAutowired(String valor, int otro) {
        }
    }
}
