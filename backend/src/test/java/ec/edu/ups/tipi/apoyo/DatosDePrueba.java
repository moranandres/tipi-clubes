package ec.edu.ups.tipi.apoyo;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.UUID;

public class DatosDePrueba {

    public static final String CLAVE = "ClavePrueba2026";

    private static final SecureRandom AZAR = new SecureRandom();
    private static final String ALFABETO_VERIFICACION = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    private static final String[] NOMBRES = {"Ariana", "Bruno", "Camila", "Dario", "Elena", "Fabian", "Gema",
            "Hugo", "Ines", "Joel", "Karen", "Lenin", "Mireya", "Nahuel", "Olga", "Pablo"};
    private static final String[] APELLIDOS = {"Zambrano Vera", "Quinde Ortiz", "Pazmino Leon", "Yagual Rosado",
            "Tomala Cedeno", "Sornoza Mite", "Villon Pincay", "Muentes Ayala"};

    private final JdbcTemplate jdbc;
    private final String hashClave;
    private final Path almacenamiento;

    public DatosDePrueba(JdbcTemplate jdbc, PasswordEncoder codificador, String directorioAlmacenamiento) {
        this.jdbc = jdbc;
        this.hashClave = codificador.encode(CLAVE);
        this.almacenamiento = Paths.get(directorioAlmacenamiento).toAbsolutePath().normalize();
    }

    public JdbcTemplate jdbc() {
        return jdbc;
    }

    public Path almacenamiento() {
        return almacenamiento;
    }

    public Long institucion() {
        for (int intento = 0; intento < 50; intento++) {
            String amie = String.format("09H9%04d", AZAR.nextInt(10000));
            try {
                return jdbc.queryForObject("""
                        insert into instituciones (codigo_amie, nombre, provincia, canton, estado_adhesion, fecha_adhesion)
                        values (?, ?, 'Guayas', 'Guayaquil', 'ADHERIDA', current_date - 90) returning id
                        """, Long.class, amie, "Unidad Educativa Sintetica " + amie);
            } catch (DuplicateKeyException e) {
                continue;
            }
        }
        throw new IllegalStateException("No se encontró un código AMIE libre con el prefijo 09H9");
    }

    public Integer periodo() {
        return jdbc.queryForObject("""
                insert into periodos_academicos (nombre, fecha_inicio, fecha_fin)
                values (?, current_date - 60, current_date + 120) returning id
                """, Integer.class, "B7 " + sufijo());
    }

    public Cuenta usuario(String rol, Long institucion) {
        return usuario(rol, institucion, false);
    }

    public Cuenta usuario(String rol, Long institucion, boolean debeCambiarPassword) {
        String usuario = "b7_" + rol.toLowerCase().replace("_institucional", "") + "_" + sufijo();
        Long id = jdbc.queryForObject("""
                insert into usuarios (username, email, password_hash, nombres, apellidos, rol_id, institucion_id,
                    debe_cambiar_password)
                values (?, ?, ?, ?, ?, (select id from roles where codigo = ?), ?, ?)
                returning id
                """, Long.class, usuario, usuario + "@prueba.tipi.test", hashClave, nombre(), apellido(), rol,
                institucion, debeCambiarPassword);
        return new Cuenta(id, usuario, rol, institucion);
    }

    public Long docente(Long institucion, Long usuarioId) {
        return jdbc.queryForObject("""
                insert into docentes (institucion_id, usuario_id, nombres, apellidos) values (?, ?, ?, ?) returning id
                """, Long.class, institucion, usuarioId, nombre(), apellido());
    }

    public Long club(Long institucion, Integer periodo, Long docente, int cupo) {
        return jdbc.queryForObject("""
                insert into clubes (institucion_id, periodo_id, docente_id, nombre, objetivo, cupo_maximo, estado)
                values (?, ?, ?, ?, 'Construir y programar robots', ?, 'ACTIVO') returning id
                """, Long.class, institucion, periodo, docente, "Club B7 " + sufijo(), cupo);
    }

    public Long estudiante(Long institucion) {
        return jdbc.queryForObject("""
                insert into estudiantes (nombres, apellidos, institucion_id, curso)
                values (?, ?, ?, 'EGB_8') returning id
                """, Long.class, nombre(), apellido(), institucion);
    }

    public Long estudianteAutorizado(Long institucion) {
        Long estudiante = estudiante(institucion);
        autorizarParticipacion(estudiante, false);
        return estudiante;
    }

    public Path autorizarParticipacion(Long estudiante, boolean conArchivoYRepresentante) {
        String ruta = "autorizaciones/b7/" + UUID.randomUUID() + ".pdf";
        byte[] contenido = ("%PDF-1.4 autorizacion sintetica " + ruta).getBytes(StandardCharsets.UTF_8);
        Path archivo = null;
        if (conArchivoYRepresentante) {
            archivo = escribir(ruta, contenido);
        }
        jdbc.update("""
                insert into autorizaciones_estudiante (estudiante_id, tipo, estado, fecha_registro, documento_ruta,
                    documento_nombre, documento_tipo, documento_tamano, documento_hash, documento_subido_en,
                    documento_subido_por, registrado_por, representante_nombres, representante_apellidos,
                    representante_cedula, representante_parentesco, representante_telefono, representante_correo)
                values (?, 'PARTICIPACION', 'OTORGADA', current_date - 40, ?, 'autorizacion-sintetica.pdf',
                    'application/pdf', ?, ?, now(), 1, 1, ?, ?, ?, ?, ?, ?)
                """, estudiante, ruta, contenido.length, HexFormat.of().formatHex(sha256(contenido)),
                conArchivoYRepresentante ? nombre() : null,
                conArchivoYRepresentante ? apellido() : null,
                conArchivoYRepresentante ? cedula() : null,
                conArchivoYRepresentante ? "MADRE" : null,
                conArchivoYRepresentante ? "09" + String.format("%08d", AZAR.nextInt(100_000_000)) : null,
                conArchivoYRepresentante ? "representante." + sufijo() + "@prueba.tipi.test" : null);
        return archivo;
    }

    public Long curso(Long club, Long institucion, int cupo) {
        Long curso = jdbc.queryForObject("""
                insert into cursos (club_id, institucion_id, nombre, nivel, modalidad, lugar, fecha_inicio, fecha_fin,
                    cupo_maximo, estado)
                values (?, ?, ?, 'PRINCIPIANTE', 'PRESENCIAL', 'Laboratorio', current_date - 10, current_date + 60,
                    ?, 'PLANIFICADO') returning id
                """, Long.class, club, institucion, "Curso B7 " + sufijo(), cupo);
        jdbc.update("""
                insert into horarios (curso_id, dia_semana, hora_inicio, hora_fin, tipo_sesion)
                values (?, 2, '15:00', '16:30', 'PRESENCIAL')
                """, curso);
        jdbc.update("update cursos set estado = 'EN_CURSO' where id = ?", curso);
        return curso;
    }

    public Long solicitudEnRevision(Long estudiante, Long institucion, Long club, Long curso,
                                    Long solicitadoPor, Long revisadoPor) {
        Long id = jdbc.queryForObject("""
                insert into solicitudes_inscripcion (estudiante_id, institucion_id, club_id, curso_id, nivel,
                    motivacion, solicitado_por)
                values (?, ?, ?, ?, 'PRINCIPIANTE', 'Quiere aprender robótica en el club', ?) returning id
                """, Long.class, estudiante, institucion, club, curso, solicitadoPor);
        jdbc.update("""
                update solicitudes_inscripcion set estado = 'EN_REVISION', revisado_por = ?, fecha_revision = now()
                where id = ?
                """, revisadoPor, id);
        return id;
    }

    public Long inscripcion(Long estudiante, Long club, Long institucion, Integer periodo) {
        return jdbc.queryForObject("""
                insert into inscripciones (estudiante_id, club_id, institucion_id, periodo_id, fecha_ingreso)
                values (?, ?, ?, ?, current_date - 30) returning id
                """, Long.class, estudiante, club, institucion, periodo);
    }

    public Path escribir(String ruta, byte[] contenido) {
        Path archivo = almacenamiento.resolve(ruta);
        try {
            Files.createDirectories(archivo.getParent());
            Files.write(archivo, contenido);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return archivo;
    }

    public static String codigoVerificacion() {
        StringBuilder codigo = new StringBuilder("TIPI");
        for (int bloque = 0; bloque < 3; bloque++) {
            codigo.append('-');
            for (int i = 0; i < 4; i++) {
                codigo.append(ALFABETO_VERIFICACION.charAt(AZAR.nextInt(ALFABETO_VERIFICACION.length())));
            }
        }
        return codigo.toString();
    }

    public static String cedula() {
        int[] digitos = new int[10];
        digitos[0] = 0;
        digitos[1] = 9;
        digitos[2] = AZAR.nextInt(6);
        for (int i = 3; i < 9; i++) {
            digitos[i] = AZAR.nextInt(10);
        }
        int suma = 0;
        for (int i = 0; i < 9; i++) {
            int valor = digitos[i] * (i % 2 == 0 ? 2 : 1);
            suma += valor > 9 ? valor - 9 : valor;
        }
        digitos[9] = (10 - suma % 10) % 10;
        StringBuilder texto = new StringBuilder();
        for (int digito : digitos) {
            texto.append(digito);
        }
        return texto.toString();
    }

    public static byte[] sha256(byte[] datos) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(datos);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String sha256Hex(byte[] datos) {
        return HexFormat.of().formatHex(sha256(datos));
    }

    public static String sufijo() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private static String nombre() {
        return NOMBRES[AZAR.nextInt(NOMBRES.length)];
    }

    private static String apellido() {
        return APELLIDOS[AZAR.nextInt(APELLIDOS.length)];
    }

    public record Cuenta(Long id, String usuario, String rol, Long institucionId) {
    }
}
