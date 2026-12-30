package ec.edu.ups.tipi.common;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.MethodParameter;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MensajesDeValidacionTest {

    private static final String OBLIGATORIO = "Z: el dato es obligatorio";

    private final GlobalExceptionHandler manejador = new GlobalExceptionHandler();

    @ParameterizedTest
    @ValueSource(strings = {"NotBlank", "NotNull", "NotEmpty"})
    void elMensajeDeCampoObligatorioGanaEnCualquierOrden(String regla) throws Exception {
        List<FieldError> errores = List.of(error("nombres", regla, OBLIGATORIO),
                error("nombres", "Size", "A: longitud"), error("nombres", "Pattern", "B: formato"));

        for (List<FieldError> orden : ordenes(errores)) {
            assertThat(validar(orden)).containsExactly(Map.entry("nombres", OBLIGATORIO));
        }
    }

    @Test
    void lasDemasReglasSiguenUnOrdenFijo() throws Exception {
        List<String> reglas = List.of("Size", "Min", "DecimalMin", "Max", "DecimalMax", "Digits", "Email", "Pattern",
                "ClaveSegura");

        for (int i = 0; i < reglas.size() - 1; i++) {
            FieldError primera = error("campo", reglas.get(i), "Z: " + reglas.get(i));
            FieldError segunda = error("campo", reglas.get(i + 1), "A: " + reglas.get(i + 1));
            for (List<FieldError> orden : ordenes(List.of(primera, segunda))) {
                assertThat(validar(orden)).containsExactly(Map.entry("campo", "Z: " + reglas.get(i)));
            }
        }
    }

    @Test
    void siDosReglasEmpatanDecideElTextoDelMensaje() throws Exception {
        List<FieldError> errores = List.of(error("campo", "Pattern", "Mensaje A"),
                error("campo", "Pattern", "Mensaje B"));

        for (List<FieldError> orden : ordenes(errores)) {
            assertThat(validar(orden)).containsExactly(Map.entry("campo", "Mensaje A"));
        }
    }

    @Test
    void cadaCampoConservaSuMensajeYLaRespuestaNoCambia() throws Exception {
        List<FieldError> errores = List.of(error("nombres", "Size", "Máximo 100 caracteres"),
                error("apellidos", "NotBlank", OBLIGATORIO), error("nombres", "NotBlank", OBLIGATORIO));

        for (List<FieldError> orden : ordenes(errores)) {
            ProblemDetail respuesta = responder(orden);
            assertThat(respuesta.getStatus()).isEqualTo(400);
            assertThat(respuesta.getDetail()).isEqualTo("Datos inválidos.");
            assertThat(respuesta.getProperties()).containsOnlyKeys("errores");
            assertThat(erroresDe(respuesta))
                    .containsOnly(Map.entry("nombres", OBLIGATORIO), Map.entry("apellidos", OBLIGATORIO));
        }
    }

    private static FieldError error(String campo, String regla, String mensaje) {
        return new FieldError("solicitud", campo, "", false,
                new String[]{regla + ".solicitud." + campo, regla + "." + campo, regla}, null, mensaje);
    }

    private Map<String, String> validar(List<FieldError> errores) throws Exception {
        return erroresDe(responder(errores));
    }

    private ProblemDetail responder(List<FieldError> errores) throws Exception {
        BeanPropertyBindingResult resultado = new BeanPropertyBindingResult(new Object(), "solicitud");
        errores.forEach(resultado::addError);
        MethodParameter parametro = new MethodParameter(
                MensajesDeValidacionTest.class.getDeclaredMethod("recibir", Object.class), 0);
        return manejador.validacion(new MethodArgumentNotValidException(parametro, resultado));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> erroresDe(ProblemDetail respuesta) {
        return (Map<String, String>) respuesta.getProperties().get("errores");
    }

    private static <T> List<List<T>> ordenes(List<T> elementos) {
        if (elementos.isEmpty()) {
            return List.of(Collections.emptyList());
        }
        List<List<T>> resultado = new ArrayList<>();
        for (int i = 0; i < elementos.size(); i++) {
            List<T> resto = new ArrayList<>(elementos);
            T primero = resto.remove(i);
            for (List<T> orden : ordenes(resto)) {
                List<T> completo = new ArrayList<>();
                completo.add(primero);
                completo.addAll(orden);
                resultado.add(completo);
            }
        }
        return resultado;
    }

    @SuppressWarnings("unused")
    private void recibir(Object solicitud) {
    }
}
