package ec.edu.ups.tipi.respaldos.restauracion;

import ec.edu.ups.tipi.respaldos.EntradaManifiesto;
import ec.edu.ups.tipi.respaldos.LectorRespaldo;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class ComprobacionRestauracion {

    public static final List<String> TABLAS_PRINCIPALES = List.of("instituciones", "usuarios", "estudiantes", "clubes",
            "inscripciones", "actividades", "asistencias", "evidencias", "certificados", "respaldos", "auditoria");
    public static final int MAXIMO_LISTADO = 10;

    private ComprobacionRestauracion() {
    }

    public record Diferencia(String tabla, long id, String ruta) {

        @Override
        public String toString() {
            return tabla + " id=" + id + " ruta=" + ruta;
        }
    }

    public record Resultado(String versionEsperada,
                            String versionFlyway,
                            int rutasRevisadas,
                            int faltantes,
                            int distintas,
                            List<Diferencia> ejemplosFaltantes,
                            List<Diferencia> ejemplosDistintas,
                            int ausentesEnOrigen,
                            int distintasEnOrigen,
                            List<Diferencia> ejemplosAusentesEnOrigen,
                            List<Diferencia> ejemplosDistintasEnOrigen,
                            Map<String, Long> conteos) {

        public boolean versionCoincide() {
            return versionEsperada != null && Objects.equals(versionEsperada, versionFlyway);
        }

        public boolean correcta() {
            return versionCoincide() && faltantes == 0 && distintas == 0;
        }

        public boolean conAdvertencias() {
            return ausentesEnOrigen > 0 || distintasEnOrigen > 0;
        }
    }

    public static Resultado comprobar(BaseDestino base, Path carpeta, String versionEsperada,
                                      List<EntradaManifiesto> respaldados) throws SQLException, IOException {
        Map<String, String> enRespaldo = new HashMap<>();
        for (EntradaManifiesto entrada : respaldados) {
            enRespaldo.put(entrada.ruta(), entrada.sha256().toLowerCase(Locale.ROOT));
        }
        String versionFlyway = base.ultimaVersionFlyway();
        Path raiz = carpeta.toAbsolutePath().normalize();
        int revisadas = 0;
        Acumulado faltantes = new Acumulado();
        Acumulado distintas = new Acumulado();
        Acumulado ausentesEnOrigen = new Acumulado();
        Acumulado distintasEnOrigen = new Acumulado();
        for (RutaRegistrada registrada : base.rutasRegistradas()) {
            revisadas++;
            Diferencia diferencia = new Diferencia(registrada.tabla(), registrada.id(), registrada.ruta());
            String respaldado = enRespaldo.get(registrada.ruta());
            Path archivo = ubicar(raiz, registrada.ruta());
            if (archivo == null || !Files.isRegularFile(archivo, LinkOption.NOFOLLOW_LINKS)) {
                (respaldado == null ? ausentesEnOrigen : faltantes).sumar(diferencia);
                continue;
            }
            String restaurado = sha256(archivo);
            String registrado = registrada.hash() == null ? null : registrada.hash().toLowerCase(Locale.ROOT);
            if (restaurado.equals(registrado)) {
                continue;
            }
            (restaurado.equals(respaldado) ? distintasEnOrigen : distintas).sumar(diferencia);
        }
        return new Resultado(versionEsperada, versionFlyway, revisadas,
                faltantes.cantidad, distintas.cantidad, faltantes.ejemplos(), distintas.ejemplos(),
                ausentesEnOrigen.cantidad, distintasEnOrigen.cantidad,
                ausentesEnOrigen.ejemplos(), distintasEnOrigen.ejemplos(),
                base.conteos(TABLAS_PRINCIPALES));
    }

    private static Path ubicar(Path raiz, String ruta) {
        if (!LectorRespaldo.rutaRelativaSegura(ruta)) {
            return null;
        }
        Path archivo = raiz.resolve(ruta).normalize();
        return archivo.startsWith(raiz) ? archivo : null;
    }

    static String sha256(Path archivo) throws IOException {
        MessageDigest resumen;
        try {
            resumen = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("El algoritmo SHA-256 no está disponible", e);
        }
        byte[] bufer = new byte[1 << 16];
        try (InputStream entrada = Files.newInputStream(archivo)) {
            int leidos;
            while ((leidos = entrada.read(bufer)) >= 0) {
                resumen.update(bufer, 0, leidos);
            }
        }
        return HexFormat.of().formatHex(resumen.digest());
    }

    private static final class Acumulado {

        private int cantidad;
        private final List<Diferencia> ejemplos = new ArrayList<>();

        void sumar(Diferencia diferencia) {
            cantidad++;
            if (ejemplos.size() < MAXIMO_LISTADO) {
                ejemplos.add(diferencia);
            }
        }

        List<Diferencia> ejemplos() {
            return List.copyOf(ejemplos);
        }
    }
}
