package ec.edu.ups.tipi.reportes;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class FormatoValores {

    public static final String NULO = "—";
    public static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    public static final DateTimeFormatter FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private FormatoValores() {
    }

    public static String texto(Object valor) {
        if (valor == null) {
            return NULO;
        }
        if (valor instanceof String s) {
            return s.isBlank() ? NULO : s;
        }
        if (valor instanceof LocalDate fecha) {
            return fecha.format(FECHA);
        }
        if (valor instanceof Porcentaje p) {
            return porcentaje(p.valor());
        }
        if (valor instanceof Double d) {
            return decimal(d);
        }
        return String.valueOf(valor);
    }

    public static String porcentaje(double valor) {
        return decimal(valor) + " %";
    }

    public static String decimal(double valor) {
        return formato().format(valor);
    }

    public static String fecha(LocalDate fecha) {
        return fecha == null ? NULO : fecha.format(FECHA);
    }

    public static String fechaHora(LocalDateTime fechaHora) {
        return fechaHora == null ? NULO : fechaHora.format(FECHA_HORA);
    }

    private static DecimalFormat formato() {
        DecimalFormatSymbols simbolos = new DecimalFormatSymbols(Locale.ROOT);
        simbolos.setDecimalSeparator(',');
        simbolos.setGroupingSeparator('.');
        simbolos.setMinusSign('-');
        return new DecimalFormat("#,##0.0", simbolos);
    }
}
