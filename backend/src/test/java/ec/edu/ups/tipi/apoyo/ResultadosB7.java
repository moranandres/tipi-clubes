package ec.edu.ups.tipi.apoyo;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

public final class ResultadosB7 {

    public static final Path CARPETA = Paths.get("target", "resultados-b7");

    private static final String MARCA_UTF8 = "﻿";

    private ResultadosB7() {
    }

    public static Path escribir(String archivo, List<String> encabezado, List<List<Object>> filas) {
        List<String> lineas = new ArrayList<>();
        lineas.add(MARCA_UTF8 + linea(new ArrayList<>(encabezado)));
        filas.forEach(fila -> lineas.add(linea(fila)));
        Path destino = CARPETA.resolve(archivo);
        try {
            Files.createDirectories(CARPETA);
            Files.write(destino, lineas, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return destino;
    }

    public static double percentil(Collection<Double> valores, double percentil) {
        if (valores.isEmpty()) {
            return 0;
        }
        List<Double> ordenados = valores.stream().sorted().toList();
        int posicion = (int) Math.ceil(percentil / 100.0 * ordenados.size());
        return ordenados.get(Math.max(0, Math.min(ordenados.size() - 1, posicion - 1)));
    }

    public static double maximo(Collection<Double> valores) {
        return valores.stream().mapToDouble(Double::doubleValue).max().orElse(0);
    }

    public static String ms(double valor) {
        return String.format(Locale.ROOT, "%.1f", valor);
    }

    private static String linea(List<?> valores) {
        return valores.stream().map(ResultadosB7::celda).collect(Collectors.joining(","));
    }

    private static String celda(Object valor) {
        String texto = valor == null ? "" : valor.toString();
        if (texto.contains(",") || texto.contains("\"") || texto.contains("\n")) {
            return "\"" + texto.replace("\"", "\"\"") + "\"";
        }
        return texto;
    }
}
