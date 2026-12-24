package ec.edu.ups.tipi.arquitectura;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DiagramaEntidadRelacionTest {

    private static final Path CARPETA = Path.of("..", "docs", "diagramas");
    private static final List<String> AREAS = List.of("seguridad", "clubes", "matricula", "actividades", "proyectos",
            "certificados");
    private static final Pattern ENTIDAD = Pattern.compile("^entity \"(\\w+)\" as (\\w+)(?: #line\\.dashed)?( \\{)?$");
    private static final Pattern COLUMNA = Pattern.compile("^(\\* )?(\\w+) : (.+?)((?: <<[^>]+>>)*)$");
    private static final Pattern UNICIDAD = Pattern.compile("^\\{field} (UK(?: parcial)? \\([\\w, ]+\\))$");
    private static final Pattern RELACION = Pattern.compile(
            "^(\\w+) (\\S+?)-\\w*-*(\\S+) (\\w+)(?: : \"? *(.+?)\"?)?$");
    private static final Pattern PAQUETE = Pattern.compile("^package \"[^\"]+\" as area_(\\w+) \\{$");
    private static final Pattern COLUMNA_DE_INDICE = Pattern.compile("^(?:\\w+\\()*\"?(\\w+)");
    private static final String FK_OMITIDA = "FK usuarios";

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void cadaTablaDeLaBaseEstaEnUnaSolaArea() {
        Map<String, List<String>> archivosPorTabla = new TreeMap<>();
        for (String area : AREAS) {
            leer(area).columnas().keySet()
                    .forEach(tabla -> archivosPorTabla.computeIfAbsent(tabla, t -> new ArrayList<>()).add(nombre(area)));
        }
        Set<String> tablas = tablasDeLaBase();
        Map<String, List<String>> repetidas = new TreeMap<>(archivosPorTabla);
        repetidas.values().removeIf(archivos -> archivos.size() == 1);

        assertSoftly(comprobacion -> {
            comprobacion.assertThat(diferencia(tablas, archivosPorTabla.keySet()))
                    .as("Tablas de la base que faltan en docs/diagramas/DAS-er-*.puml").isEmpty();
            comprobacion.assertThat(diferencia(archivosPorTabla.keySet(), tablas))
                    .as("Tablas que sobran en docs/diagramas/DAS-er-*.puml porque no existen en la base").isEmpty();
            comprobacion.assertThat(repetidas)
                    .as("Tablas dibujadas con columnas en más de un diagrama por área").isEmpty();
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"seguridad", "clubes", "matricula", "actividades", "proyectos", "certificados"})
    void elDiagramaDelAreaCoincideConLaBase(String area) {
        Diagrama diagrama = leer(area);
        Set<String> dibujado = new TreeSet<>(diagrama.relaciones());
        Set<String> real = new TreeSet<>();
        Set<String> vecinas = new TreeSet<>();
        Esquema esquema = leerEsquema();
        diagrama.columnas().forEach((tabla, columnas) -> {
            columnas.values().forEach(columna -> dibujado.add(columna.texto(tabla)));
            diagrama.unicidades().get(tabla).forEach(unicidad -> dibujado.add(tabla + " " + unicidad));
            real.addAll(esperadoDe(tabla, columnas, esquema, vecinas));
        });
        vecinas.removeAll(diagrama.columnas().keySet());

        assertSoftly(comprobacion -> {
            comprobacion.assertThat(diferencia(real, dibujado))
                    .as("Falta en %s y sí está en la base", nombre(area)).isEmpty();
            comprobacion.assertThat(diferencia(dibujado, real))
                    .as("Sobra en %s y no está así en la base", nombre(area)).isEmpty();
            comprobacion.assertThat(diagrama.ajenas())
                    .as("Tablas de otras áreas que deben aparecer solo con su nombre en %s", nombre(area))
                    .isEqualTo(vecinas);
        });
    }

    @Test
    void elDiagramaGeneralTieneLasMismasTablasAreasYRelaciones() {
        Set<String> esperado = new TreeSet<>();
        for (String area : AREAS) {
            Diagrama diagrama = leer(area);
            diagrama.columnas().keySet().forEach(tabla -> esperado.add("tabla " + tabla + " en el área " + area));
            diagrama.pares().forEach(par -> esperado.add("relación " + par));
        }
        Set<String> dibujado = new TreeSet<>();
        String area = "";
        for (String linea : lineas("general")) {
            Matcher paquete = PAQUETE.matcher(linea);
            Matcher entidad = ENTIDAD.matcher(linea);
            Matcher relacion = RELACION.matcher(linea);
            if (paquete.matches()) {
                area = paquete.group(1);
            } else if (entidad.matches()) {
                dibujado.add("tabla " + entidad.group(1) + " en el área " + area);
            } else if (relacion.matches()) {
                dibujado.add("relación " + relacion.group(1) + " con " + relacion.group(4));
            }
        }

        assertSoftly(comprobacion -> {
            comprobacion.assertThat(diferencia(esperado, dibujado)).as("Falta en %s", nombre("general")).isEmpty();
            comprobacion.assertThat(diferencia(dibujado, esperado)).as("Sobra en %s", nombre("general")).isEmpty();
        });
    }

    private static Set<String> esperadoDe(String tabla, Map<String, Columna> dibujadas, Esquema esquema,
                                          Set<String> vecinas) {
        Set<String> esperado = new TreeSet<>();
        Map<String, Columna> columnas = esquema.columnas().getOrDefault(tabla, Map.of());
        List<Unicidad> unicidades = esquema.unicidades().getOrDefault(tabla, List.of());
        Set<String> primaria = unicidades.stream().filter(Unicidad::primaria).findFirst()
                .map(unicidad -> Set.copyOf(unicidad.columnas())).orElse(Set.of());
        Map<String, Set<String>> marcas = new TreeMap<>();
        columnas.keySet().forEach(columna -> marcas.put(columna, new TreeSet<>()));
        primaria.forEach(columna -> marcas.get(columna).add("PK"));
        for (Unicidad unicidad : unicidades) {
            if (!unicidad.primaria() && !unicidad.parcial() && unicidad.columnas().size() == 1) {
                marcas.get(unicidad.columnas().get(0)).add("UK");
            } else if (!unicidad.primaria() && (unicidad.parcial() || !unicidad.columnas().containsAll(primaria))) {
                esperado.add(tabla + (unicidad.parcial() ? " UK parcial (" : " UK (")
                        + String.join(", ", unicidad.columnas()) + ")");
            }
        }
        for (Foranea foranea : esquema.foraneas().getOrDefault(tabla, List.of())) {
            if (seOmite(foranea, dibujadas)) {
                marcas.get(foranea.columnas().get(0)).add(FK_OMITIDA);
                continue;
            }
            foranea.columnas().forEach(columna -> marcas.get(columna).add("FK"));
            boolean obligatoria = foranea.columnas().stream().allMatch(columna -> columnas.get(columna).obligatoria());
            boolean unica = unicidades.stream().filter(unicidad -> !unicidad.parcial())
                    .anyMatch(unicidad -> foranea.columnas().containsAll(unicidad.columnas()));
            esperado.add(relacion(foranea.padre(), obligatoria ? "||" : "|o", unica ? "o|" : "o{", tabla,
                    String.join(", ", foranea.columnas())));
            vecinas.add(foranea.padre());
        }
        columnas.forEach((nombre, columna) -> esperado.add(
                new Columna(nombre, columna.tipo(), columna.obligatoria(), marcas.get(nombre)).texto(tabla)));
        return esperado;
    }

    private static boolean seOmite(Foranea foranea, Map<String, Columna> dibujadas) {
        Columna columna = dibujadas.get(foranea.columnas().get(0));
        return "usuarios".equals(foranea.padre()) && foranea.columnas().size() == 1 && columna != null
                && columna.marcas().contains(FK_OMITIDA);
    }

    private static String relacion(String padre, String ladoPadre, String ladoHija, String hija, String columnas) {
        return "relación " + padre + " " + ladoPadre + "--" + ladoHija + " " + hija + " por " + columnas;
    }

    private static Diagrama leer(String area) {
        Map<String, Map<String, Columna>> columnas = new TreeMap<>();
        Map<String, Set<String>> unicidades = new TreeMap<>();
        Set<String> ajenas = new TreeSet<>();
        Set<String> relaciones = new TreeSet<>();
        Set<String> pares = new TreeSet<>();
        String tabla = null;
        for (String linea : lineas(area)) {
            Matcher entidad = ENTIDAD.matcher(linea);
            Matcher relacion = RELACION.matcher(linea);
            if (tabla != null) {
                tabla = leerDentroDe(tabla, linea, area, columnas, unicidades);
            } else if (entidad.matches() && entidad.group(3) != null) {
                tabla = entidad.group(1);
                columnas.put(tabla, new LinkedHashMap<>());
                unicidades.put(tabla, new TreeSet<>());
            } else if (entidad.matches()) {
                ajenas.add(entidad.group(1));
            } else if (relacion.matches()) {
                String nombres = relacion.group(5) == null ? "" : relacion.group(5).replace(",\\n", ", ");
                relaciones.add(relacion(relacion.group(1), relacion.group(2), relacion.group(3), relacion.group(4),
                        nombres));
                pares.add(relacion.group(1) + " con " + relacion.group(4));
            }
        }
        return new Diagrama(columnas, unicidades, ajenas, relaciones, pares);
    }

    private static String leerDentroDe(String tabla, String linea, String area,
                                       Map<String, Map<String, Columna>> columnas,
                                       Map<String, Set<String>> unicidades) {
        Matcher columna = COLUMNA.matcher(linea);
        Matcher unicidad = UNICIDAD.matcher(linea);
        if ("}".equals(linea)) {
            return null;
        }
        if (unicidad.matches()) {
            unicidades.get(tabla).add(unicidad.group(1));
        } else if (columna.matches()) {
            Set<String> marcas = new TreeSet<>();
            Pattern.compile("<<([^>]+)>>").matcher(columna.group(4)).results()
                    .forEach(marca -> marcas.add(marca.group(1)));
            Columna anterior = columnas.get(tabla).put(columna.group(2),
                    new Columna(columna.group(2), columna.group(3), columna.group(1) != null, marcas));
            assertThat(anterior).as("Columna repetida en %s: %s.%s", nombre(area), tabla, columna.group(2)).isNull();
        } else {
            assertThat(linea).as("Línea que no se entiende en %s, tabla %s", nombre(area), tabla).isIn("--", "");
        }
        return tabla;
    }

    private Set<String> tablasDeLaBase() {
        return new TreeSet<>(leerEsquema().columnas().keySet());
    }

    private Esquema leerEsquema() {
        Map<String, Map<String, Columna>> columnas = new TreeMap<>();
        jdbc.query("""
                select c.relname, a.attname, format_type(a.atttypid, a.atttypmod), a.attnotnull
                from pg_attribute a
                join pg_class c on c.oid = a.attrelid
                where c.relnamespace = 'public'::regnamespace and c.relkind = 'r'
                  and a.attnum > 0 and not a.attisdropped and c.relname <> 'flyway_schema_history'
                order by c.relname, a.attnum
                """, fila -> {
            columnas.computeIfAbsent(fila.getString(1), tabla -> new LinkedHashMap<>()).put(fila.getString(2),
                    new Columna(fila.getString(2), tipoCorto(fila.getString(3)), fila.getBoolean(4), Set.of()));
        });

        Map<String, Map<Long, Unicidad>> indices = new TreeMap<>();
        jdbc.query("""
                select c.relname, i.indexrelid::bigint, i.indisprimary, i.indpred is not null,
                       pg_get_indexdef(i.indexrelid, k.n, true)
                from pg_index i
                join pg_class c on c.oid = i.indrelid
                cross join lateral generate_series(1, i.indnkeyatts::int) k(n)
                where i.indisunique and c.relnamespace = 'public'::regnamespace
                  and c.relname <> 'flyway_schema_history'
                order by c.relname, i.indexrelid, k.n
                """, fila -> {
            Unicidad unicidad = new Unicidad(fila.getBoolean(3), fila.getBoolean(4), new ArrayList<>());
            Matcher columna = COLUMNA_DE_INDICE.matcher(fila.getString(5));
            assertThat(columna.find()).isTrue();
            indices.computeIfAbsent(fila.getString(1), tabla -> new LinkedHashMap<>())
                    .computeIfAbsent(fila.getLong(2), indice -> unicidad).columnas().add(columna.group(1));
        });
        Map<String, List<Unicidad>> unicidades = new TreeMap<>();
        indices.forEach((tabla, porIndice) -> unicidades.put(tabla, List.copyOf(porIndice.values())));

        Map<String, List<Foranea>> foraneas = new TreeMap<>();
        jdbc.query("""
                select h.relname, p.relname, string_agg(a.attname, ',' order by x.orden)
                from pg_constraint r
                join pg_class h on h.oid = r.conrelid
                join pg_class p on p.oid = r.confrelid
                cross join lateral unnest(r.conkey) with ordinality x(numero, orden)
                join pg_attribute a on a.attrelid = r.conrelid and a.attnum = x.numero
                where r.contype = 'f' and r.connamespace = 'public'::regnamespace
                group by r.oid, h.relname, p.relname
                """, fila -> {
            foraneas.computeIfAbsent(fila.getString(1), tabla -> new ArrayList<>())
                    .add(new Foranea(fila.getString(2), List.of(fila.getString(3).split(","))));
        });
        return new Esquema(columnas, unicidades, foraneas);
    }

    private static String tipoCorto(String tipo) {
        return tipo.replace("character varying", "varchar").replace("timestamp with time zone", "timestamptz")
                .replace("time without time zone", "time");
    }

    private static Set<String> diferencia(Collection<String> desde, Collection<String> menos) {
        Set<String> resultado = new TreeSet<>(desde);
        resultado.removeAll(menos);
        return resultado;
    }

    private static String nombre(String area) {
        return "docs/diagramas/DAS-er-" + area + ".puml";
    }

    private static List<String> lineas(String area) {
        try {
            return Files.readAllLines(CARPETA.resolve("DAS-er-" + area + ".puml")).stream().map(String::strip).toList();
        } catch (IOException excepcion) {
            throw new UncheckedIOException("No se pudo leer " + nombre(area), excepcion);
        }
    }

    private record Columna(String nombre, String tipo, boolean obligatoria, Set<String> marcas) {

        String texto(String tabla) {
            return "columna " + tabla + "." + nombre + " " + tipo + (obligatoria ? " obligatoria" : " opcional")
                    + (marcas.isEmpty() ? "" : " " + String.join(", ", marcas));
        }
    }

    private record Unicidad(boolean primaria, boolean parcial, List<String> columnas) {
    }

    private record Foranea(String padre, List<String> columnas) {
    }

    private record Esquema(Map<String, Map<String, Columna>> columnas, Map<String, List<Unicidad>> unicidades,
                           Map<String, List<Foranea>> foraneas) {
    }

    private record Diagrama(Map<String, Map<String, Columna>> columnas, Map<String, Set<String>> unicidades,
                            Set<String> ajenas, Set<String> relaciones, Set<String> pares) {
    }
}
