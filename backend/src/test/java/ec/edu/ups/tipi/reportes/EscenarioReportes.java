package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.DatosDePrueba.Cuenta;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class EscenarioReportes {

    final Integer periodo;
    final Long institucionA;
    final Long institucionB;
    final String nombreA;
    final String nombreB;
    final Cuenta responsableA;
    final Cuenta cuentaDocenteUno;
    final Cuenta cuentaDocenteDos;
    final Cuenta cuentaDocenteTres;
    final Long docenteUno;
    final Long docenteDos;
    final Long clubUno;
    final Long clubCerrado;
    final Long clubPlanificado;
    final Long clubB;
    final List<String> datosDeEstudiantes = new ArrayList<>();

    private final DatosDePrueba datos;
    private final JdbcTemplate jdbc;

    EscenarioReportes(DatosDePrueba datos) {
        this.datos = datos;
        this.jdbc = datos.jdbc();
        periodo = datos.periodo();
        institucionA = datos.institucion();
        institucionB = datos.institucion();
        responsableA = datos.usuario("RESP_INSTITUCIONAL", institucionA);
        jdbc.update("update instituciones set responsable_id = ?, direccion = 'Av. Principal 123' where id = ?",
                responsableA.id(), institucionA);
        cuentaDocenteUno = datos.usuario("DOCENTE", institucionA);
        cuentaDocenteDos = datos.usuario("DOCENTE", institucionA);
        cuentaDocenteTres = datos.usuario("DOCENTE", institucionB);
        docenteUno = datos.docente(institucionA, cuentaDocenteUno.id());
        docenteDos = datos.docente(institucionA, cuentaDocenteDos.id());
        Long docenteTres = datos.docente(institucionB, cuentaDocenteTres.id());
        nombreA = texto("select nombre from instituciones where id = ?", institucionA);
        nombreB = texto("select nombre from instituciones where id = ?", institucionB);

        clubUno = datos.club(institucionA, periodo, docenteUno, 60);
        clubCerrado = datos.club(institucionA, periodo, docenteDos, 10);
        clubPlanificado = datos.club(institucionA, periodo, docenteUno, 60);
        clubB = datos.club(institucionB, periodo, docenteTres, 10);

        Long ana = estudiante(institucionA, "EGB_8");
        Long beto = estudiante(institucionA, "BGU_1");
        Long caro = estudiante(institucionA, "EGB_9");
        Long dani = estudiante(institucionA, "EGB_5");
        Long eva = estudiante(institucionA, "EGB_10");
        Long fabi = estudiante(institucionB, "BGU_1");
        Long gael = estudiante(institucionB, "EGB_8");

        Long anaEnUno = datos.inscripcion(ana, clubUno, institucionA, periodo);
        Long betoEnUno = datos.inscripcion(beto, clubUno, institucionA, periodo);
        Long caroEnUno = datos.inscripcion(caro, clubUno, institucionA, periodo);
        Long anaEnCerrado = datos.inscripcion(ana, clubCerrado, institucionA, periodo);
        Long daniEnCerrado = datos.inscripcion(dani, clubCerrado, institucionA, periodo);
        datos.inscripcion(eva, clubPlanificado, institucionA, periodo);
        Long fabiEnB = datos.inscripcion(fabi, clubB, institucionB, periodo);
        Long gaelEnB = datos.inscripcion(gael, clubB, institucionB, periodo);
        retirar(caroEnUno);

        Long armado = actividad(clubUno, institucionA, docenteUno, "Armado de robots", -5);
        ejecutar(armado);
        asistencia(armado, clubUno, ana, anaEnUno, "PRESENTE");
        asistencia(armado, clubUno, beto, betoEnUno, "ATRASADO");
        Long cancelada = actividad(clubUno, institucionA, docenteUno, "Sesión suspendida", -4);
        jdbc.update("""
                update actividades set estado = 'CANCELADA', motivo_cancelacion = ?, cancelada_por = 1,
                    fecha_cancelacion = now()
                where id = ?
                """, "Faltó " + datosDeEstudiantes.get(0), cancelada);
        actividad(clubUno, institucionA, docenteUno, "Programación de motores", 7);
        Long sensores = actividad(clubCerrado, institucionA, docenteDos, "Sensores", -5);
        ejecutar(sensores);
        asistencia(sensores, clubCerrado, ana, anaEnCerrado, "AUSENTE");
        asistencia(sensores, clubCerrado, dani, daniEnCerrado, "PRESENTE");
        Long reemplazo = actividad(clubCerrado, institucionA, docenteUno, "Clase de reemplazo", -3);
        ejecutar(reemplazo);
        asistencia(reemplazo, clubCerrado, ana, anaEnCerrado, "JUSTIFICADO");
        asistencia(reemplazo, clubCerrado, dani, daniEnCerrado, "PRESENTE");
        Long primeraB = actividad(clubB, institucionB, docenteTres, "Circuitos", -5);
        ejecutar(primeraB);
        asistencia(primeraB, clubB, fabi, fabiEnB, "PRESENTE");
        asistencia(primeraB, clubB, gael, gaelEnB, "AUSENTE");
        Long segundaB = actividad(clubB, institucionB, docenteTres, "Diseño", -3);
        ejecutar(segundaB);
        asistencia(segundaB, clubB, fabi, fabiEnB, "PRESENTE");
        asistencia(segundaB, clubB, gael, gaelEnB, "PRESENTE");

        documento(armado, clubUno, institucionA, "Informe de armado", -5);
        enlace(armado, clubUno, institucionA, "ENLACE", "Video de la sesión", "https://videos.prueba.tipi.test/uno", -5);
        retirarEvidencia(documento(armado, clubUno, institucionA, "Informe retirado", -5), true);
        enlace(reemplazo, clubCerrado, institucionA, "PRODUCTO", "Maqueta del reemplazo",
                "https://productos.prueba.tipi.test/dos", -3);
        retirarEvidencia(enlace(primeraB, clubB, institucionB, "ENLACE", "Enlace retirado",
                "https://videos.prueba.tipi.test/tres", -5), false);

        Long brazo = proyecto(clubUno, institucionA, docenteUno, "PROTOTIPO", "Brazo robótico", ana);
        Long juego = proyecto(clubUno, institucionA, docenteUno, "SOFTWARE", "Juego educativo", beto);
        Long panel = proyecto(clubCerrado, institucionA, docenteUno, "SOFTWARE", "Panel de sensores", dani);
        proyecto(clubB, institucionB, docenteTres, "PROTOTIPO", "Carro seguidor", fabi);

        Integer competencia = jdbc.queryForObject("""
                select id from catalogo_contenidos where tipo = 'COMPETENCIA' and activo order by id limit 1
                """, Integer.class);
        avance(clubUno, institucionA, "CLUB", null, null);
        nivel(avance(clubUno, institucionA, "ESTUDIANTE", ana, null), competencia, "LOGRADO");
        avance(clubUno, institucionA, "PROYECTO", null, brazo);
        nivel(avance(clubB, institucionB, "ESTUDIANTE", fabi, null), competencia, "EN_PROCESO");
        finalizar(brazo);
        finalizar(panel);
        jdbc.update("""
                update proyectos set estado = 'CANCELADO', motivo_cancelacion = ?, cancelado_por = 1,
                    fecha_cancelacion = now()
                where id = ?
                """, "Se retiró " + datosDeEstudiantes.get(0), juego);

        cambiarEstado(clubCerrado, "CERRADO");
        cambiarEstado(clubPlanificado, "PLANIFICADO");
    }

    String nombreClub(Long club) {
        return texto("select nombre from clubes where id = ?", club);
    }

    void agregarVolumen(int cantidad) {
        Long actividad = actividad(clubUno, institucionA, docenteUno, "Sesión con muchas evidencias", -2);
        ejecutar(actividad);
        for (int i = 0; i < cantidad; i++) {
            Long estudiante = estudiante(institucionA, "EGB_8");
            datos.inscripcion(estudiante, clubUno, institucionA, periodo);
            enlace(actividad, clubUno, institucionA, "ENLACE", "Enlace " + i, "https://videos.prueba.tipi.test/v" + i,
                    -2);
            proyecto(clubUno, institucionA, docenteUno, "SOFTWARE", "Proyecto " + i, estudiante);
        }
    }

    private Long estudiante(Long institucion, String curso) {
        String marca = DatosDePrueba.sufijo();
        String nombres = "Zulma" + marca;
        String apellidos = "Quimbaya" + marca;
        String cedula = DatosDePrueba.cedula();
        Long id = jdbc.queryForObject("""
                insert into estudiantes (nombres, apellidos, institucion_id, curso) values (?, ?, ?, ?) returning id
                """, Long.class, nombres, apellidos, institucion, curso);
        datos.autorizarParticipacion(id, true);
        jdbc.update("""
                update autorizaciones_estudiante set representante_cedula = ?
                where estudiante_id = ? and tipo = 'PARTICIPACION'
                """, cedula, id);
        datosDeEstudiantes.addAll(List.of(nombres, apellidos, cedula,
                texto("select codigo_interno from estudiantes where id = ?", id)));
        return id;
    }

    private Long actividad(Long club, Long institucion, Long docente, String tema, int dias) {
        return jdbc.queryForObject("""
                insert into actividades (club_id, institucion_id, responsable_id, fecha, hora_inicio, hora_fin, tema,
                    objetivo, creado_por)
                values (?, ?, ?, current_date + ?, '10:00', '11:00', ?, ?, 1) returning id
                """, Long.class, club, institucion, docente, dias, tema, "Objetivo de " + datosDeEstudiantes.get(0));
    }

    private void ejecutar(Long actividad) {
        jdbc.update("""
                update actividades set estado = 'EJECUTADA', resumen_ejecucion = ?, ejecutada_por = 1,
                    fecha_registro_ejecucion = now()
                where id = ?
                """, "Participó " + datosDeEstudiantes.get(0), actividad);
    }

    private void asistencia(Long actividad, Long club, Long estudiante, Long inscripcion, String estado) {
        jdbc.update("""
                insert into asistencias (actividad_id, club_id, estudiante_id, inscripcion_id, estado, observacion,
                    registrado_por)
                values (?, ?, ?, ?, ?, ?, 1)
                """, actividad, club, estudiante, inscripcion, estado,
                "JUSTIFICADO".equals(estado) ? "Cita médica" : null);
    }

    private Long documento(Long actividad, Long club, Long institucion, String titulo, int dias) {
        byte[] contenido = ("%PDF-1.4 " + titulo + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8);
        String ruta = "evidencias/b38/" + UUID.randomUUID() + ".pdf";
        datos.escribir(ruta, contenido);
        return jdbc.queryForObject("""
                insert into evidencias (actividad_id, club_id, institucion_id, tipo, titulo, descripcion,
                    fecha_evidencia, archivo_ruta, archivo_nombre, archivo_tipo, archivo_tamano, archivo_hash,
                    registrado_por)
                values (?, ?, ?, 'DOCUMENTO', ?, 'Detalle reservado', current_date + ?, ?, 'informe-reservado.pdf',
                    'application/pdf', ?, ?, 1)
                returning id
                """, Long.class, actividad, club, institucion, titulo, dias, ruta, contenido.length,
                DatosDePrueba.sha256Hex(contenido));
    }

    private Long enlace(Long actividad, Long club, Long institucion, String tipo, String titulo, String url, int dias) {
        return jdbc.queryForObject("""
                insert into evidencias (actividad_id, club_id, institucion_id, tipo, titulo, descripcion,
                    fecha_evidencia, url, registrado_por)
                values (?, ?, ?, ?, ?, 'Detalle reservado', current_date + ?, ?, 1) returning id
                """, Long.class, actividad, club, institucion, tipo, titulo, dias, url);
    }

    private void retirarEvidencia(Long evidencia, boolean conArchivo) {
        jdbc.update("""
                update evidencias set estado = 'RETIRADA', motivo_retiro = ?, retirada_por = 1, fecha_retiro = now(),
                    archivo_ruta = case when ? then null else archivo_ruta end, actualizado_en = now()
                where id = ?
                """, "Aparece " + datosDeEstudiantes.get(0), conArchivo, evidencia);
    }

    private Long proyecto(Long club, Long institucion, Long docente, String tipo, String titulo, Long estudiante) {
        Long id = jdbc.queryForObject("""
                insert into proyectos (club_id, institucion_id, docente_id, tipo, titulo, objetivo, fecha_inicio,
                    creado_por)
                values (?, ?, ?, ?, ?, ?, current_date - 20, 1) returning id
                """, Long.class, club, institucion, docente, tipo, titulo, "Idea de " + datosDeEstudiantes.get(0));
        jdbc.update("insert into proyecto_integrantes (proyecto_id, estudiante_id) values (?, ?)", id, estudiante);
        return id;
    }

    private void finalizar(Long proyecto) {
        jdbc.update("""
                update proyectos set estado = 'FINALIZADO', resultado_final = ?, fecha_finalizacion = current_date - 1,
                    finalizado_por = 1
                where id = ?
                """, "Lo presentó " + datosDeEstudiantes.get(0), proyecto);
    }

    private Long avance(Long club, Long institucion, String alcance, Long estudiante, Long proyecto) {
        return jdbc.queryForObject("""
                insert into avances (club_id, institucion_id, alcance, estudiante_id, proyecto_id, fecha, resultados,
                    porcentaje_avance, registrado_por)
                values (?, ?, ?, ?, ?, current_date - 3, ?, ?, 1) returning id
                """, Long.class, club, institucion, alcance, estudiante, proyecto,
                "Avanzó " + datosDeEstudiantes.get(0), proyecto == null ? null : 50);
    }

    private void nivel(Long avance, Integer competencia, String nivel) {
        jdbc.update("insert into avance_competencias (avance_id, contenido_id, nivel) values (?, ?, ?)", avance,
                competencia, nivel);
    }

    private void retirar(Long inscripcion) {
        Long solicitud = jdbc.queryForObject("""
                insert into solicitudes_retiro (inscripcion_id, institucion_id, motivo, solicitado_por)
                values (?, ?, 'Cambio de horario', ?) returning id
                """, Long.class, inscripcion, institucionA, cuentaDocenteUno.id());
        jdbc.update("update inscripciones set estado = 'RETIRADA', fecha_retiro = current_date - 10 where id = ?",
                inscripcion);
        jdbc.update("""
                update solicitudes_retiro set estado = 'APROBADA', resuelto_por = ?, fecha_resolucion = now(),
                    fecha_retiro = current_date - 10
                where id = ?
                """, responsableA.id(), solicitud);
    }

    private void cambiarEstado(Long club, String estado) {
        jdbc.update("""
                with contexto as (select set_config('tipi.motivo_cambio_estado', 'Cambio de prueba', true))
                update clubes set estado = ? from contexto where id = ?
                """, estado, club);
    }

    private String texto(String consulta, Long id) {
        return jdbc.queryForObject(consulta, String.class, id);
    }
}
