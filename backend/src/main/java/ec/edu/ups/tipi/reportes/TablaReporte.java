package ec.edu.ups.tipi.reportes;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record TablaReporte(List<ColumnaReporte> columnas, List<List<Object>> filas) {

    public TablaReporte {
        if (columnas == null || columnas.isEmpty()) {
            throw new IllegalArgumentException("La tabla necesita al menos una columna.");
        }
        columnas = List.copyOf(columnas);
        List<List<Object>> copia = new ArrayList<>();
        for (List<Object> fila : filas == null ? List.<List<Object>>of() : filas) {
            if (fila.size() != columnas.size()) {
                throw new IllegalArgumentException("Cada fila debe tener " + columnas.size() + " valores.");
            }
            for (Object valor : fila) {
                if (valor != null && !admitido(valor)) {
                    throw new IllegalArgumentException("Tipo de valor no admitido en el reporte: "
                            + valor.getClass().getSimpleName());
                }
            }
            copia.add(Collections.unmodifiableList(new ArrayList<>(fila)));
        }
        filas = Collections.unmodifiableList(copia);
    }

    private static boolean admitido(Object valor) {
        return valor instanceof String || valor instanceof Long || valor instanceof Integer
                || valor instanceof Double || valor instanceof LocalDate || valor instanceof Porcentaje;
    }
}
