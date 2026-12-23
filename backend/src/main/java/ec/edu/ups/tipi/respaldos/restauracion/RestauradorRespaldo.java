package ec.edu.ups.tipi.respaldos.restauracion;

import ch.qos.logback.classic.Level;
import ec.edu.ups.tipi.respaldos.ClaveRespaldo;
import ec.edu.ups.tipi.respaldos.ConexionBase;
import ec.edu.ups.tipi.respaldos.EjecutorPgDump;
import ec.edu.ups.tipi.respaldos.EntradaManifiesto;
import ec.edu.ups.tipi.respaldos.LecturaRespaldo;
import ec.edu.ups.tipi.respaldos.LectorRespaldo;
import ec.edu.ups.tipi.respaldos.ManifiestoRespaldo;
import ec.edu.ups.tipi.respaldos.RespaldoInvalidoException;
import ec.edu.ups.tipi.respaldos.VerificacionRespaldo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

public final class RestauradorRespaldo {

    public static final int CORRECTO = 0;
    public static final int RESPALDO_INVALIDO = 1;
    public static final int USO_INCORRECTO = 2;
    public static final int DESTINO_RECHAZADO = 3;
    public static final int FALLO_RESTAURACION = 4;
    public static final String VARIABLE_CLAVE = "RESPALDO_CLAVE";
    public static final String VARIABLE_CONTRASENA = "PGPASSWORD";
    public static final String VARIABLE_PG_RESTORE = "RESPALDO_PG_RESTORE";
    public static final String VARIABLE_TIEMPO_MAXIMO = "RESPALDO_TIEMPO_MAXIMO_MINUTOS";
    static final int BLOQUE_RETENIDO = 1 << 16;
    private static final int MINUTOS_POR_DEFECTO = 30;
    private static final java.util.logging.Logger REGISTRO_JDBC = java.util.logging.Logger.getLogger("org.postgresql");

    public interface Dependencias {

        EjecutorPgRestore pgRestore(String ejecutable, ConexionBase conexion, String usuario, String contrasena,
                                    Duration tiempoMaximo);

        BaseDestino base(ConexionBase conexion, String usuario, String contrasena);
    }

    private final Entorno entorno;
    private final Dependencias dependencias;
    private final PrintStream salida;
    private final PrintStream errores;
    private final List<String> secretos = new ArrayList<>();

    public RestauradorRespaldo(Entorno entorno, Dependencias dependencias, PrintStream salida, PrintStream errores) {
        this.entorno = entorno;
        this.dependencias = dependencias;
        this.salida = salida;
        this.errores = errores;
    }

    public static void main(String[] argumentos) {
        silenciarRegistros();
        int codigo = new RestauradorRespaldo(Entorno.delSistema(), dependenciasReales(), System.out, System.err)
                .ejecutar(argumentos);
        System.out.flush();
        System.err.flush();
        System.exit(codigo);
    }

    public static Dependencias dependenciasReales() {
        return new Dependencias() {
            @Override
            public EjecutorPgRestore pgRestore(String ejecutable, ConexionBase conexion, String usuario,
                                               String contrasena, Duration tiempoMaximo) {
                return new EjecutorPgRestoreLocal(ejecutable, conexion, usuario, contrasena, tiempoMaximo);
            }

            @Override
            public BaseDestino base(ConexionBase conexion, String usuario, String contrasena) {
                return new BaseDestinoJdbc(conexion, usuario, contrasena);
            }
        };
    }

    public int ejecutar(String[] argumentos) {
        ArgumentosRestauracion leidos;
        try {
            leidos = ArgumentosRestauracion.leer(argumentos);
        } catch (FalloRestauracion e) {
            error(e.getMessage());
            error("Use --ayuda para ver la sintaxis.");
            return e.codigo();
        }
        if (leidos.ayuda()) {
            ayuda();
            return CORRECTO;
        }
        boolean verificar = ArgumentosRestauracion.VERIFICAR.equals(leidos.subcomando());
        try {
            return verificar ? verificar(leidos) : restaurar(leidos);
        } catch (FalloRestauracion e) {
            error(e.getMessage());
            return e.codigo();
        } catch (RuntimeException e) {
            error("Error inesperado (" + e.getClass().getSimpleName() + "): " + e.getMessage());
            return verificar ? RESPALDO_INVALIDO : FALLO_RESTAURACION;
        }
    }

    private int verificar(ArgumentosRestauracion argumentos) throws FalloRestauracion {
        Path archivo = exigirArchivo(argumentos.archivo());
        byte[] clave = leerClave();
        try {
            imprimir("Verificando " + archivo.getFileName() + " sin escribir nada en el disco...");
            long marca = System.nanoTime();
            LecturaRespaldo lectura;
            try {
                lectura = LecturaRespaldo.verificar(archivo, clave);
            } catch (IOException e) {
                imprimir("  Resultado:              FALLIDA");
                throw new FalloRestauracion(RESPALDO_INVALIDO, "El respaldo no superó la verificación: "
                        + e.getMessage(), e);
            }
            VerificacionRespaldo verificacion = lectura.verificacion();
            ManifiestoRespaldo manifiesto = verificacion.manifiesto();
            imprimir("  Archivo:                " + archivo.getFileName());
            imprimir("  Tamaño:                 " + InformeRestauracion.bytes(lectura.tamanoBytes()));
            imprimir("  SHA-256 del archivo:    " + lectura.sha256());
            imprimir("  Huella de la clave:     " + ClaveRespaldo.huellaHex(clave));
            imprimir("  Fecha del respaldo:     " + manifiesto.inicio() + " (" + manifiesto.zonaHoraria() + ")");
            imprimir("  Versión de esquema:     " + manifiesto.versionEsquema());
            imprimir("  Servidor de origen:     PostgreSQL " + manifiesto.versionServidor());
            imprimir("  pg_dump de origen:      " + manifiesto.versionPgDump());
            imprimir("  Versión de aplicación:  " + manifiesto.versionAplicacion());
            imprimir("  Cantidad de archivos:   " + manifiesto.cantidadArchivos());
            imprimir("  Bytes verificados:      " + InformeRestauracion.bytes(verificacion.bytesVerificados())
                    + " (base.dump " + InformeRestauracion.bytes(manifiesto.base().tamanoBytes()) + ")");
            imprimir("  Duración:               " + InformeRestauracion.segundos(desde(marca)));
            imprimir("  Resultado:              CORRECTA");
            return CORRECTO;
        } finally {
            Arrays.fill(clave, (byte) 0);
        }
    }

    private int restaurar(ArgumentosRestauracion argumentos) throws FalloRestauracion {
        long inicio = System.nanoTime();
        Path archivo = exigirArchivo(argumentos.archivo());
        Path destino = DestinoRestauracion.normalizar(argumentos.archivosDestino());
        String nombre = archivo.toFile().getName();
        byte[] clave = leerClave();
        String contrasena = leerContrasena(argumentos.usuario());
        try {
            ConexionBase conexion = new ConexionBase(argumentos.host(), argumentos.puerto(), argumentos.base());
            String ejecutable = argumentos.pgRestore() != null ? argumentos.pgRestore()
                    : valorO(entorno.variable(VARIABLE_PG_RESTORE), "pg_restore");
            EjecutorPgRestore pgRestore = dependencias.pgRestore(ejecutable, conexion, argumentos.usuario(),
                    contrasena, tiempoMaximo());
            BaseDestino base = dependencias.base(conexion, argumentos.usuario(), contrasena);
            InformeRestauracion informe = new InformeRestauracion();

            imprimir("Restauración de " + nombre + " en la base «" + argumentos.base() + "» de " + argumentos.host()
                    + ":" + argumentos.puerto() + " y en la carpeta " + destino);
            DestinoRestauracion.comprobarCarpeta(destino);
            int mayorPgRestore = versionPgRestore(pgRestore);
            int mayorDestino = versionServidorDestino(base, argumentos, contrasena);
            DestinoRestauracion.comprobarBase(base, argumentos.base(), contrasena);
            imprimir("Destino vacío y accesible: pg_restore " + mayorPgRestore + ", servidor destino PostgreSQL "
                    + mayorDestino + ".");

            imprimir("Primera pasada: verificación completa del respaldo...");
            long marca = System.nanoTime();
            LecturaRespaldo primera;
            try {
                primera = LecturaRespaldo.verificar(archivo, clave);
            } catch (IOException e) {
                throw new FalloRestauracion(RESPALDO_INVALIDO, "El respaldo no superó la verificación: "
                        + e.getMessage() + " No se tocó la base ni la carpeta destino.", e);
            }
            informe.etapa(InformeRestauracion.VERIFICACION, desde(marca));
            ManifiestoRespaldo manifiesto = primera.verificacion().manifiesto();
            comprobarCompatibilidad(manifiesto, mayorPgRestore, mayorDestino);
            CierreRespaldoRestaurado cierre;
            try {
                cierre = CierreRespaldoRestaurado.preparar(nombre, manifiesto, primera.tamanoBytes(), primera.sha256());
            } catch (RespaldoInvalidoException e) {
                throw new FalloRestauracion(RESPALDO_INVALIDO, e.getMessage(), e);
            }
            imprimir("Respaldo íntegro: esquema " + manifiesto.versionEsquema() + ", "
                    + manifiesto.cantidadArchivos() + " archivos.");

            DestinoRestauracion.comprobarCarpeta(destino);
            DestinoRestauracion.comprobarBase(base, argumentos.base(), contrasena);
            imprimir("Segunda pasada: pg_restore por la entrada estándar y archivos...");
            segundaPasada(archivo, clave, primera, pgRestore, destino, informe);

            imprimir("Comprobación posterior...");
            marca = System.nanoTime();
            ComprobacionRestauracion.Resultado comprobacion;
            try {
                comprobacion = ComprobacionRestauracion.comprobar(base, destino, manifiesto.versionEsquema(),
                        manifiesto.archivos());
            } catch (SQLException | IOException e) {
                throw new FalloRestauracion(FALLO_RESTAURACION, "No se pudo completar la comprobación posterior: "
                        + ocultar(e.getMessage()) + " La base y la carpeta quedaron restauradas sin comprobar.", e);
            }
            describir(comprobacion, informe);
            if (!comprobacion.correcta()) {
                informe.etapa(InformeRestauracion.COMPROBACION, desde(marca));
                imprimirInforme(informe, nombre, primera, argumentos, destino, inicio,
                        "FALLIDA: la comprobación encontró diferencias; no se cerró la fila del respaldo ni se "
                                + "registró la restauración en la auditoría.");
                return FALLO_RESTAURACION;
            }
            String detalle = "archivo=" + nombre + ", fechaRespaldo=" + manifiesto.inicio() + ", duracionSegundos="
                    + String.format(Locale.ROOT, "%.1f", desde(inicio).toMillis() / 1000.0);
            CierreRespaldoRestaurado.Resultado cerrado;
            try {
                cerrado = base.cerrarRespaldo(cierre, detalle);
            } catch (SQLException e) {
                throw new FalloRestauracion(FALLO_RESTAURACION, "No se pudo cerrar la fila del respaldo ni registrar "
                        + "la auditoría: " + ocultar(e.getMessage()), e);
            }
            informe.etapa(InformeRestauracion.COMPROBACION, desde(marca));
            describir(cerrado, nombre, informe);
            imprimirInforme(informe, nombre, primera, argumentos, destino, inicio, comprobacion.conAdvertencias()
                    ? "CORRECTA, con advertencias: la base registra archivos que ya faltaban o diferían en el origen."
                    : "CORRECTA");
            return CORRECTO;
        } finally {
            Arrays.fill(clave, (byte) 0);
        }
    }

    private void segundaPasada(Path archivo, byte[] clave, LecturaRespaldo primera, EjecutorPgRestore pgRestore,
                               Path destino, InformeRestauracion informe) throws FalloRestauracion {
        ManifiestoRespaldo manifiesto = primera.verificacion().manifiesto();
        Path temporal = DestinoRestauracion.carpetaTemporal(destino);
        AtomicBoolean baseRestaurada = new AtomicBoolean();
        AtomicLong finPgRestore = new AtomicLong();
        long marca = System.nanoTime();
        try {
            crearTemporal(temporal);
            LecturaRespaldo segunda = LecturaRespaldo.leer(archivo, clave, (entrada, contenido) -> {
                if (LectorRespaldo.ENTRADA_BASE.equals(entrada)) {
                    pgRestore.restaurar(estandar -> copiarRetenido(contenido, estandar, manifiesto.base()));
                    baseRestaurada.set(true);
                    finPgRestore.set(System.nanoTime());
                } else {
                    escribir(temporal, entrada.substring(LectorRespaldo.CARPETA_ARCHIVOS.length()), contenido);
                }
            });
            if (!baseRestaurada.get()) {
                throw new RespaldoInvalidoException("El respaldo no contiene " + LectorRespaldo.ENTRADA_BASE + ".");
            }
            if (!segunda.sha256().equals(primera.sha256()) || !segunda.verificacion().manifiesto().equals(manifiesto)) {
                throw new RespaldoInvalidoException("El archivo de respaldo cambió entre la verificación y la "
                        + "restauración.");
            }
            publicar(temporal, destino);
        } catch (IOException | RuntimeException e) {
            borrarArbol(temporal);
            String estadoBase = baseRestaurada.get()
                    ? "pg_restore ya había confirmado su transacción: la base destino quedó restaurada completa pero "
                    + "sin sus archivos; elimínela y créela de nuevo (dropdb y createdb) antes de reintentar."
                    : "pg_restore no confirmó su transacción única: la base destino quedó vacía.";
            throw new FalloRestauracion(FALLO_RESTAURACION, "La restauración se detuvo: " + ocultar(e.getMessage())
                    + " " + estadoBase + " Se borró la carpeta temporal " + temporal + ".", e);
        }
        long fin = System.nanoTime();
        informe.etapa(InformeRestauracion.PG_RESTORE, Duration.ofNanos(finPgRestore.get() - marca));
        informe.etapa(InformeRestauracion.ARCHIVOS, Duration.ofNanos(fin - finPgRestore.get()));
    }

    static void copiarRetenido(InputStream contenido, OutputStream destino, EntradaManifiesto esperado)
            throws IOException {
        MessageDigest resumen;
        try {
            resumen = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("El algoritmo SHA-256 no está disponible", e);
        }
        byte[] retenido = new byte[BLOQUE_RETENIDO];
        byte[] bufer = new byte[BLOQUE_RETENIDO];
        int enRetenido = 0;
        long total = 0;
        int leidos;
        while ((leidos = contenido.readNBytes(bufer, 0, bufer.length)) > 0) {
            resumen.update(bufer, 0, leidos);
            total += leidos;
            if (enRetenido > 0) {
                destino.write(retenido, 0, enRetenido);
            }
            byte[] intercambio = retenido;
            retenido = bufer;
            bufer = intercambio;
            enRetenido = leidos;
        }
        String sha256 = HexFormat.of().formatHex(resumen.digest());
        if (total != esperado.tamanoBytes() || !sha256.equals(esperado.sha256())) {
            throw new RespaldoInvalidoException(LectorRespaldo.ENTRADA_BASE + " no coincide con el manifiesto "
                    + "verificado en la primera pasada; se detuvo pg_restore antes de entregarle el último bloque.");
        }
        if (enRetenido > 0) {
            destino.write(retenido, 0, enRetenido);
        }
        destino.flush();
    }

    private static void crearTemporal(Path temporal) throws IOException {
        Path padre = temporal.getParent();
        if (padre != null) {
            Files.createDirectories(padre);
        }
        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            Files.createDirectory(temporal, PosixFilePermissions.asFileAttribute(
                    PosixFilePermissions.fromString("rwx------")));
        } else {
            Files.createDirectory(temporal);
        }
    }

    private static void escribir(Path raiz, String ruta, InputStream contenido) throws IOException {
        if (!LectorRespaldo.rutaRelativaSegura(ruta)) {
            throw new RespaldoInvalidoException("El respaldo contiene una ruta de archivo no permitida.");
        }
        Path archivo = raiz.resolve(ruta).normalize();
        Path carpeta = archivo.getParent();
        if (!archivo.startsWith(raiz) || archivo.equals(raiz) || carpeta == null) {
            throw new RespaldoInvalidoException("El respaldo contiene una ruta de archivo fuera de la carpeta destino.");
        }
        Files.createDirectories(carpeta);
        try (OutputStream salidaArchivo = Files.newOutputStream(archivo, StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE)) {
            contenido.transferTo(salidaArchivo);
        }
    }

    private void publicar(Path temporal, Path destino) throws IOException {
        if (!destino.equals(temporal.getParent())) {
            Files.move(temporal, destino, StandardCopyOption.ATOMIC_MOVE);
            return;
        }
        List<Path> movidos = new ArrayList<>();
        try (Stream<Path> hijos = Files.list(temporal)) {
            for (Path hijo : hijos.toList()) {
                Path ubicado = destino.resolve(temporal.relativize(hijo));
                Files.move(hijo, ubicado, StandardCopyOption.ATOMIC_MOVE);
                movidos.add(ubicado);
            }
        } catch (IOException | RuntimeException e) {
            movidos.forEach(this::borrarArbol);
            throw e;
        }
        Files.delete(temporal);
    }

    private void borrarArbol(Path ruta) {
        if (!Files.exists(ruta, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (Stream<Path> recorrido = Files.walk(ruta)) {
            for (Path elemento : recorrido.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(elemento);
            }
        } catch (IOException | RuntimeException e) {
            error("No se pudo borrar " + ruta + " (" + e.getMessage() + "). Bórrela a mano: puede contener datos "
                    + "personales en claro.");
        }
    }

    private int versionPgRestore(EjecutorPgRestore pgRestore) throws FalloRestauracion {
        String version;
        try {
            version = pgRestore.version();
        } catch (IOException e) {
            throw new FalloRestauracion(FALLO_RESTAURACION, ocultar(e.getMessage()), e);
        }
        try {
            return EjecutorPgDump.versionMayor(version);
        } catch (IllegalArgumentException e) {
            throw new FalloRestauracion(FALLO_RESTAURACION, "No se reconoce la versión de pg_restore: " + version, e);
        }
    }

    private int versionServidorDestino(BaseDestino base, ArgumentosRestauracion argumentos, String contrasena)
            throws FalloRestauracion {
        try {
            return base.versionMayorServidor();
        } catch (SQLException e) {
            throw new FalloRestauracion(DESTINO_RECHAZADO, "No se pudo conectar a la base destino «"
                    + argumentos.base() + "» en " + argumentos.host() + ":" + argumentos.puerto() + ": "
                    + EjecutorPgDump.ocultarSecretos(e.getMessage(), contrasena), e);
        }
    }

    static void comprobarCompatibilidad(ManifiestoRespaldo manifiesto, int mayorPgRestore, int mayorDestino)
            throws FalloRestauracion {
        int mayorPgDump;
        int mayorOrigen;
        try {
            mayorPgDump = EjecutorPgDump.versionMayor(manifiesto.versionPgDump());
            mayorOrigen = EjecutorPgDump.versionMayor(manifiesto.versionServidor());
        } catch (IllegalArgumentException e) {
            throw new FalloRestauracion(RESPALDO_INVALIDO, "El manifiesto no tiene versiones de PostgreSQL legibles.", e);
        }
        int requerida = Math.max(mayorPgDump, mayorOrigen);
        if (mayorPgRestore < requerida) {
            throw new FalloRestauracion(DESTINO_RECHAZADO, "pg_restore " + mayorPgRestore + " no puede leer este "
                    + "respaldo: lo generó " + manifiesto.versionPgDump() + " desde PostgreSQL "
                    + manifiesto.versionServidor() + ", y pg_restore solo lee volcados de su misma versión mayor o "
                    + "anteriores. Use pg_restore " + requerida + " o superior con --pg-restore o RESPALDO_PG_RESTORE.");
        }
        if (mayorDestino < mayorOrigen) {
            throw new FalloRestauracion(DESTINO_RECHAZADO, "El servidor destino es PostgreSQL " + mayorDestino
                    + " y el respaldo viene de PostgreSQL " + manifiesto.versionServidor() + "; PostgreSQL no "
                    + "garantiza restaurar en una versión mayor anterior. Use un servidor " + mayorOrigen
                    + " o superior.");
        }
    }

    private void describir(ComprobacionRestauracion.Resultado comprobacion, InformeRestauracion informe) {
        informe.detalle("  Esquema Flyway:         " + valorO(comprobacion.versionFlyway(), "sin historial")
                + " (esperado " + comprobacion.versionEsperada() + ")"
                + (comprobacion.versionCoincide() ? ", coincide" : ", NO coincide"));
        informe.detalle("  Archivos comprobados:   " + comprobacion.rutasRevisadas() + " rutas registradas; faltantes "
                + comprobacion.faltantes() + ", con SHA-256 distinto " + comprobacion.distintas());
        comprobacion.ejemplosFaltantes().forEach(d -> informe.detalle("    Falta:    " + d));
        comprobacion.ejemplosDistintas().forEach(d -> informe.detalle("    Distinto: " + d));
        if (comprobacion.conAdvertencias()) {
            informe.detalle("  Heredado del origen:    " + comprobacion.ausentesEnOrigen()
                    + " rutas sin archivo en el respaldo y " + comprobacion.distintasEnOrigen()
                    + " con un SHA-256 registrado que ya no coincidía; se restauraron tal como estaban");
            comprobacion.ejemplosAusentesEnOrigen().forEach(d -> informe.detalle("    Ya faltaba:  " + d));
            comprobacion.ejemplosDistintasEnOrigen().forEach(d -> informe.detalle("    Ya difería:  " + d));
        }
        informe.detalle("  Filas restauradas:");
        for (Map.Entry<String, Long> conteo : comprobacion.conteos().entrySet()) {
            informe.detalle("    " + String.format(Locale.ROOT, "%-27s", conteo.getKey())
                    + (conteo.getValue() == null ? "no existe" : String.valueOf(conteo.getValue())));
        }
    }

    private void describir(CierreRespaldoRestaurado.Resultado cerrado, String nombre, InformeRestauracion informe) {
        if (cerrado.cerrado()) {
            informe.detalle("  Fila del respaldo:      id " + cerrado.respaldoId() + " pasó de EN_CURSO a COMPLETADO");
        } else if (cerrado.respaldoId() != null) {
            informe.detalle("  Fila del respaldo:      id " + cerrado.respaldoId() + " ya estaba "
                    + cerrado.estadoAnterior() + "; no se modificó");
        } else {
            informe.detalle("  Fila del respaldo:      no hay una fila con el nombre " + nombre
                    + " (¿se renombró el archivo?)");
        }
        informe.detalle("  Auditoría:              se registró " + CierreRespaldoRestaurado.ACCION);
    }

    private void imprimirInforme(InformeRestauracion informe, String nombre, LecturaRespaldo primera,
                                 ArgumentosRestauracion argumentos, Path destino, long inicio, String resultado) {
        for (String linea : informe.lineas(nombre, primera.tamanoBytes(), primera.verificacion().manifiesto(),
                argumentos.base() + " en " + argumentos.host() + ":" + argumentos.puerto(), destino.toString(),
                desde(inicio), resultado)) {
            imprimir(linea);
        }
    }

    private byte[] leerClave() throws FalloRestauracion {
        String texto = entorno.variable(VARIABLE_CLAVE);
        if (texto == null || texto.isBlank()) {
            char[] leida = entorno.leerOculto("Clave del respaldo (Base64): ");
            if (leida == null) {
                throw new FalloRestauracion(USO_INCORRECTO, "Defina RESPALDO_CLAVE o ejecute la herramienta en una "
                        + "consola para escribir la clave sin mostrarla.");
            }
            texto = new String(leida);
            Arrays.fill(leida, ' ');
        }
        texto = texto.trim();
        if (texto.length() >= 3) {
            secretos.add(texto);
        }
        try {
            return ClaveRespaldo.decodificar(texto);
        } catch (IllegalArgumentException e) {
            throw new FalloRestauracion(USO_INCORRECTO, ocultar(e.getMessage()));
        }
    }

    private String leerContrasena(String usuario) {
        String texto = entorno.variable(VARIABLE_CONTRASENA);
        if (texto == null) {
            char[] leida = entorno.leerOculto("Contraseña de PostgreSQL para " + usuario + ": ");
            texto = leida == null ? "" : new String(leida);
            if (leida != null) {
                Arrays.fill(leida, ' ');
            }
        }
        if (texto.length() >= 3) {
            secretos.add(texto);
        }
        return texto;
    }

    private Duration tiempoMaximo() throws FalloRestauracion {
        String texto = entorno.variable(VARIABLE_TIEMPO_MAXIMO);
        if (texto == null || texto.isBlank()) {
            return Duration.ofMinutes(MINUTOS_POR_DEFECTO);
        }
        try {
            int minutos = Integer.parseInt(texto.trim());
            if (minutos < 1) {
                throw new NumberFormatException();
            }
            return Duration.ofMinutes(minutos);
        } catch (NumberFormatException e) {
            throw new FalloRestauracion(USO_INCORRECTO, VARIABLE_TIEMPO_MAXIMO + " debe ser un número de minutos mayor "
                    + "que cero.");
        }
    }

    private static Path exigirArchivo(Path archivo) throws FalloRestauracion {
        if (archivo == null || !Files.isRegularFile(archivo)) {
            throw new FalloRestauracion(USO_INCORRECTO, "No existe el archivo de respaldo " + archivo + ".");
        }
        return archivo.toAbsolutePath().normalize();
    }

    private void ayuda() {
        imprimir("Herramienta de verificación y restauración de respaldos .tipibak de TIPI 3.0");
        imprimir("");
        imprimir("  verificar --archivo RESPALDO.tipibak");
        imprimir("  restaurar --archivo RESPALDO.tipibak [--host localhost] [--puerto 5432] --usuario USUARIO");
        imprimir("            --base BASE --archivos-destino CARPETA --confirmar BASE [--pg-restore RUTA]");
        imprimir("");
        imprimir("La clave sale de RESPALDO_CLAVE y la contraseña de PostgreSQL de PGPASSWORD; si faltan, se piden");
        imprimir("sin mostrarlas. Nunca se aceptan como argumento. La base destino debe existir y estar vacía, y la");
        imprimir("carpeta destino no debe existir o estar vacía: la restauración nunca sobrescribe nada.");
        imprimir("Códigos de salida: 0 correcto, 1 respaldo inválido, 2 uso incorrecto, 3 destino no vacío o");
        imprimir("rechazado, 4 fallo de pg_restore o de la comprobación posterior.");
    }

    private void imprimir(String linea) {
        salida.println(ocultar(linea));
    }

    private void error(String linea) {
        errores.println(ocultar(linea));
    }

    private String ocultar(String texto) {
        if (texto == null) {
            return "";
        }
        String resultado = texto;
        for (String secreto : secretos) {
            resultado = resultado.replace(secreto, "****");
        }
        return resultado;
    }

    private static String valorO(String valor, String porDefecto) {
        return valor == null || valor.isBlank() ? porDefecto : valor;
    }

    private static Duration desde(long marca) {
        return Duration.ofNanos(System.nanoTime() - marca);
    }

    private static void silenciarRegistros() {
        Logger raiz = LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        if (raiz instanceof ch.qos.logback.classic.Logger logback) {
            logback.setLevel(Level.WARN);
        }
        REGISTRO_JDBC.setLevel(java.util.logging.Level.OFF);
    }
}
