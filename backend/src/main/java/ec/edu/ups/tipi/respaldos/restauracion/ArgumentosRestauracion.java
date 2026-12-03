package ec.edu.ups.tipi.respaldos.restauracion;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public record ArgumentosRestauracion(String subcomando,
                                     Path archivo,
                                     String host,
                                     int puerto,
                                     String usuario,
                                     String base,
                                     Path archivosDestino,
                                     String pgRestore,
                                     boolean ayuda) {

    public static final String VERIFICAR = "verificar";
    public static final String RESTAURAR = "restaurar";
    static final String HOST_POR_DEFECTO = "localhost";
    static final int PUERTO_POR_DEFECTO = 5432;
    private static final int MAXIMO_NOMBRE_BASE = 63;
    private static final Set<String> AYUDA = Set.of("--ayuda", "-h", "--help", "ayuda");
    private static final Set<String> OPCIONES_VERIFICAR = Set.of("--archivo");
    private static final Set<String> OPCIONES_RESTAURAR = Set.of("--archivo", "--host", "--puerto", "--usuario",
            "--base", "--archivos-destino", "--confirmar", "--pg-restore");
    private static final List<String> PALABRAS_SECRETAS = List.of("clave", "password", "contrasena", "contraseña",
            "secret", "secreto", "key", "token");

    public static ArgumentosRestauracion leer(String[] argumentos) throws FalloRestauracion {
        if (argumentos == null || argumentos.length == 0) {
            throw uso("Indique el subcomando verificar o restaurar.");
        }
        String subcomando = argumentos[0];
        if (AYUDA.contains(subcomando)) {
            return ayuda(null);
        }
        Set<String> permitidas;
        if (VERIFICAR.equals(subcomando)) {
            permitidas = OPCIONES_VERIFICAR;
        } else if (RESTAURAR.equals(subcomando)) {
            permitidas = OPCIONES_RESTAURAR;
        } else {
            throw uso("El primer argumento debe ser el subcomando verificar o restaurar.");
        }
        Map<String, String> valores = new LinkedHashMap<>();
        for (int i = 1; i < argumentos.length; i++) {
            String argumento = argumentos[i] == null ? "" : argumentos[i];
            if (!argumento.startsWith("--")) {
                throw uso("Argumento inesperado en la posición " + (i + 1) + "; las opciones empiezan con --.");
            }
            int igual = argumento.indexOf('=');
            String nombre = igual > 0 ? argumento.substring(0, igual) : argumento;
            String valor = igual > 0 ? argumento.substring(igual + 1) : null;
            if (pareceSecreto(nombre)) {
                throw uso("La clave del respaldo y la contraseña de PostgreSQL nunca se aceptan como argumento: "
                        + "defina RESPALDO_CLAVE y PGPASSWORD en el entorno o escríbalas cuando la herramienta las pida.");
            }
            if (AYUDA.contains(nombre)) {
                return ayuda(subcomando);
            }
            if (!permitidas.contains(nombre)) {
                throw uso("Opción desconocida para " + subcomando + ": " + nombre + ".");
            }
            if (valor == null) {
                if (i + 1 >= argumentos.length || argumentos[i + 1] == null || argumentos[i + 1].startsWith("--")) {
                    throw uso("Falta el valor de " + nombre + ".");
                }
                valor = argumentos[++i];
            }
            if (valores.putIfAbsent(nombre, valor) != null) {
                throw uso("La opción " + nombre + " está repetida.");
            }
        }
        Path archivo = ruta(obligatorio(valores, "--archivo"), "--archivo");
        if (VERIFICAR.equals(subcomando)) {
            return new ArgumentosRestauracion(VERIFICAR, archivo, null, 0, null, null, null, null, false);
        }
        String base = obligatorio(valores, "--base");
        if (base.length() > MAXIMO_NOMBRE_BASE) {
            throw uso("El nombre de --base supera los " + MAXIMO_NOMBRE_BASE + " caracteres que admite PostgreSQL.");
        }
        String confirmar = valores.get("--confirmar");
        if (confirmar == null) {
            throw uso("Falta --confirmar: repita exactamente el nombre de la base destino para confirmar la restauración.");
        }
        if (!confirmar.equals(base)) {
            throw uso("--confirmar no coincide con --base; repita exactamente el nombre de la base destino.");
        }
        String host = valores.getOrDefault("--host", HOST_POR_DEFECTO);
        if (host.isBlank()) {
            throw uso("--host no puede estar vacío.");
        }
        String pgRestore = valores.get("--pg-restore");
        if (pgRestore != null && pgRestore.isBlank()) {
            throw uso("--pg-restore no puede estar vacío.");
        }
        return new ArgumentosRestauracion(RESTAURAR,
                archivo,
                host.trim(),
                puerto(valores.get("--puerto")),
                obligatorio(valores, "--usuario"),
                base,
                ruta(obligatorio(valores, "--archivos-destino"), "--archivos-destino"),
                pgRestore,
                false);
    }

    private static ArgumentosRestauracion ayuda(String subcomando) {
        return new ArgumentosRestauracion(subcomando, null, null, 0, null, null, null, null, true);
    }

    private static boolean pareceSecreto(String nombre) {
        String normalizado = nombre.toLowerCase(Locale.ROOT).replace("-", "").replace("_", "");
        return PALABRAS_SECRETAS.stream().anyMatch(normalizado::contains);
    }

    private static String obligatorio(Map<String, String> valores, String nombre) throws FalloRestauracion {
        String valor = valores.get(nombre);
        if (valor == null || valor.isBlank()) {
            throw uso("Falta " + nombre + ".");
        }
        return valor.trim();
    }

    private static Path ruta(String texto, String nombre) throws FalloRestauracion {
        try {
            return Path.of(texto);
        } catch (InvalidPathException e) {
            throw uso(nombre + " no es una ruta válida.");
        }
    }

    private static int puerto(String texto) throws FalloRestauracion {
        if (texto == null) {
            return PUERTO_POR_DEFECTO;
        }
        try {
            int valor = Integer.parseInt(texto.trim());
            if (valor < 1 || valor > 65535) {
                throw new NumberFormatException();
            }
            return valor;
        } catch (NumberFormatException e) {
            throw uso("--puerto debe ser un número entre 1 y 65535.");
        }
    }

    private static FalloRestauracion uso(String mensaje) {
        return new FalloRestauracion(RestauradorRespaldo.USO_INCORRECTO, mensaje);
    }
}
