package ec.edu.ups.tipi.arquitectura;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.properties.CanBeAnnotated;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.Entity;
import org.springframework.data.repository.Repository;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.RestController;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.core.domain.properties.CanBeAnnotated.Predicates.annotatedWith;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.nameEndingWith;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(packages = "ec.edu.ups.tipi", importOptions = ImportOption.DoNotIncludeTests.class)
class ArquitecturaTest {

    private static final DescribedPredicate<CanBeAnnotated> ENTIDAD = annotatedWith(Entity.class);
    private static final DescribedPredicate<JavaClass> CONTROLADORES =
            annotatedWith(RestController.class).<JavaClass>forSubtype().as("controladores");
    private static final DescribedPredicate<JavaClass> REPOSITORIOS =
            assignableTo(Repository.class).as("repositorios");
    private static final DescribedPredicate<JavaClass> SERVICIOS =
            annotatedWith(Service.class).<JavaClass>forSubtype().or(nameEndingWith("Service")).as("servicios");
    private static final DescribedPredicate<JavaClass> DTO = resideInAPackage("..dto..").as("DTO");

    @ArchTest
    static final ArchRule losRepositoriosNoDependenDeServiciosNiControladores = noClasses().that(REPOSITORIOS)
            .should().dependOnClassesThat(SERVICIOS.or(CONTROLADORES));

    @ArchTest
    static final ArchRule nadieDependeDeUnControlador = noClasses()
            .should().dependOnClassesThat(CONTROLADORES);

    @ArchTest
    static final ArchRule losDtoNoDependenDeRepositoriosNiServicios = noClasses().that(DTO)
            .should().dependOnClassesThat(REPOSITORIOS.or(SERVICIOS));

    @ArchTest
    static final ArchRule losControladoresNoDependenDeRepositorios = noClasses().that(CONTROLADORES)
            .should().dependOnClassesThat(REPOSITORIOS);

    @ArchTest
    static final ArchRule losServiciosNoDependenDeLaCapaWeb = noClasses().that(SERVICIOS)
            .should().dependOnClassesThat(
                    resideInAnyPackage("jakarta.servlet..", "org.springframework.web.bind.."));

    @ArchTest
    static final ArchRule losControladoresNoDevuelvenEntidades = methods()
            .that().areDeclaredInClassesThat(CONTROLADORES)
            .should().notHaveRawReturnType(ENTIDAD.<JavaClass>forSubtype());

    @ArchTest
    static final ArchRule losControladoresNoDevuelvenEntidadesDentroDeTiposGenericos = methods()
            .that().areDeclaredInClassesThat(CONTROLADORES)
            .should(noDevolverEntidadesEnSusTiposGenericos());

    @ArchTest
    static final ArchRule cadaControladorRestTerminaEnController = classes().that(CONTROLADORES)
            .should().haveSimpleNameEndingWith("Controller");

    @ArchTest
    static final ArchRule soloLosReportesUsanElInventarioDeRecursos = noClasses()
            .that().resideOutsideOfPackages("..tipi.recursos..", "..tipi.reportes..")
            .should().dependOnClassesThat().resideInAPackage("..tipi.recursos..");

    private static ArchCondition<JavaMethod> noDevolverEntidadesEnSusTiposGenericos() {
        return new ArchCondition<>("no devolver entidades dentro de sus tipos genéricos") {
            @Override
            public void check(JavaMethod metodo, ConditionEvents eventos) {
                metodo.getReturnType().getAllInvolvedRawTypes().stream()
                        .filter(ENTIDAD)
                        .forEach(entidad -> eventos.add(SimpleConditionEvent.violated(metodo,
                                metodo.getFullName() + " devuelve la entidad " + entidad.getName()
                                        + " en " + metodo.getSourceCodeLocation())));
            }
        };
    }
}
