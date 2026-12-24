package ec.edu.ups.tipi.arquitectura;

import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.ManyToOne;
import org.assertj.core.api.AbstractCollectionAssert;
import org.assertj.core.api.ObjectAssert;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.data.repository.Repository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static ec.edu.ups.tipi.arquitectura.DiagramaDeArquitecturaTest.diferencia;
import static ec.edu.ups.tipi.arquitectura.DiagramaDeArquitecturaTest.moduloDe;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

@AnalyzeClasses(packages = "ec.edu.ups.tipi", importOptions = ImportOption.DoNotIncludeTests.class)
class DiagramasDeDisenoTest {

    private static final Path CARPETA = Path.of("..", "docs", "diagramas");
    private static final Path MIGRACIONES = Path.of("src", "main", "resources", "db", "migration");
    private static final String CATALOGO = "DDS-casos-de-uso.csv";
    private static final String CABECERA =
            "caso;nombre;requerimientos;actores;componentes;escenario;descripción;resultado;diagrama de secuencia";
    private static final int REQUERIMIENTOS = 33;
    private static final int MAXIMO_DE_CLASES = 12;
    private static final int MAXIMO_DE_PARTICIPANTES = 8;

    private static final Set<String> METODOS_COMUNES = Set.of("equals", "hashCode", "toString", "values", "valueOf");
    private static final Map<String, String> ACTOR_POR_ROL = Map.of(
            "ADMIN", "Administrador",
            "COORDINADOR", "Coordinador TIPI 3.0",
            "CONSULTA", "Consulta",
            "RESP_INSTITUCIONAL", "Responsable Institucional",
            "DOCENTE", "Docente Coordinador");
    private static final String VISITANTE = "Visitante sin cuenta";
    private static final String SISTEMA = "Sistema";
    private static final String USUARIO_CON_CUENTA = "Usuario con cuenta";

    private static final Pattern CLASE = Pattern.compile("^(?:class|interface|enum) ([\\w.]+)(?: <<([^>]+)>>)?( \\{)?$");
    private static final Pattern RELACION = Pattern.compile(
            "^(\\w+) (?:\"[^\"]*\" )?(\\*?<?[-.]+(?:\\w+[-.]+)?>?) (?:\"[^\"]*\" )?(\\w+)(?: : (.+))?$");
    private static final Pattern PARTICIPANTE = Pattern.compile(
            "^(actor|participant|database) (?:\"([^\"]+)\" as )?(\\w+)$");
    private static final Pattern MENSAJE = Pattern.compile("^(\\w+) -> (\\w+) : (.+)$");
    private static final Pattern LLAMADA = Pattern.compile("^(\\w+)\\(.*\\)$");
    private static final Pattern PETICION = Pattern.compile("^(GET|POST|PUT|PATCH|DELETE) (/\\S*)$");
    private static final Pattern TRANSACCION = Pattern.compile("^group Transacción de (\\w+)\\.(\\w+)$");
    private static final Pattern OBJETO_DE_LA_BASE = Pattern.compile("\\b(?:trg|uq|ux|fn)_\\w+");
    private static final Pattern ROL = Pattern.compile("'([A-Z_]+)'");
    private static final Pattern ACTOR = Pattern.compile("^actor \"([^\"]+)\" as (\\w+)(?: <<abstracto>>)?$");
    private static final Pattern CASO = Pattern.compile("^usecase \"\\*\\*(CU-\\d{3})\\*\\*\\\\n([^\"]+)\" as (\\w+)$");
    private static final Pattern ASOCIACION = Pattern.compile("^(\\w+) --> (\\w+)$");
    private static final Pattern GENERALIZACION = Pattern.compile("^(\\w+) --\\|> (\\w+)$");

    @ArchTest
    static void cadaClaseSeDibujaUnaSolaVezEnSuComponente(JavaClasses clases) {
        Map<String, JavaClass> codigo = clasesPorComponente(clases);
        List<ClaseDibujada> propias = clasesPropias();
        Set<String> vistas = new TreeSet<>();
        Set<String> repetidas = new TreeSet<>();
        Set<String> inexistentes = new TreeSet<>();
        for (ClaseDibujada dibujada : propias) {
            if (!vistas.add(dibujada.clave())) {
                repetidas.add(dibujada.clave());
            }
            if (!codigo.containsKey(dibujada.clave())) {
                inexistentes.add(dibujada.clave() + " en " + dibujada.archivo());
            }
        }
        for (ClaseDibujada externa : clasesExternas()) {
            if (!codigo.containsKey(externa.clave())) {
                inexistentes.add(externa.clave() + " en " + externa.archivo());
            }
        }
        Set<String> obligatorias = codigo.entrySet().stream()
                .filter(entrada -> seDebeDibujar(entrada.getValue().reflect()))
                .map(Map.Entry::getKey)
                .collect(Collectors.toCollection(TreeSet::new));

        assertSoftly(comprobacion -> {
            comprobacion.assertThat(diferencia(obligatorias, vistas))
                    .as("Entidades, enum, controladores, servicios y repositorios que faltan en los diagramas "
                            + "DDS-clases de su componente").isEmpty();
            comprobacion.assertThat(inexistentes)
                    .as("Clases que sobran en los diagramas DDS-clases porque no existen en ese componente").isEmpty();
            comprobacion.assertThat(repetidas)
                    .as("Clases dibujadas como propias en más de un diagrama DDS-clases").isEmpty();
        });
    }

    @ArchTest
    static void losAtributosLosValoresYLosMetodosSonLosDelCodigo(JavaClasses clases) {
        Map<String, JavaClass> codigo = clasesPorComponente(clases);
        assertSoftly(comprobacion -> {
            for (ClaseDibujada dibujada : clasesPropias()) {
                if (!codigo.containsKey(dibujada.clave())) {
                    continue;
                }
                Class<?> clase = codigo.get(dibujada.clave()).reflect();
                String lugar = dibujada.nombre() + " de " + dibujada.archivo();
                if (esPersistente(clase)) {
                    comparar(comprobacion::assertThat, "Atributos", lugar, atributosDe(clase), dibujada.con('-'));
                } else {
                    comprobacion.assertThat(dibujada.con('-'))
                            .as("Atributos que sobran en %s: solo se dibujan los de las entidades", lugar).isEmpty();
                }
                if (clase.isEnum()) {
                    comprobacion.assertThat(dibujada.valores()).as("Valores del enum %s", lugar)
                            .containsExactlyElementsOf(valoresDe(clase));
                }
                comparar(comprobacion::assertThat, "Métodos públicos", lugar,
                        metodosDe(clase, true), dibujada.con('+'));
                comprobacion.assertThat(diferencia(dibujada.con('~'), metodosDe(clase, false)))
                        .as("Métodos de paquete que sobran en %s porque no existen en el código", lugar).isEmpty();
            }
        });
    }

    @ArchTest
    static void lasRelacionesDeLosDiagramasDeClasesSonLasDelCodigo(JavaClasses clases) {
        Map<String, JavaClass> codigo = clasesPorComponente(clases);
        Set<String> entidades = codigo.values().stream().map(JavaClass::reflect)
                .filter(clase -> clase.isAnnotationPresent(Entity.class)).map(Class::getSimpleName)
                .collect(Collectors.toCollection(TreeSet::new));
        assertSoftly(comprobacion -> {
            for (String archivo : archivos("DDS-clases-")) {
                List<ClaseDibujada> todas = clasesDe(archivo);
                Map<String, Class<?>> dibujadas = new HashMap<>();
                todas.stream().filter(clase -> codigo.containsKey(clase.clave()))
                        .forEach(clase -> dibujadas.put(clase.nombre(), codigo.get(clase.clave()).reflect()));
                Set<String> propias = todas.stream().filter(ClaseDibujada::propia).map(ClaseDibujada::nombre)
                        .collect(Collectors.toCollection(TreeSet::new));
                Set<String> flechas = relacionesDe(archivo);
                Set<String> reales = new TreeSet<>();
                propias.stream().filter(dibujadas::containsKey).forEach(nombre ->
                        reales.addAll(relacionesReales(nombre, dibujadas.get(nombre), flechas, entidades)));

                comparar(comprobacion::assertThat, "Relaciones", archivo, reales, flechas);
                if (!archivo.contains("-dominio")) {
                    comprobacion.assertThat(propias).as("Clases propias de %s: divida el diagrama", archivo)
                            .hasSizeLessThanOrEqualTo(MAXIMO_DE_CLASES);
                }
            }
        });
    }

    @ArchTest
    static void losMensajesDeLasSecuenciasSonLlamadasReales(JavaClasses clases) {
        Map<String, JavaClass> codigo = clasesPorNombre(clases);
        assertSoftly(comprobacion -> {
            for (Secuencia secuencia : secuencias()) {
                Set<String> inexistentes = new TreeSet<>(secuencia.clases());
                inexistentes.removeAll(codigo.keySet());
                comprobacion.assertThat(inexistentes)
                        .as("Participantes que sobran en %s porque no son una clase propia de los diagramas DDS-clases",
                                secuencia.archivo()).isEmpty();
                comprobacion.assertThat(secuencia.participantes())
                        .as("Participantes de %s: resuma los demás en una nota", secuencia.archivo())
                        .hasSizeLessThanOrEqualTo(MAXIMO_DE_PARTICIPANTES);
                comprobacion.assertThat(llamadasFalsas(secuencia, codigo))
                        .as("Mensajes que sobran en %s porque el código no hace esa llamada", secuencia.archivo())
                        .isEmpty();
            }
        });
    }

    @ArchTest
    static void lasPeticionesDeLasSecuenciasSonRutasReales(JavaClasses clases) {
        Map<String, JavaClass> codigo = clasesPorNombre(clases);
        Map<String, Caso> casos = casos();
        assertSoftly(comprobacion -> {
            for (Secuencia secuencia : secuencias()) {
                Caso caso = casos.get(secuencia.caso());
                List<Mensaje> peticiones = secuencia.mensajes().stream()
                        .filter(mensaje -> secuencia.esPortal(mensaje.origen()))
                        .filter(mensaje -> codigo.containsKey(mensaje.destino())).toList();
                comprobacion.assertThat(peticiones)
                        .as("Peticiones del portal a un controlador en %s", secuencia.archivo()).isNotEmpty();
                for (Mensaje peticion : peticiones) {
                    Method metodo = metodoDeLaRuta(codigo.get(peticion.destino()).reflect(), peticion.texto());
                    comprobacion.assertThat(metodo)
                            .as("«%s» no es una ruta de %s: corrija %s", peticion.texto(), peticion.destino(),
                                    secuencia.archivo()).isNotNull();
                    if (metodo == null || caso == null) {
                        continue;
                    }
                    Set<String> permitidos = actoresPermitidos(metodo);
                    comprobacion.assertThat(diferencia(permitidos, caso.actores()))
                            .as("Actores que faltan en %s de %s: pueden usar «%s»", caso.codigo(), CATALOGO,
                                    peticion.texto()).isEmpty();
                    if (!permitidos.isEmpty()) {
                        comprobacion.assertThat(diferencia(secuencia.actores(), permitidos))
                                .as("Actores de %s que no pueden usar «%s»", secuencia.archivo(), peticion.texto())
                                .isEmpty();
                    }
                }
            }
        });
    }

    @ArchTest
    static void lasTransaccionesYLasReglasDeLaBaseExisten(JavaClasses clases) {
        Map<String, JavaClass> codigo = clasesPorNombre(clases);
        String migraciones = textoDeLasMigraciones();
        assertSoftly(comprobacion -> {
            for (Secuencia secuencia : secuencias()) {
                Set<String> transacciones = new TreeSet<>();
                Set<String> objetos = new TreeSet<>();
                for (String linea : secuencia.lineas()) {
                    Matcher transaccion = TRANSACCION.matcher(linea);
                    if (transaccion.matches()
                            && !abreTransaccion(codigo.get(transaccion.group(1)), transaccion.group(2))) {
                        transacciones.add(transaccion.group(1) + "." + transaccion.group(2));
                    }
                    OBJETO_DE_LA_BASE.matcher(linea.replace("\\n", " ")).results().map(MatchResult::group)
                            .filter(objeto -> !Pattern.compile("\\b" + objeto + "\\b").matcher(migraciones).find())
                            .forEach(objetos::add);
                }
                comprobacion.assertThat(transacciones)
                        .as("Transacciones que sobran en %s porque el método no lleva @Transactional",
                                secuencia.archivo()).isEmpty();
                comprobacion.assertThat(objetos)
                        .as("Disparadores o restricciones que sobran en %s porque no están en las migraciones",
                                secuencia.archivo()).isEmpty();
            }
        });
    }

    @ArchTest
    static void elCatalogoCubreLosRequerimientos(JavaClasses clases) {
        List<String> lineas = lineasDe(CATALOGO);
        assertThat(lineas.get(0)).as("Cabecera de %s", CATALOGO).isEqualTo(CABECERA);

        Map<String, Caso> casos = casos();
        Set<String> esperados = IntStream.rangeClosed(1, REQUERIMIENTOS).mapToObj("RF-%02d"::formatted)
                .collect(Collectors.toCollection(TreeSet::new));
        Set<String> cubiertos = casos.values().stream().flatMap(caso -> caso.requerimientos().stream())
                .collect(Collectors.toCollection(TreeSet::new));
        Set<String> actores = new TreeSet<>(ACTOR_POR_ROL.values());
        actores.addAll(List.of(VISITANTE, SISTEMA));
        Set<String> componentes = new TreeSet<>(componentePorModulo().values());

        assertSoftly(comprobacion -> {
            comprobacion.assertThat(diferencia(esperados, cubiertos))
                    .as("Requerimientos sin ningún caso de uso en %s", CATALOGO).isEmpty();
            comprobacion.assertThat(diferencia(cubiertos, esperados))
                    .as("Requerimientos que sobran en %s", CATALOGO).isEmpty();
            for (Caso caso : casos.values()) {
                List<String> consecutivos = IntStream.rangeClosed(1, caso.escenarios().size())
                        .mapToObj(numero -> caso.codigo() + "-EE-" + numero).toList();
                comprobacion.assertThat(caso.escenarios())
                        .as("Escenarios de %s en %s: empiezan en EE-1 y no se repiten", caso.codigo(), CATALOGO)
                        .containsExactlyElementsOf(consecutivos);
                comprobacion.assertThat(caso.variantes())
                        .as("Nombre, requerimientos, actores y componentes de %s en %s: iguales en todas sus filas",
                                caso.codigo(), CATALOGO).hasSize(1);
                comprobacion.assertThat(diferencia(caso.actores(), actores))
                        .as("Actores de %s que no existen, en %s", caso.codigo(), CATALOGO).isEmpty();
                comprobacion.assertThat(diferencia(caso.componentes(), componentes))
                        .as("Componentes de %s que no existen, en %s", caso.codigo(), CATALOGO).isEmpty();
            }
        });
    }

    @ArchTest
    static void cadaCasoEstaEnUnSoloDiagramaDeCasosDeUso(JavaClasses clases) {
        Map<String, Caso> casos = casos();
        Map<String, List<String>> diagramasPorCaso = new TreeMap<>();
        assertSoftly(comprobacion -> {
            for (String archivo : archivos("DDS-casos-de-uso-")) {
                Map<String, Set<String>> actoresPorAlias = actoresPorAlias(archivo);
                Map<String, Set<String>> actoresPorCaso = actoresPorCaso(archivo, actoresPorAlias);
                for (String linea : lineasDe(archivo)) {
                    Matcher dibujado = CASO.matcher(linea);
                    if (!dibujado.matches()) {
                        continue;
                    }
                    String codigo = dibujado.group(1);
                    diagramasPorCaso.computeIfAbsent(codigo, clave -> new ArrayList<>()).add(archivo);
                    Caso caso = casos.get(codigo);
                    if (caso != null) {
                        comprobacion.assertThat(dibujado.group(2).replace("\\n", " "))
                                .as("Nombre de %s en %s, comparado con %s", codigo, archivo, CATALOGO)
                                .isEqualTo(caso.nombre());
                        comparar(comprobacion::assertThat, "Actores de " + codigo, archivo, caso.actores(),
                                actoresPorCaso.getOrDefault(dibujado.group(3), Set.of()));
                    }
                }
            }
            comparar(comprobacion::assertThat, "Casos de uso", "los diagramas DDS-casos-de-uso",
                    casos.keySet(), diagramasPorCaso.keySet());
            diagramasPorCaso.forEach((codigo, diagramas) -> comprobacion.assertThat(diagramas)
                    .as("Diagramas de casos de uso que contienen %s: debe ser uno", codigo).hasSize(1));
        });
    }

    @ArchTest
    static void cadaSecuenciaEstaEnElCatalogo(JavaClasses clases) {
        Map<String, Caso> casos = casos();
        Map<String, String> catalogadas = new TreeMap<>();
        casos.values().forEach(caso -> catalogadas.putAll(caso.secuencias()));
        Set<String> principales = casos.keySet().stream().map(codigo -> codigo + "-EE-1")
                .collect(Collectors.toCollection(TreeSet::new));

        assertSoftly(comprobacion -> {
            comparar(comprobacion::assertThat, "Archivos de secuencia", "la columna de secuencias de " + CATALOGO,
                    new TreeSet<>(archivos("DDS-secuencia-")), new TreeSet<>(catalogadas.values()));
            comprobacion.assertThat(diferencia(principales, catalogadas.keySet()))
                    .as("Escenarios principales sin diagrama de secuencia en %s", CATALOGO).isEmpty();
            catalogadas.forEach((escenario, archivo) -> comprobacion.assertThat(archivo)
                    .as("Diagrama de secuencia de %s en %s", escenario, CATALOGO)
                    .isEqualTo("DDS-secuencia-" + escenario + ".puml"));
            for (Secuencia secuencia : secuencias()) {
                Caso caso = casos.get(secuencia.caso());
                comprobacion.assertThat(caso).as("Caso de %s en %s", secuencia.archivo(), CATALOGO).isNotNull();
                if (caso != null) {
                    comprobacion.assertThat(secuencia.titulo())
                            .as("Título de %s, comparado con el nombre de %s", secuencia.archivo(), CATALOGO)
                            .startsWith("DDS - " + secuencia.escenario() + " " + caso.nombre() + ": ");
                }
            }
        });
    }

    private static void comparar(Comprobador comprobador, String que, String donde, Set<String> esperado,
                                 Set<String> dibujado) {
        comprobador.que(diferencia(esperado, dibujado)).as("%s que faltan en %s", que, donde).isEmpty();
        comprobador.que(diferencia(dibujado, esperado))
                .as("%s que sobran en %s porque no existen", que, donde).isEmpty();
    }

    private static Map<String, String> componentePorModulo() {
        Map<String, String> componentes = new TreeMap<>();
        for (String linea : DiagramaDeArquitecturaTest.lineas()) {
            Matcher componente = DiagramaDeArquitecturaTest.COMPONENTE.matcher(linea);
            if (componente.matches()) {
                DiagramaDeArquitecturaTest.MODULO.matcher(componente.group(2)).results()
                        .forEach(modulo -> componentes.put(modulo.group(1), componente.group(1)));
            }
        }
        return componentes;
    }

    private static Map<String, JavaClass> clasesPorComponente(JavaClasses clases) {
        Map<String, String> componentes = componentePorModulo();
        Map<String, JavaClass> resultado = new TreeMap<>();
        for (JavaClass clase : clases) {
            String componente = componentes.get(moduloDe(clase));
            if (componente != null && !clase.isAnonymousClass() && !clase.getPackageName().endsWith(".dto")) {
                resultado.put(componente + " " + nombreDe(clase), clase);
            }
        }
        return resultado;
    }

    private static Map<String, JavaClass> clasesPorNombre(JavaClasses clases) {
        Map<String, JavaClass> codigo = clasesPorComponente(clases);
        Map<String, JavaClass> resultado = new TreeMap<>();
        clasesPropias().stream().filter(dibujada -> codigo.containsKey(dibujada.clave()))
                .forEach(dibujada -> resultado.put(dibujada.nombre(), codigo.get(dibujada.clave())));
        return resultado;
    }

    private static String nombreDe(JavaClass clase) {
        String paquete = clase.getPackageName() + ".";
        return clase.getName().substring(paquete.length()).replace('$', '.');
    }

    private static boolean seDebeDibujar(Class<?> clase) {
        return esPersistente(clase) || clase.isEnum()
                || AnnotatedElementUtils.hasAnnotation(clase, RestController.class)
                || AnnotatedElementUtils.hasAnnotation(clase, Service.class)
                || AnnotatedElementUtils.hasAnnotation(clase, org.springframework.stereotype.Repository.class)
                || Repository.class.isAssignableFrom(clase);
    }

    private static boolean esPersistente(Class<?> clase) {
        return clase.isAnnotationPresent(Entity.class) || clase.isAnnotationPresent(Embeddable.class);
    }

    private static List<Field> camposDe(Class<?> clase) {
        return Arrays.stream(clase.getDeclaredFields())
                .filter(campo -> !campo.isSynthetic() && !Modifier.isStatic(campo.getModifiers())).toList();
    }

    private static Set<String> atributosDe(Class<?> clase) {
        return camposDe(clase).stream().map(campo -> campo.getName() + ": " + tipo(campo.getGenericType()))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static List<String> valoresDe(Class<?> clase) {
        return Arrays.stream(clase.getEnumConstants()).map(valor -> ((Enum<?>) valor).name()).toList();
    }

    private static Set<String> metodosDe(Class<?> clase, boolean publicos) {
        return Arrays.stream(clase.getDeclaredMethods())
                .filter(metodo -> !metodo.isSynthetic() && !Modifier.isPrivate(metodo.getModifiers()))
                .filter(metodo -> Modifier.isPublic(metodo.getModifiers()) == publicos)
                .filter(metodo -> !METODOS_COMUNES.contains(metodo.getName()))
                .filter(metodo -> !esDeAcceso(clase, metodo))
                .map(DiagramasDeDisenoTest::firma)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static boolean esDeAcceso(Class<?> clase, Method metodo) {
        Matcher acceso = Pattern.compile("^(?:get|set|is)([A-Z]\\w*)$").matcher(metodo.getName());
        return acceso.matches() && camposDe(clase).stream()
                .anyMatch(campo -> campo.getName().equalsIgnoreCase(acceso.group(1)));
    }

    private static String firma(Method metodo) {
        return metodo.getName() + Arrays.stream(metodo.getParameters())
                .map(parametro -> parametro.getName() + ": " + tipo(parametro.getParameterizedType()))
                .collect(Collectors.joining(", ", "(", "): ")) + tipo(metodo.getGenericReturnType());
    }

    private static String tipo(Type tipo) {
        if (tipo instanceof Class<?> clase) {
            return clase.isArray() ? tipo(clase.getComponentType()) + "[]" : clase.getSimpleName();
        }
        if (tipo instanceof ParameterizedType generico) {
            return Arrays.stream(generico.getActualTypeArguments()).map(DiagramasDeDisenoTest::tipo)
                    .collect(Collectors.joining(", ", tipo(generico.getRawType()) + "<", ">"));
        }
        if (tipo instanceof WildcardType comodin) {
            Type limite = comodin.getUpperBounds()[0];
            return limite == Object.class ? "?" : "? extends " + tipo(limite);
        }
        return tipo.getTypeName();
    }

    private static Set<String> relacionesDe(String archivo) {
        Set<String> relaciones = new TreeSet<>();
        for (String linea : lineasDe(archivo)) {
            Matcher relacion = RELACION.matcher(linea);
            if (!relacion.matches() || relacion.group(2).contains("[")) {
                continue;
            }
            String flecha = relacion.group(2);
            boolean invertida = flecha.startsWith("<");
            String origen = relacion.group(invertida ? 3 : 1);
            String destino = relacion.group(invertida ? 1 : 3);
            String trazo = flecha.contains(".") ? " ..> " : " --> ";
            String campos = relacion.group(4);
            for (String campo : campos == null ? List.of("") : List.of(campos.split("\\\\n"))) {
                relaciones.add(origen + trazo + destino + (campo.isEmpty() ? "" : " : " + campo));
            }
        }
        return relaciones;
    }

    private static Set<String> relacionesReales(String nombre, Class<?> clase, Set<String> dibujadas,
                                                Set<String> entidades) {
        Set<String> reales = new TreeSet<>();
        Set<String> asociaciones = camposDe(clase).stream()
                .filter(campo -> campo.isAnnotationPresent(ManyToOne.class)).map(campo -> campo.getName() + "Id")
                .collect(Collectors.toCollection(TreeSet::new));
        for (Field campo : camposDe(clase)) {
            if (!esPersistente(clase)) {
                if (campo.getType().getName().startsWith("ec.edu.ups.tipi.") && !campo.getType().isRecord()
                        && !campo.getType().isEnum() && !clase.isEnum()) {
                    reales.add(nombre + " --> " + campo.getType().getSimpleName());
                }
            } else if (campo.isAnnotationPresent(ManyToOne.class)) {
                reales.add(nombre + " --> " + campo.getType().getSimpleName() + " : " + campo.getName());
            } else if (campo.isAnnotationPresent(ElementCollection.class)
                    && campo.getGenericType() instanceof ParameterizedType coleccion
                    && coleccion.getActualTypeArguments()[0] instanceof Class<?> elemento
                    && esPersistente(elemento)) {
                reales.add(nombre + " --> " + elemento.getSimpleName() + " : " + campo.getName());
            } else if (campo.getName().matches("\\w+Ids?") && !asociaciones.contains(campo.getName())) {
                String referida = entidadReferida(campo.getName());
                if (entidades.contains(referida)) {
                    reales.add(nombre + " ..> " + referida + " : " + campo.getName());
                    continue;
                }
                dibujadas.stream().filter(relacion -> relacion.startsWith(nombre + " ..> ")
                        && relacion.endsWith(" : " + campo.getName())).forEach(reales::add);
            }
        }
        return reales;
    }

    private static String entidadReferida(String campo) {
        String nombre = campo.replaceAll("Ids?$", "");
        return Character.toUpperCase(nombre.charAt(0)) + nombre.substring(1);
    }

    private static List<String> llamadasFalsas(Secuencia secuencia, Map<String, JavaClass> codigo) {
        Map<String, String> metodoEnCurso = new HashMap<>();
        List<String> falsas = new ArrayList<>();
        for (Mensaje mensaje : secuencia.mensajes()) {
            JavaClass origen = codigo.get(mensaje.origen());
            JavaClass destino = codigo.get(mensaje.destino());
            if (destino == null) {
                continue;
            }
            if (origen == null) {
                Method ruta = metodoDeLaRuta(destino.reflect(), mensaje.texto());
                if (ruta != null) {
                    metodoEnCurso.put(mensaje.destino(), ruta.getName());
                }
                continue;
            }
            Matcher llamada = LLAMADA.matcher(mensaje.texto());
            if (!llamada.matches() || !llama(origen, metodoEnCurso.get(mensaje.origen()), destino, llamada.group(1))) {
                falsas.add(mensaje.origen() + " -> " + mensaje.destino() + " : " + mensaje.texto()
                        + (metodoEnCurso.containsKey(mensaje.origen())
                        ? ", desde " + mensaje.origen() + "." + metodoEnCurso.get(mensaje.origen()) : ""));
            } else {
                metodoEnCurso.put(mensaje.destino(), llamada.group(1));
            }
        }
        return falsas;
    }

    private static boolean llama(JavaClass origen, String desde, JavaClass destino, String metodo) {
        Deque<JavaCodeUnit> pendientes = new ArrayDeque<>();
        Set<JavaCodeUnit> revisados = new LinkedHashSet<>();
        origen.getCodeUnits().stream().filter(unidad -> desde == null || unidad.getName().equals(desde))
                .forEach(pendientes::add);
        while (!pendientes.isEmpty()) {
            JavaCodeUnit unidad = pendientes.pop();
            if (!revisados.add(unidad)) {
                continue;
            }
            List<JavaAccess<?>> accesos = new ArrayList<>(unidad.getMethodCallsFromSelf());
            accesos.addAll(unidad.getMethodReferencesFromSelf());
            for (JavaAccess<?> acceso : accesos) {
                if (acceso.getTargetOwner().equals(destino) && acceso.getTarget().getName().equals(metodo)) {
                    return true;
                }
                if (acceso.getTargetOwner().equals(origen)) {
                    origen.getCodeUnits().stream()
                            .filter(propia -> propia.getFullName().equals(acceso.getTarget().getFullName()))
                            .forEach(pendientes::add);
                }
            }
        }
        return false;
    }

    private static Method metodoDeLaRuta(Class<?> controlador, String texto) {
        Matcher peticion = PETICION.matcher(texto);
        if (!peticion.matches()) {
            return null;
        }
        String base = ruta(AnnotatedElementUtils.findMergedAnnotation(controlador, RequestMapping.class));
        return Arrays.stream(controlador.getDeclaredMethods()).filter(metodo -> {
            RequestMapping mapeo = AnnotatedElementUtils.findMergedAnnotation(metodo, RequestMapping.class);
            return mapeo != null && mapeo.method()[0].name().equals(peticion.group(1))
                    && (base + ruta(mapeo)).equals(peticion.group(2));
        }).findFirst().orElse(null);
    }

    private static String ruta(RequestMapping mapeo) {
        return mapeo == null || mapeo.path().length == 0 ? "" : mapeo.path()[0];
    }

    private static Set<String> actoresPermitidos(Method metodo) {
        PreAuthorize permiso = AnnotatedElementUtils.findMergedAnnotation(metodo, PreAuthorize.class);
        if (permiso == null) {
            permiso = AnnotatedElementUtils.findMergedAnnotation(metodo.getDeclaringClass(), PreAuthorize.class);
        }
        return permiso == null ? Set.of() : ROL.matcher(permiso.value()).results()
                .map(rol -> ACTOR_POR_ROL.getOrDefault(rol.group(1), rol.group(1)))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static boolean abreTransaccion(JavaClass clase, String metodo) {
        return clase != null && Arrays.stream(clase.reflect().getDeclaredMethods())
                .filter(declarado -> declarado.getName().equals(metodo))
                .anyMatch(declarado -> AnnotatedElementUtils.hasAnnotation(declarado, Transactional.class)
                        || AnnotatedElementUtils.hasAnnotation(declarado.getDeclaringClass(), Transactional.class));
    }

    private static String textoDeLasMigraciones() {
        try (Stream<Path> archivos = Files.list(MIGRACIONES)) {
            StringBuilder texto = new StringBuilder();
            for (Path archivo : archivos.toList()) {
                texto.append(Files.readString(archivo)).append('\n');
            }
            return texto.toString();
        } catch (IOException excepcion) {
            throw new UncheckedIOException("No se pudieron leer las migraciones", excepcion);
        }
    }

    private static Map<String, Set<String>> actoresPorAlias(String archivo) {
        Map<String, Set<String>> actores = new HashMap<>();
        for (String linea : lineasDe(archivo)) {
            Matcher actor = ACTOR.matcher(linea);
            Matcher generalizacion = GENERALIZACION.matcher(linea);
            if (actor.matches()) {
                boolean abstracto = linea.endsWith("<<abstracto>>");
                actores.put(actor.group(2), abstracto ? new TreeSet<>() : actoresDe(actor.group(1)));
                if (nombreEnUnaLinea(actor.group(1)).equals(USUARIO_CON_CUENTA)) {
                    actores.put(actor.group(2), actoresDe(actor.group(1)));
                }
            } else if (generalizacion.matches()) {
                actores.get(generalizacion.group(2)).addAll(actores.get(generalizacion.group(1)));
            }
        }
        return actores;
    }

    private static Map<String, Set<String>> actoresPorCaso(String archivo, Map<String, Set<String>> actores) {
        Map<String, Set<String>> resultado = new HashMap<>();
        for (String linea : lineasDe(archivo)) {
            Matcher asociacion = ASOCIACION.matcher(linea);
            if (asociacion.matches()) {
                resultado.computeIfAbsent(asociacion.group(2), clave -> new TreeSet<>())
                        .addAll(actores.getOrDefault(asociacion.group(1), Set.of(asociacion.group(1))));
            }
        }
        return resultado;
    }

    private static Set<String> actoresDe(String etiqueta) {
        String nombre = nombreEnUnaLinea(etiqueta);
        return nombre.equals(USUARIO_CON_CUENTA)
                ? new TreeSet<>(ACTOR_POR_ROL.values()) : new TreeSet<>(Set.of(nombre));
    }

    private static String nombreEnUnaLinea(String etiqueta) {
        return etiqueta.replace("\\n", " ");
    }

    private static Map<String, Caso> casos() {
        Map<String, Caso> casos = new LinkedHashMap<>();
        for (String linea : lineasDe(CATALOGO).stream().skip(1).filter(fila -> !fila.isEmpty()).toList()) {
            String[] celdas = linea.split(";", -1);
            assertThat(celdas).as("Columnas de «%s» en %s", linea, CATALOGO)
                    .hasSize(CABECERA.split(";").length);
            Caso caso = casos.computeIfAbsent(celdas[0], codigo -> new Caso(codigo, celdas[1], lista(celdas[2]),
                    lista(celdas[3]), lista(celdas[4]), new ArrayList<>(), new TreeMap<>(), new TreeSet<>()));
            caso.escenarios().add(celdas[5]);
            caso.variantes().add(String.join(";", Arrays.asList(celdas).subList(0, 5)));
            if (!celdas[8].isEmpty()) {
                caso.secuencias().put(celdas[5], celdas[8]);
            }
        }
        return casos;
    }

    private static Set<String> lista(String celda) {
        return new TreeSet<>(Arrays.asList(celda.split(", ")));
    }

    private static List<ClaseDibujada> clasesPropias() {
        return archivos("DDS-clases-").stream().flatMap(archivo -> clasesDe(archivo).stream())
                .filter(ClaseDibujada::propia).toList();
    }

    private static List<ClaseDibujada> clasesExternas() {
        return archivos("DDS-clases-").stream().flatMap(archivo -> clasesDe(archivo).stream())
                .filter(clase -> !clase.propia()).toList();
    }

    private static List<ClaseDibujada> clasesDe(String archivo) {
        String componente = archivo.replaceAll("^DDS-clases-(ARQ-\\d{2}).*$", "$1");
        List<ClaseDibujada> clases = new ArrayList<>();
        ClaseDibujada actual = null;
        for (String linea : lineasDe(archivo)) {
            Matcher clase = CLASE.matcher(linea);
            if (clase.matches()) {
                boolean propia = clase.group(3) != null;
                actual = new ClaseDibujada(archivo, propia ? componente : clase.group(2), clase.group(1), propia,
                        new ArrayList<>());
                clases.add(actual);
            } else if (linea.equals("}")) {
                actual = null;
            } else if (actual != null && actual.propia()) {
                actual.miembros().add(linea.replaceAll("\\\\n\\s*", " ").replace(" : ", ": "));
            }
        }
        return clases;
    }

    private static List<Secuencia> secuencias() {
        return archivos("DDS-secuencia-").stream().map(DiagramasDeDisenoTest::secuencia).toList();
    }

    private static Secuencia secuencia(String archivo) {
        List<String> lineas = lineasDe(archivo);
        Map<String, String> participantes = new LinkedHashMap<>();
        Set<String> clases = new TreeSet<>();
        Set<String> actores = new TreeSet<>();
        List<Mensaje> mensajes = new ArrayList<>();
        for (String linea : lineas) {
            Matcher participante = PARTICIPANTE.matcher(linea);
            Matcher mensaje = MENSAJE.matcher(linea);
            if (participante.matches()) {
                String etiqueta = participante.group(2) == null ? participante.group(3) : participante.group(2);
                participantes.put(participante.group(3), etiqueta);
                if (participante.group(1).equals("actor")) {
                    actores.addAll(actoresDe(etiqueta));
                } else if (participante.group(1).equals("participant") && !etiqueta.startsWith("Portal web")) {
                    clases.add(participante.group(3));
                    assertThat(etiqueta.replace("\\n", "")).as("Nombre del participante %s de %s",
                            participante.group(3), archivo).isEqualTo(participante.group(3));
                }
            } else if (mensaje.matches()) {
                mensajes.add(new Mensaje(mensaje.group(1), mensaje.group(2), mensaje.group(3).replace("\\n", "")));
            }
        }
        String titulo = lineas.stream().filter(linea -> linea.startsWith("title ")).findFirst().orElse("title ")
                .substring("title ".length());
        return new Secuencia(archivo, titulo, participantes, clases, actores, mensajes, lineas);
    }

    private static List<String> archivos(String prefijo) {
        try (Stream<Path> archivos = Files.list(CARPETA)) {
            return archivos.map(archivo -> archivo.getFileName().toString())
                    .filter(nombre -> nombre.startsWith(prefijo) && nombre.endsWith(".puml")).sorted().toList();
        } catch (IOException excepcion) {
            throw new UncheckedIOException("No se pudo leer docs/diagramas", excepcion);
        }
    }

    private static List<String> lineasDe(String archivo) {
        try {
            return Files.readAllLines(CARPETA.resolve(archivo)).stream()
                    .map(linea -> linea.replace("\uFEFF", "").strip()).toList();
        } catch (IOException excepcion) {
            throw new UncheckedIOException("No se pudo leer docs/diagramas/" + archivo, excepcion);
        }
    }

    @FunctionalInterface
    private interface Comprobador {
        AbstractCollectionAssert<?, Collection<? extends String>, String, ObjectAssert<String>> que(
                Collection<String> valores);
    }

    private record ClaseDibujada(String archivo, String componente, String nombre, boolean propia,
                                 List<String> miembros) {

        String clave() {
            return componente + " " + nombre;
        }

        Set<String> con(char visibilidad) {
            return miembros.stream().filter(miembro -> miembro.charAt(0) == visibilidad)
                    .map(miembro -> miembro.substring(1)).collect(Collectors.toCollection(TreeSet::new));
        }

        List<String> valores() {
            return miembros.stream().filter(miembro -> Character.isLetter(miembro.charAt(0))).toList();
        }
    }

    private record Mensaje(String origen, String destino, String texto) {
    }

    private record Secuencia(String archivo, String titulo, Map<String, String> participantes, Set<String> clases,
                             Set<String> actores, List<Mensaje> mensajes, List<String> lineas) {

        String escenario() {
            return archivo.replace("DDS-secuencia-", "").replace(".puml", "");
        }

        String caso() {
            return escenario().replaceAll("-EE-\\d+$", "");
        }

        boolean esPortal(String participante) {
            return participantes.getOrDefault(participante, "").startsWith("Portal web");
        }
    }

    private record Caso(String codigo, String nombre, Set<String> requerimientos, Set<String> actores,
                        Set<String> componentes, List<String> escenarios, Map<String, String> secuencias,
                        Set<String> variantes) {
    }
}
