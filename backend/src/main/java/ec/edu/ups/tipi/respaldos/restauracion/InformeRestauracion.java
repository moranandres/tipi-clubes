package ec.edu.ups.tipi.respaldos.restauracion;

import ec.edu.ups.tipi.respaldos.ManifiestoRespaldo;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class InformeRestauracion {

    public static final String VERIFICACION = "Verificación";
    public static final String PG_RESTORE = "pg_restore";
    public static final String ARCHIVOS = "Archivos";
    public static final String COMPROBACION = "Comprobación";
    private static final Locale ESPANOL = Locale.forLanguageTag("es-EC");

    private final Map<String, Duration> etapas = new LinkedHashMap<>();
    private final List<String> detalles = new ArrayList<>();

    public void etapa(String nombre, Duration duracion) {
        etapas.put(nombre, duracion);
    }

    public Map<String, Duration> etapas() {
        return Map.copyOf(etapas);
    }

    public void detalle(String linea) {
        detalles.add(linea);
    }

    public List<String> lineas(String archivo, long tamanoBytes, ManifiestoRespaldo manifiesto, String base,
                               String carpeta, Duration total, String resultado) {
        List<String> lineas = new ArrayList<>();
        lineas.add("");
        lineas.add("Informe de restauración");
        lineas.add("  Archivo:                " + archivo + " (" + bytes(tamanoBytes) + ")");
        if (manifiesto != null) {
            lineas.add("  Fecha del respaldo:     " + manifiesto.inicio() + " (" + manifiesto.zonaHoraria() + ")");
            lineas.add("  Versión de esquema:     " + manifiesto.versionEsquema());
            lineas.add("  Servidor de origen:     PostgreSQL " + manifiesto.versionServidor());
            lineas.add("  Archivos del respaldo:  " + manifiesto.cantidadArchivos());
        }
        lineas.add("  Base destino:           " + base);
        lineas.add("  Carpeta destino:        " + carpeta);
        lineas.addAll(detalles);
        lineas.add("  Tiempos por etapa:");
        for (Map.Entry<String, Duration> etapa : etapas.entrySet()) {
            lineas.add("    " + String.format(ESPANOL, "%-14s", etapa.getKey()) + segundos(etapa.getValue()));
        }
        lineas.add("    " + String.format(ESPANOL, "%-14s", "Total (RTO)") + segundos(total));
        lineas.add("  Resultado:              " + resultado);
        return lineas;
    }

    public static String segundos(Duration duracion) {
        DecimalFormat formato = new DecimalFormat("#,##0.0", DecimalFormatSymbols.getInstance(ESPANOL));
        return formato.format(duracion.toMillis() / 1000.0) + " s";
    }

    public static String bytes(long cantidad) {
        DecimalFormat formato = new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(ESPANOL));
        return formato.format(cantidad) + " bytes";
    }
}
