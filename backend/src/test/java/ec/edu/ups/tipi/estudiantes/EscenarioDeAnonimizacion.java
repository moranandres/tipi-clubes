package ec.edu.ups.tipi.estudiantes;

import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.DatosDePrueba.Cuenta;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

final class EscenarioDeAnonimizacion {

    static final String NOMBRES = "Valentina Sofía";
    static final String APELLIDOS = "Quiñónez Bravo";
    static final String TEXTO_RETIRADO = "Texto retirado al anonimizar al estudiante.";

    private final DatosDePrueba datos;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaccion;

    EscenarioDeAnonimizacion(DatosDePrueba datos, PlatformTransactionManager transacciones) {
        this.datos = datos;
        this.jdbc = datos.jdbc();
        this.transaccion = new TransactionTemplate(transacciones);
    }

    Datos crear(boolean conHomonimo, boolean conSolicitudAbierta) {
        Long institucion = datos.institucion();
        Integer periodo = datos.periodo();
        Cuenta docente = datos.usuario("DOCENTE", institucion);
        Long docenteId = datos.docente(institucion, docente.id());
        Long club = datos.club(institucion, periodo, docenteId, 20);

        Long estudiante = estudiante(institucion, NOMBRES, APELLIDOS);
        Path autorizacion = datos.autorizarParticipacion(estudiante, true);
        Path usoDeImagen = otorgarUsoDeImagen(estudiante);
        Long companero = estudiante(institucion, "Mateo", "Cedeño Ruiz");
        datos.autorizarParticipacion(companero, false);
        otorgarUsoDeImagen(companero);
        if (conHomonimo) {
            estudiante(institucion, "Valentina", "Quiñónez Mora");
        }
        Long inscripcion = datos.inscripcion(estudiante, club, institucion, periodo);
        Long inscripcionCompanero = datos.inscripcion(companero, club, institucion, periodo);
        String codigo = jdbc.queryForObject("select codigo_interno from estudiantes where id = ?", String.class,
                estudiante);

        Long actividad = jdbc.queryForObject("""
                insert into actividades (club_id, institucion_id, responsable_id, fecha, hora_inicio, hora_fin, tema,
                    objetivo, creado_por)
                values (?, ?, ?, current_date - 3, '10:00', '11:00', 'Sensores ultrasónicos', 'Medir distancias', 1)
                returning id
                """, Long.class, club, institucion, docenteId);
        jdbc.update("""
                update actividades set estado = 'EJECUTADA', resumen_ejecucion = 'Sesión completa',
                    observaciones = ?, ejecutada_por = 1, fecha_registro_ejecucion = now()
                where id = ?
                """, "Valentina Quiñónez lideró el equipo junto a Mateo Cedeño.", actividad);

        Long asistencia = jdbc.queryForObject("""
                insert into asistencias (actividad_id, club_id, estudiante_id, inscripcion_id, estado, observacion,
                    registrado_por)
                values (?, ?, ?, ?, 'JUSTIFICADO', 'Cita médica de Valentina', 1) returning id
                """, Long.class, actividad, club, estudiante, inscripcion);
        jdbc.update("""
                update asistencias set estado = 'PRESENTE', observacion = 'Llegó a tiempo', corregido_por = 1,
                    fecha_correccion = now(), motivo_correccion = 'Corrección pedida por la familia de Valentina'
                where id = ?
                """, asistencia);
        Long asistenciaCompanero = jdbc.queryForObject("""
                insert into asistencias (actividad_id, club_id, estudiante_id, inscripcion_id, estado, observacion,
                    registrado_por)
                values (?, ?, ?, ?, 'PRESENTE', ?, 1) returning id
                """, Long.class, actividad, club, companero, inscripcionCompanero,
                conHomonimo ? "Trabajó con Valentina Sofía Quiñónez Bravo y luego con Valentina"
                        : "Trabajó con Valentina Sofía Quiñónez Bravo");

        byte[] png = ("PNG fotografia propia " + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8);
        Evidencia fotoPropia = evidencia(actividad, club, institucion, "FOTOGRAFIA", "Valentina Quiñónez con el robot",
                "Valentina Quiñónez arma el robot", "valentina-quinonez.png", "image/png", ".png", png,
                List.of(estudiante));
        byte[] jpg = ("JPG fotografia compartida " + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8);
        Evidencia fotoCompartida = evidencia(actividad, club, institucion, "FOTOGRAFIA", "Equipo en la feria",
                "Valentina Quiñónez y Mateo Cedeño en la feria", "equipo.jpg", "image/jpeg", ".jpg", jpg,
                List.of(estudiante, companero));
        byte[] pdf = ("%PDF-1.4 informe " + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8);
        Evidencia documento = evidencia(actividad, club, institucion, "DOCUMENTO", "Informe del sensor",
                "Informe escrito por Valentina Quiñónez", "informe-valentina-quinonez.pdf", "application/pdf",
                ".pdf", pdf, List.of());

        Long avancePropio = jdbc.queryForObject("""
                insert into avances (club_id, institucion_id, alcance, estudiante_id, actividad_id, fecha, resultados,
                    logros, registrado_por)
                values (?, ?, 'ESTUDIANTE', ?, ?, current_date - 3, 'Valentina armó el sensor ultrasónico',
                    'Valentina Quiñónez explicó el código', 1) returning id
                """, Long.class, club, institucion, estudiante, actividad);
        Long avanceDelClub = jdbc.queryForObject("""
                insert into avances (club_id, institucion_id, alcance, actividad_id, fecha, resultados, registrado_por)
                values (?, ?, 'CLUB', ?, current_date - 3, 'Valentina Quiñónez y Mateo Cedeño ganaron la prueba', 1)
                returning id
                """, Long.class, club, institucion, actividad);
        Long proyecto = jdbc.queryForObject("""
                insert into proyectos (club_id, institucion_id, docente_id, tipo, titulo, objetivo, descripcion,
                    fecha_inicio, creado_por)
                values (?, ?, ?, 'PROTOTIPO', 'Robot seguidor de línea', 'Seguir una línea negra',
                    'Prototipo diseñado por Valentina Sofía Quiñónez Bravo con apoyo de Mateo Cedeño',
                    current_date - 20, 1) returning id
                """, Long.class, club, institucion, docenteId);

        jdbc.update("insert into proyecto_integrantes (proyecto_id, estudiante_id) values (?, ?), (?, ?)",
                proyecto, estudiante, proyecto, companero);
        jdbc.update("""
                update proyectos set estado = 'FINALIZADO', resultado_final = 'Robot terminado y probado',
                    fecha_finalizacion = current_date - 1, finalizado_por = 1
                where id = ?
                """, proyecto);

        Long clubDeSolicitud = null;
        if (conSolicitudAbierta) {
            clubDeSolicitud = datos.club(institucion, periodo, docenteId, 20);
            jdbc.update("""
                    insert into solicitudes_inscripcion (estudiante_id, institucion_id, club_id, nivel, motivacion,
                        solicitado_por)
                    values (?, ?, ?, 'PRINCIPIANTE', 'Valentina quiere seguir en robótica', 1)
                    """, estudiante, institucion, clubDeSolicitud);
        }

        Long curso = datos.curso(club, institucion, 10);
        jdbc.update("""
                with contexto as (select set_config('tipi.motivo_cambio_estado', ?, true))
                update cursos set estado = 'CANCELADO' from contexto where id = ?
                """, "Valentina Quiñónez y Mateo Cedeño cambiaron de horario", curso);
        jdbc.update("""
                with contexto as (select set_config('tipi.motivo_cambio_estado', ?, true))
                update clubes set estado = 'CERRADO' from contexto where id = ?
                """, "Cierre tras el egreso de Valentina Sofía Quiñónez Bravo", club);
        jdbc.update("update estudiantes set estado = 'EGRESADO' where id = ?", estudiante);

        return new Datos(institucion, club, docente, estudiante, companero, codigo, actividad, asistencia,
                asistenciaCompanero, fotoPropia, fotoCompartida, documento, avancePropio, avanceDelClub, proyecto,
                autorizacion, usoDeImagen, clubDeSolicitud);
    }

    private Long estudiante(Long institucion, String nombres, String apellidos) {
        return jdbc.queryForObject("""
                insert into estudiantes (nombres, apellidos, institucion_id, curso)
                values (?, ?, ?, 'EGB_9') returning id
                """, Long.class, nombres, apellidos, institucion);
    }

    private Path otorgarUsoDeImagen(Long estudiante) {
        String ruta = "autorizaciones/b18/" + UUID.randomUUID() + ".pdf";
        byte[] contenido = ("%PDF-1.4 uso de imagen " + ruta).getBytes(StandardCharsets.UTF_8);
        Path archivo = datos.escribir(ruta, contenido);
        jdbc.update("""
                insert into autorizaciones_estudiante (estudiante_id, tipo, estado, fecha_registro, documento_ruta,
                    documento_nombre, documento_tipo, documento_tamano, documento_hash, documento_subido_en,
                    documento_subido_por, registrado_por)
                values (?, 'USO_IMAGEN', 'OTORGADA', current_date - 40, ?, 'uso-de-imagen.pdf', 'application/pdf',
                    ?, ?, now(), 1, 1)
                """, estudiante, ruta, contenido.length, HexFormat.of().formatHex(DatosDePrueba.sha256(contenido)));
        return archivo;
    }

    private Evidencia evidencia(Long actividad, Long club, Long institucion, String tipo, String titulo,
                                String descripcion, String archivoNombre, String tipoMime, String extension,
                                byte[] contenido, List<Long> estudiantes) {
        String ruta = "evidencias/b18/" + UUID.randomUUID() + extension;
        Path archivo = datos.escribir(ruta, contenido);
        Long id = transaccion.execute(estado -> {
            Long nueva = jdbc.queryForObject("""
                    insert into evidencias (actividad_id, club_id, institucion_id, tipo, titulo, descripcion,
                        fecha_evidencia, archivo_ruta, archivo_nombre, archivo_tipo, archivo_tamano, archivo_hash,
                        registrado_por)
                    values (?, ?, ?, ?, ?, ?, current_date - 3, ?, ?, ?, ?, ?, 1)
                    returning id
                    """, Long.class, actividad, club, institucion, tipo, titulo, descripcion, ruta, archivoNombre,
                    tipoMime, contenido.length, DatosDePrueba.sha256Hex(contenido));
            for (Long estudiante : estudiantes) {
                jdbc.update("insert into evidencia_estudiantes (evidencia_id, estudiante_id) values (?, ?)",
                        nueva, estudiante);
            }
            return nueva;
        });
        return new Evidencia(id, archivo, ruta);
    }

    record Evidencia(Long id, Path archivo, String ruta) {
    }

    record Datos(Long institucion, Long club, Cuenta docente, Long estudiante, Long companero, String codigo,
                 Long actividad, Long asistencia, Long asistenciaCompanero, Evidencia fotoPropia,
                 Evidencia fotoCompartida, Evidencia documento, Long avancePropio, Long avanceDelClub, Long proyecto,
                 Path autorizacion, Path usoDeImagen, Long clubDeSolicitud) {
    }
}
