package ec.edu.ups.tipi.respaldos;

import java.io.BufferedInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;

public final class LectorRespaldo {

    public static final String ENTRADA_BASE = "base.dump";
    public static final String ENTRADA_MANIFIESTO = "manifiesto.json";
    public static final String CARPETA_ARCHIVOS = "archivos/";
    private static final int MAXIMO_MANIFIESTO = 64 * 1024 * 1024;
    private static final int MAXIMO_RUTA = 1024;

    private LectorRespaldo() {
    }

    @FunctionalInterface
    public interface ConsumidorEntrada {
        void aceptar(String nombre, InputStream contenido) throws IOException;
    }

    public static InputStream descifrar(InputStream cifrado, byte[] clave) throws IOException {
        return new FlujoDescifrado(cifrado, clave);
    }

    public static VerificacionRespaldo verificar(Path archivo, byte[] clave) throws IOException {
        return leer(archivo, clave, (nombre, contenido) -> {
        });
    }

    public static VerificacionRespaldo leer(Path archivo, byte[] clave, ConsumidorEntrada consumidor) throws IOException {
        try (InputStream cifrado = new BufferedInputStream(Files.newInputStream(archivo), 1 << 16)) {
            return leer(cifrado, clave, consumidor);
        }
    }

    public static VerificacionRespaldo leer(InputStream cifrado, byte[] clave, ConsumidorEntrada consumidor)
            throws IOException {
        InputStream claro = descifrar(cifrado, clave);
        Map<String, EntradaManifiesto> leidas = new LinkedHashMap<>();
        ManifiestoRespaldo manifiesto = null;
        long bytes = 0;
        try {
            ZipInputStream zip = new ZipInputStream(claro);
            ZipEntry entrada;
            while ((entrada = zip.getNextEntry()) != null) {
                String nombre = entrada.getName();
                if (manifiesto != null) {
                    throw new RespaldoInvalidoException("El respaldo tiene contenido después del manifiesto.");
                }
                if (ENTRADA_MANIFIESTO.equals(nombre)) {
                    byte[] json = zip.readNBytes(MAXIMO_MANIFIESTO + 1);
                    if (json.length > MAXIMO_MANIFIESTO) {
                        throw new RespaldoInvalidoException("El manifiesto del respaldo es demasiado grande.");
                    }
                    manifiesto = ManifiestoRespaldo.desdeJson(json);
                    continue;
                }
                String ruta = rutaDeEntrada(nombre);
                if (leidas.containsKey(nombre)) {
                    throw new RespaldoInvalidoException("El respaldo repite la entrada «" + nombre + "».");
                }
                EntradaMedida medida = new EntradaMedida(zip);
                consumidor.aceptar(nombre, medida);
                medida.transferTo(OutputStream.nullOutputStream());
                leidas.put(nombre, medida.entrada(ruta));
                bytes += medida.bytes;
            }
            claro.transferTo(OutputStream.nullOutputStream());
        } catch (ZipException e) {
            throw new RespaldoInvalidoException("El contenido descifrado del respaldo no es un ZIP válido.", e);
        }
        if (manifiesto == null) {
            throw new RespaldoInvalidoException("El respaldo no contiene " + ENTRADA_MANIFIESTO + ".");
        }
        comparar(manifiesto, leidas);
        return new VerificacionRespaldo(manifiesto, leidas.size() - 1, bytes);
    }

    public static boolean rutaRelativaSegura(String ruta) {
        if (ruta == null || ruta.isEmpty() || ruta.length() > MAXIMO_RUTA || ruta.startsWith("/")
                || ruta.indexOf('\\') >= 0 || ruta.indexOf(':') >= 0) {
            return false;
        }
        for (int i = 0; i < ruta.length(); i++) {
            if (Character.isISOControl(ruta.charAt(i))) {
                return false;
            }
        }
        for (String parte : ruta.split("/", -1)) {
            if (parte.isEmpty() || parte.equals(".") || parte.equals("..")) {
                return false;
            }
        }
        return true;
    }

    static String rutaDeEntrada(String nombre) throws RespaldoInvalidoException {
        if (ENTRADA_BASE.equals(nombre)) {
            return nombre;
        }
        if (nombre != null && nombre.startsWith(CARPETA_ARCHIVOS)) {
            String ruta = nombre.substring(CARPETA_ARCHIVOS.length());
            if (rutaRelativaSegura(ruta)) {
                return ruta;
            }
        }
        String mostrado = nombre == null ? "" : nombre.length() > 120 ? nombre.substring(0, 120) + "…" : nombre;
        throw new RespaldoInvalidoException("El respaldo contiene una entrada no permitida: «" + mostrado + "».");
    }

    private static void comparar(ManifiestoRespaldo manifiesto, Map<String, EntradaManifiesto> leidas)
            throws RespaldoInvalidoException {
        if (manifiesto.formato() != ManifiestoRespaldo.FORMATO) {
            throw new RespaldoInvalidoException("El manifiesto usa un formato no soportado: " + manifiesto.formato() + ".");
        }
        EntradaManifiesto base = leidas.get(ENTRADA_BASE);
        if (base == null) {
            throw new RespaldoInvalidoException("El respaldo no contiene " + ENTRADA_BASE + ".");
        }
        coincide(manifiesto.base(), base, ENTRADA_BASE);
        if (manifiesto.cantidadArchivos() != manifiesto.archivos().size()) {
            throw new RespaldoInvalidoException("El manifiesto declara " + manifiesto.cantidadArchivos()
                    + " archivos pero enumera " + manifiesto.archivos().size() + ".");
        }
        Map<String, EntradaManifiesto> declarados = new LinkedHashMap<>();
        for (EntradaManifiesto declarado : manifiesto.archivos()) {
            if (declarados.put(CARPETA_ARCHIVOS + declarado.ruta(), declarado) != null) {
                throw new RespaldoInvalidoException("El manifiesto repite el archivo «" + declarado.ruta() + "».");
            }
        }
        for (Map.Entry<String, EntradaManifiesto> leida : leidas.entrySet()) {
            if (ENTRADA_BASE.equals(leida.getKey())) {
                continue;
            }
            EntradaManifiesto declarado = declarados.get(leida.getKey());
            if (declarado == null) {
                throw new RespaldoInvalidoException("El archivo «" + leida.getValue().ruta()
                        + "» está en el respaldo pero no figura en el manifiesto.");
            }
            coincide(declarado, leida.getValue(), leida.getValue().ruta());
        }
        if (declarados.size() != leidas.size() - 1) {
            throw new RespaldoInvalidoException("Faltan en el respaldo " + (declarados.size() - (leidas.size() - 1))
                    + " archivos declarados en el manifiesto.");
        }
    }

    private static void coincide(EntradaManifiesto declarado, EntradaManifiesto leido, String nombre)
            throws RespaldoInvalidoException {
        if (declarado.tamanoBytes() != leido.tamanoBytes() || declarado.sha256() == null
                || !MessageDigest.isEqual(declarado.sha256().getBytes(StandardCharsets.UTF_8),
                        leido.sha256().getBytes(StandardCharsets.UTF_8))) {
            throw new RespaldoInvalidoException("«" + nombre + "» no coincide con el manifiesto (tamaño o SHA-256).");
        }
    }

    private static final class EntradaMedida extends FilterInputStream {

        private final MessageDigest resumen = SalidaMedida.sha256();
        private long bytes;

        EntradaMedida(InputStream origen) {
            super(origen);
        }

        @Override
        public int read() throws IOException {
            int valor = in.read();
            if (valor >= 0) {
                resumen.update((byte) valor);
                bytes++;
            }
            return valor;
        }

        @Override
        public int read(byte[] destino, int desde, int longitud) throws IOException {
            int leidos = in.read(destino, desde, longitud);
            if (leidos > 0) {
                resumen.update(destino, desde, leidos);
                bytes += leidos;
            }
            return leidos;
        }

        @Override
        public long skip(long cantidad) throws IOException {
            long saltados = 0;
            byte[] temporal = new byte[8192];
            while (saltados < cantidad) {
                int leidos = read(temporal, 0, (int) Math.min(temporal.length, cantidad - saltados));
                if (leidos < 0) {
                    break;
                }
                saltados += leidos;
            }
            return saltados;
        }

        @Override
        public boolean markSupported() {
            return false;
        }

        @Override
        public void close() {
        }

        EntradaManifiesto entrada(String ruta) {
            return new EntradaManifiesto(ruta, bytes, HexFormat.of().formatHex(resumen.digest()));
        }
    }
}
