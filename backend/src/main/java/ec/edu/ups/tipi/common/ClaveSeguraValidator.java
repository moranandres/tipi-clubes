package ec.edu.ups.tipi.common;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class ClaveSeguraValidator implements ConstraintValidator<ClaveSegura, String> {

    @Override
    public boolean isValid(String valor, ConstraintValidatorContext contexto) {
        if (valor == null || valor.isEmpty()) {
            return true;
        }
        String problema = ReglasValidacion.problemaDeClave(valor);
        if (problema == null) {
            return true;
        }
        contexto.disableDefaultConstraintViolation();
        contexto.buildConstraintViolationWithTemplate(problema).addConstraintViolation();
        return false;
    }
}
