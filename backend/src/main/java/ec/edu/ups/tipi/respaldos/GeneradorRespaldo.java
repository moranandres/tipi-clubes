package ec.edu.ups.tipi.respaldos;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Slf4j
@Component
public class GeneradorRespaldo {

    public static final String EXTENSION = ".tipibak";
    public static final String EXTENSION_PARCIAL = ".parcial";
    public static final Pattern PATRON_NOMBRE = Pattern.compile("tipi-respaldo-\\d{8}-\\d{6}\\.tipibak");
    static final ZoneId ZONA = ZoneId.of(RespaldoPropiedades.ZONA_HORARIA);
    private static final DateTimeFormatter FORMATO_NOMBRE = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final int BUFER_ARCHIVO = 1 << 16;

    private final Path directorioRespaldos;
    private final Path directorioArchivos;
    private final EjecutorPgDump pgDump;
    private final Clock reloj;

    @Autowired
    public GeneradorRespaldo(DirectorioRespaldos directorios, EjecutorPgDump pgDump) {
        this(directorios.respaldos(), directorios.archivos(), pgDump, Clock.system(ZONA));
    }

    public GeneradorRespaldo(Path directorioRespaldos, Path directorioArchivos, EjecutorPgDump pgDump, Clock reloj) {
        this.directorioRespaldos = directorioRespaldos.toAbsolutePath().normalize();
        this.directorioArchivos = directorioArchivos.toAbsolutePath().normalize();
        this.pgDump = pgDump;
        this.reloj = reloj;
    }

    public static String nombrePara(Instant instante) {
        return "tipi-respaldo-" + FORMATO_NOMBRE.format(instante.atZone(ZONA)) + EXTENSION;
    }

    public ResultadoRespaldo generar(String nombre, byte[] clave, MetadatosRespaldo metadatos) throws IOException {
        if (nombre == null || !PATRON_NOMBRE.matcher(nombre).matches()) {
            throw new IllegalArgumentException("Nombre de respaldo no válido: " + nombre);
        }
        Path destino = directorioRespaldos.resolve(nombre);
        Path parcial = directorioRespaldos.resolve(nombre + EXTENSION_PARCIAL);
        if (Files.exists(destino, LinkOption.NOFOLLOW_LINKS)) {
            throw new ErrorRespaldo("Ya existe un archivo de respaldo con el nombre " + nombre + ".");
        }
        Files.createDirectories(directorioRespaldos);
        ZonedDateTime inicio = ZonedDateTime.now(reloj);
        MessageDigest resumenCifrado = SalidaMedida.sha256();
        boolean listo = false;
        try {
            ManifiestoRespaldo manifiesto;
            try (OutputStream archivo = Files.newOutputStream(parcial, StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE);
                 OutputStream conResumen = new DigestOutputStream(new BufferedOutputStream(archivo, BUFER_ARCHIVO),
                         resumenCifrado);
                 ZipOutputStream zip = new ZipOutputStream(new CifradoRespaldo(conResumen, clave))) {
                zip.setLevel(Deflater.BEST_SPEED);
                zip.putNextEntry(new ZipEntry(LectorRespaldo.ENTRADA_BASE));
                SalidaMedida volcado = new SalidaMedida(zip);
                pgDump.volcar(volcado);
                zip.closeEntry();
                EntradaManifiesto base = volcado.entrada(LectorRespaldo.ENTRADA_BASE);
                List<EntradaManifiesto> archivos = agregarArchivos(zip);
                manifiesto = new ManifiestoRespaldo(ManifiestoRespaldo.FORMATO,
                        marcaDeTiempo(inicio),
                        marcaDeTiempo(ZonedDateTime.now(reloj)),
                        ZONA.getId(),
                        metadatos.versionAplicacion(),
                        metadatos.versionEsquema(),
                        metadatos.versionPgDump(),
                        metadatos.versionServidor(),
                        archivos.size(),
                        base,
                        archivos);
                zip.putNextEntry(new ZipEntry(LectorRespaldo.ENTRADA_MANIFIESTO));
                zip.write(manifiesto.aJson());
                zip.closeEntry();
                zip.finish();
            }
            try (FileChannel canal = FileChannel.open(parcial, StandardOpenOption.WRITE)) {
                canal.force(true);
            }
            long tamano = Files.size(parcial);
            Files.move(parcial, destino, StandardCopyOption.ATOMIC_MOVE);
            listo = true;
            return new ResultadoRespaldo(destino, tamano, HexFormat.of().formatHex(resumenCifrado.digest()), manifiesto);
        } finally {
            if (!listo) {
                borrar(parcial);
            }
        }
    }

    private static String marcaDeTiempo(ZonedDateTime instante) {
        return DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(instante.truncatedTo(ChronoUnit.SECONDS));
    }

    public int borrarParciales() throws IOException {
        if (!Files.isDirectory(directorioRespaldos)) {
            return 0;
        }
        int borrados = 0;
        try (Stream<Path> contenido = Files.list(directorioRespaldos)) {
            for (Path ruta : contenido.toList()) {
                String nombre = directorioRespaldos.relativize(ruta).toString();
                if (nombre.endsWith(EXTENSION_PARCIAL)
                        && PATRON_NOMBRE.matcher(nombre.substring(0, nombre.length() - EXTENSION_PARCIAL.length())).matches()
                        && Files.isRegularFile(ruta, LinkOption.NOFOLLOW_LINKS)) {
                    borrar(ruta);
                    borrados++;
                }
            }
        }
        return borrados;
    }

    private List<EntradaManifiesto> agregarArchivos(ZipOutputStream zip) throws IOException {
        List<EntradaManifiesto> entradas = new ArrayList<>();
        if (!Files.isDirectory(directorioArchivos)) {
            log.warn("La carpeta de archivos no existe; el respaldo solo contendrá la base de datos.");
            return entradas;
        }
        List<Path> rutas;
        try (Stream<Path> recorrido = Files.walk(directorioArchivos)) {
            rutas = recorrido.filter(ruta -> Files.isRegularFile(ruta, LinkOption.NOFOLLOW_LINKS)).sorted().toList();
        }
        for (Path ruta : rutas) {
            String relativa = directorioArchivos.relativize(ruta).toString().replace('\\', '/');
            if (!LectorRespaldo.rutaRelativaSegura(relativa)) {
                log.warn("Se omitió del respaldo un archivo con un nombre no admitido: {}", relativa);
                continue;
            }
            InputStream origen;
            try {
                origen = Files.newInputStream(ruta);
            } catch (NoSuchFileException e) {
                log.warn("Se omitió del respaldo un archivo eliminado durante la copia: {}", relativa);
                continue;
            }
            try (origen) {
                zip.putNextEntry(new ZipEntry(LectorRespaldo.CARPETA_ARCHIVOS + relativa));
                SalidaMedida medida = new SalidaMedida(zip);
                origen.transferTo(medida);
                zip.closeEntry();
                entradas.add(medida.entrada(relativa));
            }
        }
        return entradas;
    }

    private void borrar(Path ruta) {
        try {
            Files.deleteIfExists(ruta);
        } catch (IOException e) {
            log.error("No se pudo borrar el archivo parcial de respaldo {}: {}", ruta.getFileName(), e.getMessage());
        }
    }
}
