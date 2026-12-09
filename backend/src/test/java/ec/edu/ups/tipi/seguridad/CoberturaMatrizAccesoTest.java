package ec.edu.ups.tipi.seguridad;

import ec.edu.ups.tipi.seguridad.TablaMatrizAcceso.Operacion;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.util.pattern.PathPattern;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ActiveProfiles("test")
@SpringBootTest
class CoberturaMatrizAccesoTest {

    private static final Pattern ROL = Pattern.compile("'([A-Z_]+)'");

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mapeo;

    @Test
    void todaOperacionBajoApiEstaEnLaMatrizOExcluidaConMotivo() {
        Map<String, HandlerMethod> operaciones = operacionesDeLaAplicacion();
        Set<String> enLaTabla = TablaMatrizAcceso.clavesDeLaTabla();
        Set<String> sinCubrir = new TreeSet<>();
        Set<String> excluidas = new TreeSet<>();
        for (String clave : operaciones.keySet()) {
            String ruta = clave.substring(clave.indexOf(' ') + 1);
            if (excluida(ruta)) {
                excluidas.add(clave);
            } else if (!enLaTabla.contains(clave)) {
                sinCubrir.add(clave);
            }
        }
        Set<String> inexistentes = new TreeSet<>(enLaTabla);
        inexistentes.removeAll(operaciones.keySet());

        assertTrue(sinCubrir.isEmpty(), "Operaciones sin caso en la matriz ni exclusión: " + sinCubrir);
        assertTrue(inexistentes.isEmpty(), "Casos de la matriz que no corresponden a ninguna operación: " + inexistentes);
        assertEquals(enLaTabla.size(), TablaMatrizAcceso.OPERACIONES.size(), "La matriz repite operaciones");
        assertTrue(excluidas.stream().allMatch(clave -> clave.contains("/api/auth/") || clave.contains("/api/publico/")),
                "Exclusiones fuera de las rutas permitidas: " + excluidas);
        TablaMatrizAcceso.EXCLUSIONES.values().forEach(motivo ->
                assertTrue(motivo != null && !motivo.isBlank(), "Toda exclusión necesita un motivo"));
    }

    @Test
    void losRolesDeCadaCasoCoincidenConElPreAuthorizeDelControlador() {
        Map<String, HandlerMethod> operaciones = operacionesDeLaAplicacion();
        List<String> diferencias = new ArrayList<>();
        for (Operacion operacion : TablaMatrizAcceso.OPERACIONES) {
            HandlerMethod metodo = operaciones.get(operacion.clave());
            if (metodo == null) {
                continue;
            }
            Set<String> declarados = rolesDe(metodo);
            if (!declarados.equals(new TreeSet<>(operacion.roles()))) {
                diferencias.add(operacion.clave() + " matriz=" + new TreeSet<>(operacion.roles())
                        + " controlador=" + declarados);
            }
        }
        assertTrue(diferencias.isEmpty(), "Roles distintos entre la matriz y @PreAuthorize: " + diferencias);
    }

    @Test
    void cadaCasoCruzadoApuntaAUnaOperacionExistenteConSusRoles() {
        Map<String, HandlerMethod> operaciones = operacionesDeLaAplicacion();
        for (TablaMatrizAcceso.CasoCruzado caso : TablaMatrizAcceso.CRUZADOS) {
            String clave = caso.metodo() + " " + caso.plantilla();
            HandlerMethod metodo = operaciones.get(clave);
            assertTrue(metodo != null, "El caso cruzado no corresponde a ninguna operación: " + clave);
            assertEquals(rolesDe(metodo), new TreeSet<>(caso.roles()), "Roles del caso cruzado " + caso.nombre());
        }
    }

    private Map<String, HandlerMethod> operacionesDeLaAplicacion() {
        Map<String, HandlerMethod> resultado = new TreeMap<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entrada : mapeo.getHandlerMethods().entrySet()) {
            RequestMappingInfo info = entrada.getKey();
            if (info.getPathPatternsCondition() == null) {
                continue;
            }
            for (PathPattern patron : info.getPathPatternsCondition().getPatterns()) {
                String ruta = patron.getPatternString();
                if (!ruta.startsWith("/api/")) {
                    continue;
                }
                for (RequestMethod metodo : info.getMethodsCondition().getMethods()) {
                    resultado.put(metodo.name() + " " + ruta, entrada.getValue());
                }
            }
        }
        return resultado;
    }

    private static boolean excluida(String ruta) {
        return ruta.startsWith("/api/auth/") || ruta.startsWith("/api/publico/");
    }

    private static Set<String> rolesDe(HandlerMethod metodo) {
        PreAuthorize anotacion = AnnotatedElementUtils.findMergedAnnotation(metodo.getMethod(), PreAuthorize.class);
        if (anotacion == null) {
            anotacion = AnnotatedElementUtils.findMergedAnnotation(metodo.getBeanType(), PreAuthorize.class);
        }
        Set<String> roles = new TreeSet<>();
        if (anotacion != null) {
            Matcher coincidencia = ROL.matcher(anotacion.value());
            while (coincidencia.find()) {
                roles.add(coincidencia.group(1));
            }
        }
        return roles;
    }
}
