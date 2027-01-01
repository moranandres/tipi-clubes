package ec.edu.ups.tipi.reportes;

import java.math.BigDecimal;
import java.math.RoundingMode;

public record Porcentaje(double valor) {

    public static Porcentaje de(Double valor) {
        return valor == null ? null : new Porcentaje(valor);
    }

    public static Porcentaje de(long numerador, long denominador) {
        if (denominador <= 0) {
            return null;
        }
        return new Porcentaje(BigDecimal.valueOf(numerador).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(denominador), 1, RoundingMode.HALF_UP).doubleValue());
    }

    public double fraccion() {
        return valor / 100d;
    }
}
