package ec.edu.ups.tipi.common;

import lombok.extern.slf4j.Slf4j;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import java.sql.SQLException;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BinaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final String CODIGO_REGLA_NEGOCIO = "23TP1";
    private static final String CODIGO_CARACTER_NO_ADMITIDO = "22021";
    private static final Pattern NOMBRE_DE_RESTRICCION = Pattern.compile("[«\"]([A-Za-z0-9_]+)[»\"]");
    private static final List<String> REGLAS_OBLIGATORIAS = List.of("NotBlank", "NotNull", "NotEmpty");
    private static final List<String> OTRAS_REGLAS = List.of("Size", "Min", "DecimalMin", "Max", "DecimalMax",
            "Digits", "Email", "Pattern");
    private static final Comparator<FieldError> PRIORIDAD_DE_REGLAS = Comparator
            .comparingInt(GlobalExceptionHandler::prioridadDe)
            .thenComparing(FieldError::getDefaultMessage, Comparator.nullsLast(Comparator.naturalOrder()));
    private static final String MENSAJE_INTEGRIDAD =
            "La operación viola una restricción de integridad de datos (por ejemplo, un valor duplicado).";
    private static final String MENSAJE_CARACTER_NO_ADMITIDO =
            "La solicitud contiene un carácter que no se puede guardar. Quítelo e intente de nuevo.";

    @ExceptionHandler(CredencialesInvalidasException.class)
    public ProblemDetail credencialesInvalidas(CredencialesInvalidasException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(DemasiadasSolicitudesException.class)
    public ResponseEntity<ProblemDetail> demasiadasSolicitudes(DemasiadasSolicitudesException ex) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getSegundosDeEspera()))
                .body(ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage()));
    }

    @ExceptionHandler(ApiException.class)
    public ProblemDetail api(ApiException ex) {
        return ProblemDetail.forStatusAndDetail(ex.getStatus(), ex.getMessage());
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail accesoDenegado(AccessDeniedException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN,
                "No tiene permisos para realizar esta acción.");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail validacion(MethodArgumentNotValidException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Datos inválidos.");
        Map<String, FieldError> elegidos = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(e -> elegidos.merge(e.getField(), e, BinaryOperator.minBy(PRIORIDAD_DE_REGLAS)));
        Map<String, String> errores = new LinkedHashMap<>();
        elegidos.forEach((campo, error) -> errores.put(campo, error.getDefaultMessage()));
        pd.setProperty("errores", errores);
        return pd;
    }

    private static int prioridadDe(FieldError error) {
        String regla = error.getCode();
        if (REGLAS_OBLIGATORIAS.contains(String.valueOf(regla))) {
            return 0;
        }
        int posicion = OTRAS_REGLAS.indexOf(regla);
        return posicion < 0 ? OTRAS_REGLAS.size() + 1 : posicion + 1;
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ProblemDetail archivoDemasiadoGrande(MaxUploadSizeExceededException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.valueOf(413),
                "El archivo supera el tamaño máximo permitido de 5 MB.");
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ProblemDetail parteFaltante(MissingServletRequestPartException ex) {
        return datoFaltante(ex.getRequestPartName());
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ProblemDetail parametroFaltante(MissingServletRequestParameterException ex) {
        return datoFaltante(ex.getParameterName());
    }

    private static ProblemDetail datoFaltante(String nombre) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Falta un dato obligatorio en la solicitud: «" + nombre + "».");
    }

    @ExceptionHandler(MultipartException.class)
    public ProblemDetail multipartInvalido(MultipartException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "La solicitud debe enviarse como multipart/form-data con el archivo en el campo «archivo».");
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ProblemDetail tipoContenidoNoSoportado(HttpMediaTypeNotSupportedException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.valueOf(415),
                "El tipo de contenido de la solicitud no es compatible con esta operación.");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail tipoParametroInvalido(MethodArgumentTypeMismatchException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "El valor «" + ex.getValue() + "» no es válido para «" + ex.getName() + "».");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail cuerpoIlegible(HttpMessageNotReadableException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "El cuerpo de la solicitud no es válido. Revise el formato JSON y los valores permitidos.");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail integridad(DataIntegrityViolationException ex) {
        Throwable causa = ex.getMostSpecificCause();
        if (causa instanceof SQLException sql && CODIGO_REGLA_NEGOCIO.equals(sql.getSQLState())) {
            return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, mensajeDeRegla(sql.getMessage()));
        }
        if (CODIGO_CARACTER_NO_ADMITIDO.equals(sqlStateDe(causa))) {
            return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, MENSAJE_CARACTER_NO_ADMITIDO);
        }
        log.warn("Violación de integridad de datos: restricción={}, sqlstate={}", restriccionDe(ex), sqlStateDe(causa));
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, MENSAJE_INTEGRIDAD);
    }

    private static String restriccionDe(DataIntegrityViolationException error) {
        for (Throwable actual = error; actual != null; actual = actual.getCause()) {
            if (actual instanceof ConstraintViolationException violacion && violacion.getConstraintName() != null) {
                return violacion.getConstraintName();
            }
            if (actual.getCause() == actual) {
                break;
            }
        }
        String mensaje = error.getMostSpecificCause().getMessage();
        if (mensaje != null) {
            Matcher nombre = NOMBRE_DE_RESTRICCION.matcher(mensaje.split("\\R", 2)[0]);
            String ultimo = null;
            while (nombre.find()) {
                ultimo = nombre.group(1);
            }
            if (ultimo != null) {
                return ultimo;
            }
        }
        return "desconocida";
    }

    private static String sqlStateDe(Throwable causa) {
        return causa instanceof SQLException sql && sql.getSQLState() != null ? sql.getSQLState() : "desconocido";
    }

    private String mensajeDeRegla(String mensaje) {
        if (mensaje == null || mensaje.isBlank()) {
            return MENSAJE_INTEGRIDAD;
        }
        String primeraLinea = mensaje.split("\\R", 2)[0];
        int separador = primeraLinea.indexOf(": ");
        String texto = (separador >= 0 ? primeraLinea.substring(separador + 2) : primeraLinea).trim();
        if (texto.isEmpty()) {
            return MENSAJE_INTEGRIDAD;
        }
        return texto.endsWith(".") ? texto : texto + ".";
    }
}