package ec.edu.ups.tipi.seguridad;

import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.apoyo.DatosDePrueba.Cuenta;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.UUID;

public record EscenarioMatriz(Long institucionA, Long institucionB, Integer periodo, Integer contenido,
                              Integer competencia, Integer edicion, Integer categoria, Long respaldo,
                              Modulo a1, Modulo a2, Modulo b, Cuentas cuentas) {

    private static final SecureRandom AZAR = new SecureRandom();
    private static final String CONSONANTES = "bcdfghjkmnpqrstvwxz";

    public static EscenarioMatriz crear(DatosDePrueba datos) {
        JdbcTemplate jdbc = datos.jdbc();
        String marcaA = marca();
        String marcaB = marca();
        Long institucionA = institucion(jdbc, datos.institucion(), marcaA);
        Long institucionB = institucion(jdbc, datos.institucion(), marcaB);
        Integer periodo = datos.periodo();
        Integer[] fijos = catalogoGlobal(jdbc);
        Integer contenido = fijos[0];
        Integer competencia = fijos[1];
        Integer edicion = fijos[2];
        Integer categoria = fijos[3];
        Long respaldo = respaldo(jdbc);

        Cuenta docenteA1 = datos.usuario("DOCENTE", institucionA);
        Cuenta docenteA2 = datos.usuario("DOCENTE", institucionA);
        Cuenta docenteB = datos.usuario("DOCENTE", institucionB);
        Cuenta responsableA = datos.usuario("RESP_INSTITUCIONAL", institucionA);
        Catalogo catalogo = new Catalogo(periodo, competencia, edicion, categoria);
        Modulo a1 = Modulo.crear(datos, "A1", institucionA, docenteA1, catalogo, marcaA);
        Modulo a2 = Modulo.crear(datos, "A2", institucionA, docenteA2, catalogo, marca());
        Modulo b = Modulo.crear(datos, "B", institucionB, docenteB, catalogo, marcaB);
        jdbc.update("""
                update solicitudes_inscripcion set estado = 'EN_REVISION', revisado_por = ?, fecha_revision = now()
                where id = ?
                """, responsableA.id(), a1.solicitudInscripcion());

        Cuentas cuentas = new Cuentas(
                datos.usuario("ADMIN", null),
                datos.usuario("COORDINADOR", null),
                datos.usuario("CONSULTA", null),
                responsableA,
                docenteA1,
                datos.usuario("RESP_INSTITUCIONAL", institucionB));
        return new EscenarioMatriz(institucionA, institucionB, periodo, contenido, competencia, edicion, categoria,
                respaldo, a1, a2, b, cuentas);
    }

    public EscenarioMatriz copiaDeB(DatosDePrueba datos) {
        Integer[] fijos = catalogoGlobal(datos.jdbc());
        Cuenta docente = datos.usuario("DOCENTE", institucionB);
        Modulo copia = Modulo.crear(datos, "B", institucionB, docente, new Catalogo(periodo, fijos[1], fijos[2],
                fijos[3]), b.marca() + " " + marca());
        datos.jdbc().update("""
                update solicitudes_inscripcion set estado = 'EN_REVISION', revisado_por = ?, fecha_revision = now()
                where id = ?
                """, cuentas.responsableB().id(), copia.solicitudInscripcion());
        return new EscenarioMatriz(institucionA, institucionB, periodo, fijos[0], fijos[1], fijos[2], fijos[3],
                respaldo, a1, a2, copia, cuentas);
    }

    private static Integer[] catalogoGlobal(JdbcTemplate jdbc) {
        String sufijo = DatosDePrueba.sufijo();
        Integer contenido = jdbc.queryForObject("""
                insert into catalogo_contenidos (tipo, nombre) values ('HERRAMIENTA', ?) returning id
                """, Integer.class, "Contenido B7 " + sufijo);
        Integer competencia = jdbc.queryForObject(
                "insert into competencias (nombre, organizador) values (?, 'Red TIPI') returning id",
                Integer.class, "Competencia B7 " + sufijo);
        Integer edicion = jdbc.queryForObject("""
                insert into ediciones_competencia (competencia_id, nombre, anio, fecha_inicio, fecha_fin, sede)
                values (?, ?, extract(year from current_date - 10)::int, current_date - 10, current_date + 10, 'Guayaquil')
                returning id
                """, Integer.class, competencia, "Edicion B7 " + sufijo);
        Integer categoria = jdbc.queryForObject("""
                insert into categorias_competencia (competencia_id, nivel, nombre) values (?, 'BASICA', ?) returning id
                """, Integer.class, competencia, "Categoria B7 " + sufijo);
        return new Integer[] {contenido, competencia, edicion, categoria};
    }

    private static Long respaldo(JdbcTemplate jdbc) {
        return jdbc.queryForObject("""
                insert into respaldos (nombre_archivo, origen, estado, inicio, fin, tamano_bytes, sha256,
                    version_esquema, cantidad_archivos, huella_clave)
                select 'tipi-respaldo-' || to_char(inicio at time zone 'America/Guayaquil', 'YYYYMMDD-HH24MISS')
                        || '.tipibak',
                    'PROGRAMADO', 'COMPLETADO', inicio, inicio + interval '1 minute', 1, repeat('0', 64),
                    '28', 0, '0123456789abcdef'
                from (select timestamptz '1998-01-01 00:00:00-05' + (coalesce(max(id), 0) + 1) * interval '1 second'
                    as inicio from respaldos) siguiente
                returning id
                """, Long.class);
    }

    public static String marca() {
        StringBuilder texto = new StringBuilder("Q");
        for (int i = 0; i < 9; i++) {
            texto.append(CONSONANTES.charAt(AZAR.nextInt(CONSONANTES.length())));
        }
        return texto.toString();
    }

    private static Long institucion(JdbcTemplate jdbc, Long id, String marca) {
        jdbc.update("update instituciones set nombre = nombre || ' ' || ? where id = ?", marca, id);
        return id;
    }

    public record Cuentas(Cuenta admin, Cuenta coordinador, Cuenta consulta, Cuenta responsableA, Cuenta docenteA,
                          Cuenta responsableB) {
    }

    record Catalogo(Integer periodo, Integer competencia, Integer edicion, Integer categoria) {
    }

    public record Modulo(String etiqueta, Long institucion, Integer periodo, String marca, String marcaPersonal,
                         String cedulaRepresentante, Cuenta cuentaDocente, Long docente, Long club,
                         Long estudiante, Long estudianteRetiro, Long estudianteSolicitud, Long estudianteLibre,
                         Long inscripcion, Long inscripcionRetiro, Long cursoActivo, Long horario,
                         Long inscripcionCursoActiva, Long cursoFinalizado, Long inscripcionCursoFinalizada,
                         Long actividad, Long actividadProgramada, Long evidencia, Long evidenciaProducto,
                         Long evidenciaRetirada, Long proyecto, Long avance,
                         Long participacion, Long certificado, Long solicitudInscripcion, Long solicitudRetiro,
                         String marcaReservada, Long documentoAdhesion, Long recurso, Long asignacionRecurso) {

        static Modulo crear(DatosDePrueba datos, String etiqueta, Long institucion, Cuenta cuentaDocente,
                            Catalogo catalogo, String marcaInstitucional) {
            JdbcTemplate jdbc = datos.jdbc();
            String marca = marcaInstitucional;
            String personal = EscenarioMatriz.marca();
            String reservada = EscenarioMatriz.marca();
            Integer periodo = catalogo.periodo();
            Long docente = jdbc.queryForObject("""
                    insert into docentes (institucion_id, usuario_id, nombres, apellidos, telefono)
                    values (?, ?, 'Dario', ?, ?)
                    returning id
                    """, Long.class, institucion, cuentaDocente.id(), "Docente " + marca, reservada);
            jdbc.update("""
                    insert into auditoria (usuario_id, identificador, accion, entidad, entidad_id, detalle, ip)
                    values (null, ?, 'LOGIN_FALLIDO', null, null, 'Identificador no registrado', '203.0.113.77')
                    """, "doc." + reservada.toLowerCase() + "@correo.ec");
            jdbc.update("""
                    insert into auditoria (usuario_id, identificador, accion, entidad, entidad_id, detalle, ip)
                    values (?, ?, 'DOCENTE_ACTUALIZADO', 'DOCENTE', ?, ?, '203.0.113.78')
                    """, cuentaDocente.id(), cuentaDocente.usuario(), docente,
                    "telefono: '' -> '" + reservada + "'");
            Long club = jdbc.queryForObject("""
                    insert into clubes (institucion_id, periodo_id, docente_id, nombre, objetivo, cupo_maximo, estado)
                    values (?, ?, ?, ?, 'Construir y programar robots', 20, 'ACTIVO') returning id
                    """, Long.class, institucion, periodo, docente, "Club " + marca);
            cambiarEstadoDeClub(jdbc, club, "SUSPENDIDO", "Pausa por la salud de Ariana " + personal);
            cambiarEstadoDeClub(jdbc, club, "ACTIVO", "Vuelve Ariana " + personal);

            Long estudiante = estudiante(jdbc, institucion, personal);
            datos.autorizarParticipacion(estudiante, true);
            jdbc.update("insert into autorizaciones_estudiante (estudiante_id, tipo) values (?, 'USO_IMAGEN')",
                    estudiante);
            String cedula = jdbc.queryForObject("""
                    select representante_cedula from autorizaciones_estudiante
                    where estudiante_id = ? and tipo = 'PARTICIPACION'
                    """, String.class, estudiante);
            jdbc.update("""
                    update autorizaciones_estudiante set representante_nombres = ?, representante_apellidos = ?
                    where estudiante_id = ? and tipo = 'PARTICIPACION'
                    """, "Rosa", "Madre " + personal, estudiante);
            Long estudianteRetiro = estudianteAutorizado(datos, institucion, personal);
            Long estudianteSolicitud = estudianteAutorizado(datos, institucion, personal);
            Long estudianteLibre = estudianteAutorizado(datos, institucion, personal);

            Long inscripcion = datos.inscripcion(estudiante, club, institucion, periodo);
            Long inscripcionRetiro = datos.inscripcion(estudianteRetiro, club, institucion, periodo);

            Long cursoFinalizado = curso(jdbc, club, institucion, "Curso cerrado " + marca, -25, -1, personal);
            Long inscripcionCursoFinalizada = jdbc.queryForObject("""
                    insert into inscripciones_curso (estudiante_id, curso_id, club_id, fecha_ingreso)
                    values (?, ?, ?, current_date - 25) returning id
                    """, Long.class, estudiante, cursoFinalizado, club);
            jdbc.update("update cursos set estado = 'FINALIZADO' where id = ?", cursoFinalizado);
            jdbc.update("""
                    update inscripciones_curso set estado = 'FINALIZADA', fecha_fin = current_date - 1,
                        resultado = 'APROBADO'
                    where id = ?
                    """, inscripcionCursoFinalizada);

            Long cursoActivo = curso(jdbc, club, institucion, "Curso vigente " + marca, -10, 60, personal);
            Long horario = jdbc.queryForObject("select id from horarios where curso_id = ?", Long.class, cursoActivo);
            Long inscripcionCursoActiva = jdbc.queryForObject("""
                    insert into inscripciones_curso (estudiante_id, curso_id, club_id, fecha_ingreso)
                    values (?, ?, ?, current_date - 5) returning id
                    """, Long.class, estudiante, cursoActivo, club);

            Long actividad = jdbc.queryForObject("""
                    insert into actividades (club_id, institucion_id, responsable_id, fecha, hora_inicio, hora_fin, tema,
                        objetivo, creado_por)
                    values (?, ?, ?, current_date - 3, '10:00', '11:00', ?, 'Medir distancias', 1) returning id
                    """, Long.class, club, institucion, docente, "Sensores " + marca);
            jdbc.update("""
                    update actividades set estado = 'EJECUTADA', resumen_ejecucion = 'Sesión completa',
                        ejecutada_por = 1, fecha_registro_ejecucion = now()
                    where id = ?
                    """, actividad);
            jdbc.update("""
                    insert into asistencias (actividad_id, club_id, estudiante_id, inscripcion_id, estado, registrado_por)
                    values (?, ?, ?, ?, 'PRESENTE', 1)
                    """, actividad, club, estudiante, inscripcion);
            Long actividadProgramada = jdbc.queryForObject("""
                    insert into actividades (club_id, institucion_id, responsable_id, fecha, hora_inicio, hora_fin, tema,
                        objetivo, creado_por)
                    values (?, ?, ?, current_date + 7, '10:00', '11:00', ?, 'Programar motores', 1) returning id
                    """, Long.class, club, institucion, docente, "Motores " + marca);

            String rutaEvidencia = "evidencias/b7/" + UUID.randomUUID() + ".pdf";
            byte[] archivoEvidencia = ("%PDF-1.4 evidencia sintetica " + marca).getBytes(StandardCharsets.UTF_8);
            datos.escribir(rutaEvidencia, archivoEvidencia);
            Long evidencia = jdbc.queryForObject("""
                    insert into evidencias (actividad_id, club_id, institucion_id, tipo, titulo, descripcion,
                        fecha_evidencia, archivo_ruta, archivo_nombre, archivo_tipo, archivo_tamano, archivo_hash,
                        registrado_por)
                    values (?, ?, ?, 'DOCUMENTO', ?, ?, current_date - 3, ?, ?, 'application/pdf', ?, ?, 1)
                    returning id
                    """, Long.class, actividad, club, institucion, "Informe " + marca,
                    "Informe de la sesión que presentó Ariana Zambrano " + personal, rutaEvidencia,
                    "informe-zambrano-" + personal + ".pdf", archivoEvidencia.length,
                    DatosDePrueba.sha256Hex(archivoEvidencia));

            Long evidenciaProducto = jdbc.queryForObject("""
                    insert into evidencias (actividad_id, club_id, institucion_id, tipo, titulo, descripcion,
                        fecha_evidencia, url, registrado_por)
                    values (?, ?, ?, 'PRODUCTO', ?, ?, current_date - 3,
                        'https://repositorio.prueba.tipi.test/prototipo', 1)
                    returning id
                    """, Long.class, actividad, club, institucion, "Prototipo " + marca,
                    "Prototipo construido por Ariana Zambrano " + personal);
            Long evidenciaRetirada = evidenciaRetirada(jdbc, cuentaDocente, actividad, club, institucion, marca,
                    personal);
            Cuenta cuentaLibre = datos.usuario("DOCENTE", institucion);
            jdbc.update("update usuarios set apellidos = ? where id = ?", "Cuenta " + marca, cuentaLibre.id());

            Long proyecto = jdbc.queryForObject("""
                    insert into proyectos (club_id, institucion_id, docente_id, tipo, titulo, objetivo, fecha_inicio,
                        creado_por)
                    values (?, ?, ?, 'PROTOTIPO', ?, 'Construir un brazo robótico', current_date - 20, 1) returning id
                    """, Long.class, club, institucion, docente, "Brazo " + marca);
            jdbc.update("insert into proyecto_integrantes (proyecto_id, estudiante_id) values (?, ?)", proyecto,
                    estudiante);
            Long avance = jdbc.queryForObject("""
                    insert into avances (club_id, institucion_id, alcance, fecha, resultados, registrado_por)
                    values (?, ?, 'CLUB', current_date - 3, ?, 1) returning id
                    """, Long.class, club, institucion, "Avance del club " + marca);
            Long participacion = jdbc.queryForObject("""
                    insert into participaciones_competencia (estudiante_id, institucion_id, club_id, competencia_id,
                        edicion_id, categoria_id, inscripcion_id, equipo_nombre, registrado_por)
                    values (?, ?, ?, ?, ?, ?, ?, ?, 1) returning id
                    """, Long.class, estudiante, institucion, club, catalogo.competencia(), catalogo.edicion(),
                    catalogo.categoria(), inscripcion, "Equipo " + marca);

            String codigo = DatosDePrueba.codigoVerificacion();
            String rutaCertificado = "certificados/b7/" + UUID.randomUUID() + ".pdf";
            byte[] archivoCertificado = ("%PDF-1.4 certificado sintetico " + codigo).getBytes(StandardCharsets.UTF_8);
            datos.escribir(rutaCertificado, archivoCertificado);
            Long certificado = jdbc.queryForObject("""
                    insert into certificados (codigo_verificacion, estudiante_id, institucion_id, club_id, tipo,
                        inscripcion_curso_id, titulo, fecha_emision, emitido_por, archivo_ruta, archivo_hash,
                        archivo_tamano)
                    values (?, ?, ?, ?, 'APROBACION_CURSO', ?, ?, (now() at time zone 'America/Guayaquil')::date, 1,
                        ?, ?, ?)
                    returning id
                    """, Long.class, codigo, estudiante, institucion, club, inscripcionCursoFinalizada,
                    "Aprobación del curso " + marca, rutaCertificado, DatosDePrueba.sha256Hex(archivoCertificado),
                    archivoCertificado.length);

            Long solicitudInscripcion = jdbc.queryForObject("""
                    insert into solicitudes_inscripcion (estudiante_id, institucion_id, club_id, nivel, motivacion,
                        solicitado_por)
                    values (?, ?, ?, 'PRINCIPIANTE', ?, ?) returning id
                    """, Long.class, estudianteSolicitud, institucion, club, "Quiere aprender robótica " + marca,
                    cuentaDocente.id());
            Long solicitudRetiro = jdbc.queryForObject("""
                    insert into solicitudes_retiro (inscripcion_id, institucion_id, motivo, solicitado_por)
                    values (?, ?, ?, ?) returning id
                    """, Long.class, inscripcionRetiro, institucion, "Cambio de domicilio " + marca,
                    cuentaDocente.id());

            Long documentoAdhesion = documentoAdhesion(datos, institucion, marca, personal);
            Long recurso = jdbc.queryForObject("""
                    insert into recursos (codigo, tipo, nombre, cantidad_total, ubicacion, registrado_por)
                    values (upper(?), 'KIT_ROBOTICA', ?, 10, 'Bodega del proyecto', 1) returning id
                    """, Long.class, "B40-" + DatosDePrueba.sufijo(), "Kit " + marca);
            Long asignacionRecurso = jdbc.queryForObject("""
                    insert into asignaciones_recursos (recurso_id, institucion_id, club_id, cantidad, fecha_entrega,
                        registrado_por)
                    values (?, ?, ?, 2, current_date - 3, 1) returning id
                    """, Long.class, recurso, institucion, club);

            return new Modulo(etiqueta, institucion, periodo, marca, personal, cedula, cuentaDocente, docente, club,
                    estudiante, estudianteRetiro, estudianteSolicitud, estudianteLibre, inscripcion,
                    inscripcionRetiro, cursoActivo, horario, inscripcionCursoActiva, cursoFinalizado,
                    inscripcionCursoFinalizada, actividad, actividadProgramada, evidencia, evidenciaProducto,
                    evidenciaRetirada, proyecto, avance,
                    participacion, certificado, solicitudInscripcion, solicitudRetiro, reservada, documentoAdhesion,
                    recurso, asignacionRecurso);
        }

        private static Long documentoAdhesion(DatosDePrueba datos, Long institucion, String marca, String personal) {
            String ruta = "adhesiones/b39/" + UUID.randomUUID() + ".pdf";
            byte[] convenio = ("%PDF-1.4 convenio ficticio " + marca + " " + UUID.randomUUID())
                    .getBytes(StandardCharsets.UTF_8);
            datos.escribir(ruta, convenio);
            return datos.jdbc().queryForObject("""
                    insert into institucion_documentos_adhesion (institucion_id, tipo, referencia, fecha_documento,
                        archivo_ruta, archivo_nombre, archivo_tipo, archivo_tamano, archivo_hash, registrado_por)
                    values (?, 'CONVENIO', ?, current_date - 30, ?, ?, 'application/pdf', ?, ?, 1)
                    returning id
                    """, Long.class, institucion, "Convenio " + marca, ruta, "convenio-" + personal + ".pdf",
                    convenio.length, DatosDePrueba.sha256Hex(convenio));
        }

        private static Long evidenciaRetirada(JdbcTemplate jdbc, Cuenta cuentaDocente, Long actividad, Long club,
                                              Long institucion, String marca, String personal) {
            byte[] foto = ("PNG fotografia retirada " + marca + " " + UUID.randomUUID())
                    .getBytes(StandardCharsets.UTF_8);
            String huella = DatosDePrueba.sha256Hex(foto);
            Long id = jdbc.queryForObject("""
                    insert into evidencias (actividad_id, club_id, institucion_id, tipo, titulo, descripcion,
                        fecha_evidencia, archivo_ruta, archivo_nombre, archivo_tipo, archivo_tamano, archivo_hash,
                        sin_estudiantes_identificables, registrado_por)
                    values (?, ?, ?, 'FOTOGRAFIA', ?, 'Foto del taller', current_date - 3, ?, 'foto-taller.png',
                        'image/png', ?, ?, true, 1)
                    returning id
                    """, Long.class, actividad, club, institucion, "Foto retirada " + marca,
                    "evidencias/b12c/" + UUID.randomUUID() + ".png", foto.length, huella);
            String motivo = "Se retiró porque aparece Ariana Zambrano " + personal;
            jdbc.update("""
                    update evidencias set estado = 'RETIRADA', motivo_retiro = ?, retirada_por = ?,
                        fecha_retiro = now(), archivo_ruta = null, actualizado_en = now()
                    where id = ?
                    """, motivo, cuentaDocente.id(), id);
            jdbc.update("""
                    insert into auditoria (usuario_id, identificador, accion, entidad, entidad_id, detalle)
                    values (?, ?, 'EVIDENCIA_RETIRADA', 'EVIDENCIA', ?, ?)
                    """, cuentaDocente.id(), cuentaDocente.usuario(), id, "actividadId=" + actividad
                    + "; tipo=FOTOGRAFIA; sha256=" + huella + "; archivo eliminado del repositorio; motivo=" + motivo);
            return id;
        }

        private static Long estudiante(JdbcTemplate jdbc, Long institucion, String personal) {
            return jdbc.queryForObject("""
                    insert into estudiantes (nombres, apellidos, institucion_id, curso)
                    values ('Ariana', ?, ?, 'EGB_8') returning id
                    """, Long.class, "Zambrano " + personal, institucion);
        }

        private static Long estudianteAutorizado(DatosDePrueba datos, Long institucion, String personal) {
            Long estudiante = estudiante(datos.jdbc(), institucion, personal);
            datos.autorizarParticipacion(estudiante, false);
            return estudiante;
        }

        private static void cambiarEstadoDeClub(JdbcTemplate jdbc, Long club, String estado, String motivo) {
            jdbc.update("""
                    with contexto as (select set_config('tipi.motivo_cambio_estado', ?, true))
                    update clubes set estado = ? from contexto where id = ?
                    """, motivo, estado, club);
        }

        private static Long curso(JdbcTemplate jdbc, Long club, Long institucion, String nombre, int inicio, int fin,
                                  String personal) {
            Long curso = jdbc.queryForObject("""
                    insert into cursos (club_id, institucion_id, nombre, nivel, modalidad, lugar, fecha_inicio,
                        fecha_fin, cupo_maximo, estado)
                    values (?, ?, ?, 'PRINCIPIANTE', 'PRESENCIAL', 'Laboratorio', current_date + ?, current_date + ?,
                        10, 'PLANIFICADO') returning id
                    """, Long.class, club, institucion, nombre, inicio, fin);
            jdbc.update("""
                    insert into horarios (curso_id, dia_semana, hora_inicio, hora_fin, tipo_sesion)
                    values (?, 3, '15:00', '16:00', 'PRESENCIAL')
                    """, curso);
            jdbc.update("""
                    with contexto as (select set_config('tipi.motivo_cambio_estado', ?, true))
                    update cursos set estado = 'EN_CURSO' from contexto where id = ?
                    """, "Arranca con Ariana " + personal, curso);
            return curso;
        }
    }
}
