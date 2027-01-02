\set ON_ERROR_STOP on
\set QUIET on
\pset format unaligned
\pset tuples_only on
\pset fieldsep '|'
\pset footer off
\if :{?base_confirmada}
\else
\echo 'Falta la variable base_confirmada. Ejecute: psql -v base_confirmada=<base conectada> -f docs/pruebas/limpiar_datos_ficticios.sql'
\set base_confirmada ''
\endif
\if :{?confirmar_limpieza}
\else
\set confirmar_limpieza ''
\endif

BEGIN;

SELECT set_config('tipi.base_confirmada', :'base_confirmada', true) AS fic_a,
       set_config('tipi.confirmar_limpieza', :'confirmar_limpieza', true) AS fic_b \gset

DO $$
BEGIN
    IF current_setting('tipi.base_confirmada') <> current_database() THEN
        RAISE EXCEPTION 'La base confirmada «%» no es la base conectada «%»; repita con -v base_confirmada=<base conectada>', current_setting('tipi.base_confirmada'), current_database();
    END IF;
    IF current_database() = 'tipi_clubes_test' THEN
        RAISE EXCEPTION 'La limpieza de datos ficticios no se ejecuta sobre tipi_clubes_test, la base de las pruebas automatizadas';
    END IF;
    IF current_database() = 'tipi_clubes' AND current_setting('tipi.confirmar_limpieza') <> 'BORRAR_DATOS_FICTICIOS' THEN
        RAISE EXCEPTION 'Sobre tipi_clubes la limpieza exige -v confirmar_limpieza=BORRAR_DATOS_FICTICIOS';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM usuarios u JOIN roles r ON r.id = u.rol_id WHERE u.username = 'admin' AND r.codigo = 'ADMIN') THEN
        RAISE EXCEPTION 'Falta el usuario admin; la limpieza solo se ejecuta en una base inicializada por el backend';
    END IF;
END $$;

LOCK TABLE instituciones, usuarios, periodos_academicos, competencias, recursos IN SHARE ROW EXCLUSIVE MODE;

CREATE TEMP TABLE fic_institucion ON COMMIT DROP AS
SELECT id FROM instituciones WHERE codigo_amie LIKE '99D9%';

CREATE TEMP TABLE fic_periodo ON COMMIT DROP AS
SELECT id FROM periodos_academicos WHERE nombre = 'Período de demostración (datos ficticios)';

CREATE TEMP TABLE fic_usuario ON COMMIT DROP AS
SELECT id, lower(username) AS username, lower(email) AS email
FROM usuarios
WHERE username ~ '\.demo[0-9]*$' AND lower(email) LIKE '%@demo.tipi.test';

CREATE TEMP TABLE fic_competencia ON COMMIT DROP AS
SELECT id FROM competencias WHERE nombre LIKE '%(datos ficticios)';

CREATE TEMP TABLE fic_edicion ON COMMIT DROP AS
SELECT id FROM ediciones_competencia WHERE competencia_id IN (SELECT id FROM fic_competencia);

CREATE TEMP TABLE fic_categoria ON COMMIT DROP AS
SELECT id FROM categorias_competencia WHERE competencia_id IN (SELECT id FROM fic_competencia);

CREATE TEMP TABLE fic_club ON COMMIT DROP AS
SELECT id FROM clubes WHERE institucion_id IN (SELECT id FROM fic_institucion);

CREATE TEMP TABLE fic_docente ON COMMIT DROP AS
SELECT id FROM docentes WHERE institucion_id IN (SELECT id FROM fic_institucion);

CREATE TEMP TABLE fic_estudiante ON COMMIT DROP AS
SELECT id FROM estudiantes WHERE institucion_id IN (SELECT id FROM fic_institucion);

CREATE TEMP TABLE fic_curso ON COMMIT DROP AS
SELECT id FROM cursos WHERE institucion_id IN (SELECT id FROM fic_institucion);

CREATE TEMP TABLE fic_inscripcion ON COMMIT DROP AS
SELECT id FROM inscripciones WHERE institucion_id IN (SELECT id FROM fic_institucion);

CREATE TEMP TABLE fic_inscripcion_curso ON COMMIT DROP AS
SELECT id FROM inscripciones_curso WHERE club_id IN (SELECT id FROM fic_club);

CREATE TEMP TABLE fic_actividad ON COMMIT DROP AS
SELECT id FROM actividades WHERE institucion_id IN (SELECT id FROM fic_institucion);

CREATE TEMP TABLE fic_asistencia ON COMMIT DROP AS
SELECT id FROM asistencias WHERE club_id IN (SELECT id FROM fic_club);

CREATE TEMP TABLE fic_evidencia ON COMMIT DROP AS
SELECT id FROM evidencias WHERE institucion_id IN (SELECT id FROM fic_institucion);

CREATE TEMP TABLE fic_proyecto ON COMMIT DROP AS
SELECT id FROM proyectos WHERE institucion_id IN (SELECT id FROM fic_institucion);

CREATE TEMP TABLE fic_avance ON COMMIT DROP AS
SELECT id FROM avances WHERE institucion_id IN (SELECT id FROM fic_institucion);

CREATE TEMP TABLE fic_participacion ON COMMIT DROP AS
SELECT id FROM participaciones_competencia WHERE institucion_id IN (SELECT id FROM fic_institucion);

CREATE TEMP TABLE fic_certificado ON COMMIT DROP AS
SELECT id FROM certificados WHERE institucion_id IN (SELECT id FROM fic_institucion);

CREATE TEMP TABLE fic_solicitud ON COMMIT DROP AS
SELECT id FROM solicitudes_inscripcion WHERE institucion_id IN (SELECT id FROM fic_institucion);

CREATE TEMP TABLE fic_retiro ON COMMIT DROP AS
SELECT id FROM solicitudes_retiro WHERE institucion_id IN (SELECT id FROM fic_institucion);

CREATE TEMP TABLE fic_recurso ON COMMIT DROP AS
SELECT id FROM recursos WHERE codigo LIKE 'DEMO-%';

CREATE TEMP TABLE fic_asignacion_recurso ON COMMIT DROP AS
SELECT id FROM asignaciones_recursos WHERE institucion_id IN (SELECT id FROM fic_institucion);

CREATE TEMP TABLE fic_aviso ON COMMIT DROP AS
SELECT id FROM avisos_correo
WHERE certificado_id IN (SELECT id FROM fic_certificado) OR solicitado_por IN (SELECT id FROM fic_usuario);

CREATE TEMP TABLE fic_entidad ON COMMIT DROP AS
SELECT 'INSTITUCION'::text AS entidad, id::bigint AS id FROM fic_institucion
UNION ALL SELECT 'PERIODO', id FROM fic_periodo
UNION ALL SELECT 'USUARIO', id FROM fic_usuario
UNION ALL SELECT 'COMPETENCIA', id FROM fic_competencia
UNION ALL SELECT 'EDICION_COMPETENCIA', id FROM fic_edicion
UNION ALL SELECT 'CATEGORIA_COMPETENCIA', id FROM fic_categoria
UNION ALL SELECT 'CLUB', id FROM fic_club
UNION ALL SELECT 'DOCENTE', id FROM fic_docente
UNION ALL SELECT 'ESTUDIANTE', id FROM fic_estudiante
UNION ALL SELECT 'CURSO', id FROM fic_curso
UNION ALL SELECT 'INSCRIPCION_CURSO', id FROM fic_inscripcion_curso
UNION ALL SELECT 'ACTIVIDAD', id FROM fic_actividad
UNION ALL SELECT 'ASISTENCIA', id FROM fic_asistencia
UNION ALL SELECT 'EVIDENCIA', id FROM fic_evidencia
UNION ALL SELECT 'PROYECTO', id FROM fic_proyecto
UNION ALL SELECT 'AVANCE', id FROM fic_avance
UNION ALL SELECT 'PARTICIPACION_COMPETENCIA', id FROM fic_participacion
UNION ALL SELECT 'CERTIFICADO', id FROM fic_certificado
UNION ALL SELECT 'SOLICITUD_INSCRIPCION', id FROM fic_solicitud
UNION ALL SELECT 'SOLICITUD_RETIRO', id FROM fic_retiro
UNION ALL SELECT 'RECURSO', id FROM fic_recurso
UNION ALL SELECT 'ASIGNACION_RECURSO', id FROM fic_asignacion_recurso;

CREATE TEMP TABLE fic_auditoria ON COMMIT DROP AS
SELECT a.id
FROM auditoria a
WHERE a.usuario_id IN (SELECT id FROM fic_usuario)
   OR (a.usuario_id IS NULL AND (
          lower(a.identificador) IN (SELECT username FROM fic_usuario UNION SELECT email FROM fic_usuario)
          OR lower(a.identificador) ~ '\.demo[0-9]*$'
          OR lower(a.identificador) LIKE '%@demo.tipi.test'
          OR EXISTS (SELECT 1 FROM fic_entidad fe WHERE fe.entidad = a.entidad AND fe.id = a.entidad_id)));

CREATE TEMP TABLE fic_referencia_real ON COMMIT DROP AS
WITH u AS (SELECT id FROM fic_usuario)
SELECT 'usuarios' AS tabla, x.id::bigint AS id, 'institucion_id' AS columna, x.institucion_id::bigint AS valor
FROM usuarios x WHERE x.id NOT IN (SELECT id FROM u) AND x.institucion_id IN (SELECT id FROM fic_institucion)
UNION ALL SELECT 'instituciones', x.id, 'responsable_id', x.responsable_id FROM instituciones x
    WHERE x.id NOT IN (SELECT id FROM fic_institucion) AND x.responsable_id IN (SELECT id FROM u)
UNION ALL SELECT 'clubes', x.id, 'periodo_id', x.periodo_id FROM clubes x
    WHERE x.id NOT IN (SELECT id FROM fic_club) AND x.periodo_id IN (SELECT id FROM fic_periodo)
UNION ALL SELECT 'inscripciones', x.id, 'periodo_id', x.periodo_id FROM inscripciones x
    WHERE x.id NOT IN (SELECT id FROM fic_inscripcion) AND x.periodo_id IN (SELECT id FROM fic_periodo)
UNION ALL SELECT 'participaciones_competencia', x.id, 'edicion_id', x.edicion_id FROM participaciones_competencia x
    WHERE x.id NOT IN (SELECT id FROM fic_participacion)
      AND (x.competencia_id IN (SELECT id FROM fic_competencia) OR x.edicion_id IN (SELECT id FROM fic_edicion)
           OR x.categoria_id IN (SELECT id FROM fic_categoria))
UNION ALL SELECT 'docentes', x.id, 'usuario_id', x.usuario_id FROM docentes x
    WHERE x.id NOT IN (SELECT id FROM fic_docente) AND x.usuario_id IN (SELECT id FROM u)
UNION ALL SELECT 'estudiantes', x.id, 'anonimizado_por', x.anonimizado_por FROM estudiantes x
    WHERE x.id NOT IN (SELECT id FROM fic_estudiante) AND x.anonimizado_por IN (SELECT id FROM u)
UNION ALL SELECT 'autorizaciones_estudiante', x.id, 'registrado_por o documento_subido_por', coalesce(x.registrado_por, x.documento_subido_por) FROM autorizaciones_estudiante x
    WHERE x.estudiante_id NOT IN (SELECT id FROM fic_estudiante)
      AND (x.registrado_por IN (SELECT id FROM u) OR x.documento_subido_por IN (SELECT id FROM u))
UNION ALL SELECT 'actividades', x.id, 'creado_por, ejecutada_por o cancelada_por', coalesce(x.creado_por, x.ejecutada_por) FROM actividades x
    WHERE x.id NOT IN (SELECT id FROM fic_actividad)
      AND (x.creado_por IN (SELECT id FROM u) OR x.ejecutada_por IN (SELECT id FROM u) OR x.cancelada_por IN (SELECT id FROM u))
UNION ALL SELECT 'actividad_reprogramaciones', x.id, 'registrado_por', x.registrado_por FROM actividad_reprogramaciones x
    WHERE x.actividad_id NOT IN (SELECT id FROM fic_actividad) AND x.registrado_por IN (SELECT id FROM u)
UNION ALL SELECT 'asistencias', x.id, 'registrado_por o corregido_por', x.registrado_por FROM asistencias x
    WHERE x.id NOT IN (SELECT id FROM fic_asistencia)
      AND (x.registrado_por IN (SELECT id FROM u) OR x.corregido_por IN (SELECT id FROM u))
UNION ALL SELECT 'asistencia_correcciones', x.id, 'corregido_por', x.corregido_por FROM asistencia_correcciones x
    WHERE x.asistencia_id NOT IN (SELECT id FROM fic_asistencia) AND x.corregido_por IN (SELECT id FROM u)
UNION ALL SELECT 'evidencias', x.id, 'registrado_por o retirada_por', x.registrado_por FROM evidencias x
    WHERE x.id NOT IN (SELECT id FROM fic_evidencia)
      AND (x.registrado_por IN (SELECT id FROM u) OR x.retirada_por IN (SELECT id FROM u))
UNION ALL SELECT 'institucion_documentos_adhesion', x.id, 'registrado_por o retirado_por', x.registrado_por FROM institucion_documentos_adhesion x
    WHERE x.institucion_id NOT IN (SELECT id FROM fic_institucion)
      AND (x.registrado_por IN (SELECT id FROM u) OR x.retirado_por IN (SELECT id FROM u))
UNION ALL SELECT 'recursos', x.id, 'registrado_por', x.registrado_por FROM recursos x
    WHERE x.id NOT IN (SELECT id FROM fic_recurso) AND x.registrado_por IN (SELECT id FROM u)
UNION ALL SELECT 'asignaciones_recursos', x.id, 'recurso_id', x.recurso_id FROM asignaciones_recursos x
    WHERE x.id NOT IN (SELECT id FROM fic_asignacion_recurso) AND x.recurso_id IN (SELECT id FROM fic_recurso)
UNION ALL SELECT 'asignaciones_recursos', x.id, 'registrado_por o devolucion_registrada_por', x.registrado_por FROM asignaciones_recursos x
    WHERE x.id NOT IN (SELECT id FROM fic_asignacion_recurso)
      AND (x.registrado_por IN (SELECT id FROM u) OR x.devolucion_registrada_por IN (SELECT id FROM u))
UNION ALL SELECT 'proyectos', x.id, 'creado_por, finalizado_por o cancelado_por', x.creado_por FROM proyectos x
    WHERE x.id NOT IN (SELECT id FROM fic_proyecto)
      AND (x.creado_por IN (SELECT id FROM u) OR x.finalizado_por IN (SELECT id FROM u) OR x.cancelado_por IN (SELECT id FROM u))
UNION ALL SELECT 'avances', x.id, 'registrado_por o anulado_por', x.registrado_por FROM avances x
    WHERE x.id NOT IN (SELECT id FROM fic_avance)
      AND (x.registrado_por IN (SELECT id FROM u) OR x.anulado_por IN (SELECT id FROM u))
UNION ALL SELECT 'certificados', x.id, 'emitido_por o anulado_por', x.emitido_por FROM certificados x
    WHERE x.id NOT IN (SELECT id FROM fic_certificado)
      AND (x.emitido_por IN (SELECT id FROM u) OR x.anulado_por IN (SELECT id FROM u))
UNION ALL SELECT 'participaciones_competencia', x.id, 'registrado_por o actualizado_por', x.registrado_por FROM participaciones_competencia x
    WHERE x.id NOT IN (SELECT id FROM fic_participacion)
      AND (x.registrado_por IN (SELECT id FROM u) OR x.actualizado_por IN (SELECT id FROM u))
UNION ALL SELECT 'solicitudes_inscripcion', x.id, 'solicitado_por, revisado_por o resuelto_por', x.solicitado_por FROM solicitudes_inscripcion x
    WHERE x.id NOT IN (SELECT id FROM fic_solicitud)
      AND (x.solicitado_por IN (SELECT id FROM u) OR x.revisado_por IN (SELECT id FROM u) OR x.resuelto_por IN (SELECT id FROM u))
UNION ALL SELECT 'solicitudes_retiro', x.id, 'solicitado_por o resuelto_por', x.solicitado_por FROM solicitudes_retiro x
    WHERE x.id NOT IN (SELECT id FROM fic_retiro)
      AND (x.solicitado_por IN (SELECT id FROM u) OR x.resuelto_por IN (SELECT id FROM u))
UNION ALL SELECT 'club_cambios_estado', x.id, 'registrado_por', x.registrado_por FROM club_cambios_estado x
    WHERE x.club_id NOT IN (SELECT id FROM fic_club) AND x.registrado_por IN (SELECT id FROM u)
UNION ALL SELECT 'curso_cambios_estado', x.id, 'registrado_por', x.registrado_por FROM curso_cambios_estado x
    WHERE x.curso_id NOT IN (SELECT id FROM fic_curso) AND x.registrado_por IN (SELECT id FROM u)
UNION ALL SELECT 'parametros_seguimiento', x.id, 'actualizado_por', x.actualizado_por FROM parametros_seguimiento x
    WHERE x.actualizado_por IN (SELECT id FROM u)
UNION ALL SELECT 'respaldos', x.id, 'usuario_id', x.usuario_id FROM respaldos x
    WHERE x.usuario_id IN (SELECT id FROM u);

SELECT 'REFERENCIA_REAL', tabla, id, columna, valor FROM fic_referencia_real ORDER BY tabla, id;

DO $$
DECLARE
    v_total INTEGER := (SELECT count(*) FROM fic_referencia_real);
BEGIN
    IF v_total > 0 THEN
        RAISE EXCEPTION 'Hay % filas reales que apuntan a datos ficticios (listadas arriba como REFERENCIA_REAL); no se borró nada. Corríjalas a mano y repita la limpieza', v_total;
    END IF;
END $$;

SELECT 'AUDITORIA_REAL_CON_IDS_FICTICIOS', count(*)
FROM auditoria a
WHERE a.id NOT IN (SELECT id FROM fic_auditoria)
  AND EXISTS (SELECT 1 FROM fic_entidad fe WHERE fe.entidad = a.entidad AND fe.id = a.entidad_id);

SELECT 'ARCHIVO', x.tabla, x.id, x.ruta, x.hash
FROM (
    SELECT 'autorizaciones_estudiante' AS tabla, a.id, a.documento_ruta AS ruta, a.documento_hash AS hash
    FROM autorizaciones_estudiante a
    WHERE a.estudiante_id IN (SELECT id FROM fic_estudiante) AND a.documento_ruta IS NOT NULL
    UNION ALL
    SELECT 'evidencias', ev.id, ev.archivo_ruta, ev.archivo_hash
    FROM evidencias ev
    WHERE ev.id IN (SELECT id FROM fic_evidencia) AND ev.archivo_ruta IS NOT NULL
    UNION ALL
    SELECT 'certificados', ce.id, ce.archivo_ruta, ce.archivo_hash
    FROM certificados ce
    WHERE ce.id IN (SELECT id FROM fic_certificado) AND ce.archivo_ruta IS NOT NULL AND ce.archivo_eliminado_en IS NULL
    UNION ALL
    SELECT 'institucion_documentos_adhesion', da.id, da.archivo_ruta, da.archivo_hash
    FROM institucion_documentos_adhesion da
    WHERE da.institucion_id IN (SELECT id FROM fic_institucion) AND da.archivo_ruta IS NOT NULL
) x
ORDER BY x.tabla, x.id;

ALTER TABLE actividad_contenidos DISABLE TRIGGER trg_actividad_contenidos_validar;
ALTER TABLE actividad_reprogramaciones DISABLE TRIGGER trg_reprogramaciones_proteger;
ALTER TABLE actividades DISABLE TRIGGER trg_actividades_borrado;
ALTER TABLE asignaciones_recursos DISABLE TRIGGER trg_asignaciones_recursos_sin_borrado;
ALTER TABLE asistencia_correcciones DISABLE TRIGGER trg_asistencia_correcciones_sin_borrado;
ALTER TABLE asistencias DISABLE TRIGGER trg_asistencias_sin_borrado;
ALTER TABLE auditoria DISABLE TRIGGER trg_auditoria_solo_insercion;
ALTER TABLE autorizaciones_estudiante DISABLE TRIGGER trg_autorizaciones_anonimizadas;
ALTER TABLE avance_competencias DISABLE TRIGGER trg_avance_competencias_validar;
ALTER TABLE avances DISABLE TRIGGER trg_avances_sin_borrado;
ALTER TABLE avisos_correo DISABLE TRIGGER trg_avisos_correo_solo_insercion;
ALTER TABLE categorias_competencia DISABLE TRIGGER trg_categorias_sin_borrado;
ALTER TABLE certificados DISABLE TRIGGER trg_certificados_validar;
ALTER TABLE club_cambios_estado DISABLE TRIGGER trg_club_cambios_estado_proteger;
ALTER TABLE clubes DISABLE TRIGGER trg_clubes_sin_borrado;
ALTER TABLE competencias DISABLE TRIGGER trg_competencias_sin_borrado;
ALTER TABLE curso_cambios_estado DISABLE TRIGGER trg_curso_cambios_estado_proteger;
ALTER TABLE cursos DISABLE TRIGGER trg_cursos_borrado;
ALTER TABLE ediciones_competencia DISABLE TRIGGER trg_ediciones_sin_borrado;
ALTER TABLE estudiantes DISABLE TRIGGER trg_estudiantes_anonimizacion;
ALTER TABLE evidencia_estudiantes DISABLE TRIGGER trg_evidencia_estudiantes_declaracion_fotografia;
ALTER TABLE evidencia_estudiantes DISABLE TRIGGER trg_evidencia_estudiantes_validar;
ALTER TABLE evidencias DISABLE TRIGGER trg_evidencias_sin_borrado;
ALTER TABLE horarios DISABLE TRIGGER trg_horarios_validar;
ALTER TABLE inscripciones DISABLE TRIGGER trg_inscripciones_sin_borrado;
ALTER TABLE inscripciones_curso DISABLE TRIGGER trg_inscripciones_curso_sin_borrado;
ALTER TABLE institucion_documentos_adhesion DISABLE TRIGGER trg_documentos_adhesion_sin_borrado;
ALTER TABLE participaciones_competencia DISABLE TRIGGER trg_participaciones_competencia_validar;
ALTER TABLE proyecto_evidencias DISABLE TRIGGER trg_proyecto_evidencias_validar;
ALTER TABLE proyecto_integrantes DISABLE TRIGGER trg_proyecto_integrantes_validar;
ALTER TABLE proyectos DISABLE TRIGGER trg_proyectos_sin_borrado;
ALTER TABLE recursos DISABLE TRIGGER trg_recursos_sin_borrado;
ALTER TABLE solicitudes_inscripcion DISABLE TRIGGER trg_solicitudes_inscripcion_sin_borrado;
ALTER TABLE solicitudes_retiro DISABLE TRIGGER trg_solicitudes_retiro_validar;
ALTER TABLE solicitudes_retiro_cursos DISABLE TRIGGER trg_solicitudes_retiro_cursos_validar;

WITH borradas AS (DELETE FROM evidencia_estudiantes WHERE evidencia_id IN (SELECT id FROM fic_evidencia) OR estudiante_id IN (SELECT id FROM fic_estudiante) RETURNING 1)
SELECT 'BORRADO', 'evidencia_estudiantes', count(*) FROM borradas;

WITH borradas AS (DELETE FROM proyecto_evidencias WHERE proyecto_id IN (SELECT id FROM fic_proyecto) OR evidencia_id IN (SELECT id FROM fic_evidencia) RETURNING 1)
SELECT 'BORRADO', 'proyecto_evidencias', count(*) FROM borradas;

WITH borradas AS (DELETE FROM proyecto_integrantes WHERE proyecto_id IN (SELECT id FROM fic_proyecto) OR estudiante_id IN (SELECT id FROM fic_estudiante) RETURNING 1)
SELECT 'BORRADO', 'proyecto_integrantes', count(*) FROM borradas;

WITH borradas AS (DELETE FROM avance_competencias WHERE avance_id IN (SELECT id FROM fic_avance) RETURNING 1)
SELECT 'BORRADO', 'avance_competencias', count(*) FROM borradas;

WITH borradas AS (DELETE FROM avances WHERE id IN (SELECT id FROM fic_avance) RETURNING 1)
SELECT 'BORRADO', 'avances', count(*) FROM borradas;

WITH borradas AS (DELETE FROM avisos_correo WHERE id IN (SELECT id FROM fic_aviso) RETURNING 1)
SELECT 'BORRADO', 'avisos_correo', count(*) FROM borradas;

WITH borradas AS (DELETE FROM certificados WHERE id IN (SELECT id FROM fic_certificado) RETURNING 1)
SELECT 'BORRADO', 'certificados', count(*) FROM borradas;

WITH borradas AS (DELETE FROM participaciones_competencia WHERE id IN (SELECT id FROM fic_participacion) RETURNING 1)
SELECT 'BORRADO', 'participaciones_competencia', count(*) FROM borradas;

WITH borradas AS (DELETE FROM solicitudes_retiro_cursos WHERE solicitud_retiro_id IN (SELECT id FROM fic_retiro) RETURNING 1)
SELECT 'BORRADO', 'solicitudes_retiro_cursos', count(*) FROM borradas;

WITH borradas AS (DELETE FROM solicitudes_retiro WHERE id IN (SELECT id FROM fic_retiro) RETURNING 1)
SELECT 'BORRADO', 'solicitudes_retiro', count(*) FROM borradas;

WITH borradas AS (DELETE FROM solicitudes_inscripcion WHERE id IN (SELECT id FROM fic_solicitud) RETURNING 1)
SELECT 'BORRADO', 'solicitudes_inscripcion', count(*) FROM borradas;

WITH borradas AS (DELETE FROM asistencia_correcciones WHERE asistencia_id IN (SELECT id FROM fic_asistencia) RETURNING 1)
SELECT 'BORRADO', 'asistencia_correcciones', count(*) FROM borradas;

WITH borradas AS (DELETE FROM asistencias WHERE id IN (SELECT id FROM fic_asistencia) RETURNING 1)
SELECT 'BORRADO', 'asistencias', count(*) FROM borradas;

WITH borradas AS (DELETE FROM evidencias WHERE id IN (SELECT id FROM fic_evidencia) RETURNING 1)
SELECT 'BORRADO', 'evidencias', count(*) FROM borradas;

WITH borradas AS (DELETE FROM actividad_contenidos WHERE actividad_id IN (SELECT id FROM fic_actividad) RETURNING 1)
SELECT 'BORRADO', 'actividad_contenidos', count(*) FROM borradas;

WITH borradas AS (DELETE FROM actividad_reprogramaciones WHERE actividad_id IN (SELECT id FROM fic_actividad) RETURNING 1)
SELECT 'BORRADO', 'actividad_reprogramaciones', count(*) FROM borradas;

WITH borradas AS (DELETE FROM proyectos WHERE id IN (SELECT id FROM fic_proyecto) RETURNING 1)
SELECT 'BORRADO', 'proyectos', count(*) FROM borradas;

WITH borradas AS (DELETE FROM actividades WHERE id IN (SELECT id FROM fic_actividad) RETURNING 1)
SELECT 'BORRADO', 'actividades', count(*) FROM borradas;

WITH borradas AS (DELETE FROM inscripciones_curso WHERE id IN (SELECT id FROM fic_inscripcion_curso) RETURNING 1)
SELECT 'BORRADO', 'inscripciones_curso', count(*) FROM borradas;

WITH borradas AS (DELETE FROM horarios WHERE curso_id IN (SELECT id FROM fic_curso) RETURNING 1)
SELECT 'BORRADO', 'horarios', count(*) FROM borradas;

WITH borradas AS (DELETE FROM curso_cambios_estado WHERE curso_id IN (SELECT id FROM fic_curso) RETURNING 1)
SELECT 'BORRADO', 'curso_cambios_estado', count(*) FROM borradas;

WITH borradas AS (DELETE FROM cursos WHERE id IN (SELECT id FROM fic_curso) RETURNING 1)
SELECT 'BORRADO', 'cursos', count(*) FROM borradas;

WITH borradas AS (DELETE FROM inscripciones WHERE id IN (SELECT id FROM fic_inscripcion) RETURNING 1)
SELECT 'BORRADO', 'inscripciones', count(*) FROM borradas;

WITH borradas AS (DELETE FROM club_cambios_estado WHERE club_id IN (SELECT id FROM fic_club) RETURNING 1)
SELECT 'BORRADO', 'club_cambios_estado', count(*) FROM borradas;

WITH borradas AS (DELETE FROM asignaciones_recursos WHERE id IN (SELECT id FROM fic_asignacion_recurso) RETURNING 1)
SELECT 'BORRADO', 'asignaciones_recursos', count(*) FROM borradas;

WITH borradas AS (DELETE FROM recursos WHERE id IN (SELECT id FROM fic_recurso) RETURNING 1)
SELECT 'BORRADO', 'recursos', count(*) FROM borradas;

WITH borradas AS (DELETE FROM clubes WHERE id IN (SELECT id FROM fic_club) RETURNING 1)
SELECT 'BORRADO', 'clubes', count(*) FROM borradas;

WITH borradas AS (DELETE FROM autorizaciones_estudiante WHERE estudiante_id IN (SELECT id FROM fic_estudiante) RETURNING 1)
SELECT 'BORRADO', 'autorizaciones_estudiante', count(*) FROM borradas;

WITH borradas AS (DELETE FROM estudiantes WHERE id IN (SELECT id FROM fic_estudiante) RETURNING 1)
SELECT 'BORRADO', 'estudiantes', count(*) FROM borradas;

WITH borradas AS (DELETE FROM docentes WHERE id IN (SELECT id FROM fic_docente) RETURNING 1)
SELECT 'BORRADO', 'docentes', count(*) FROM borradas;

WITH borradas AS (DELETE FROM categorias_competencia WHERE id IN (SELECT id FROM fic_categoria) RETURNING 1)
SELECT 'BORRADO', 'categorias_competencia', count(*) FROM borradas;

WITH borradas AS (DELETE FROM ediciones_competencia WHERE id IN (SELECT id FROM fic_edicion) RETURNING 1)
SELECT 'BORRADO', 'ediciones_competencia', count(*) FROM borradas;

WITH borradas AS (DELETE FROM competencias WHERE id IN (SELECT id FROM fic_competencia) RETURNING 1)
SELECT 'BORRADO', 'competencias', count(*) FROM borradas;

WITH borradas AS (DELETE FROM institucion_documentos_adhesion WHERE institucion_id IN (SELECT id FROM fic_institucion) RETURNING 1)
SELECT 'BORRADO', 'institucion_documentos_adhesion', count(*) FROM borradas;

UPDATE instituciones SET responsable_id = NULL WHERE id IN (SELECT id FROM fic_institucion);

WITH borradas AS (DELETE FROM auditoria WHERE id IN (SELECT id FROM fic_auditoria) RETURNING 1)
SELECT 'BORRADO', 'auditoria', count(*) FROM borradas;

WITH borradas AS (DELETE FROM tokens_recuperacion WHERE usuario_id IN (SELECT id FROM fic_usuario) RETURNING 1)
SELECT 'BORRADO', 'tokens_recuperacion', count(*) FROM borradas;

WITH borradas AS (DELETE FROM tokens_revocados WHERE usuario_id IN (SELECT id FROM fic_usuario) RETURNING 1)
SELECT 'BORRADO', 'tokens_revocados', count(*) FROM borradas;

WITH borradas AS (DELETE FROM usuarios WHERE id IN (SELECT id FROM fic_usuario) RETURNING 1)
SELECT 'BORRADO', 'usuarios', count(*) FROM borradas;

WITH borradas AS (DELETE FROM instituciones WHERE id IN (SELECT id FROM fic_institucion) RETURNING 1)
SELECT 'BORRADO', 'instituciones', count(*) FROM borradas;

WITH borradas AS (DELETE FROM periodos_academicos WHERE id IN (SELECT id FROM fic_periodo) RETURNING 1)
SELECT 'BORRADO', 'periodos_academicos', count(*) FROM borradas;

ALTER TABLE actividad_contenidos ENABLE TRIGGER trg_actividad_contenidos_validar;
ALTER TABLE actividad_reprogramaciones ENABLE TRIGGER trg_reprogramaciones_proteger;
ALTER TABLE actividades ENABLE TRIGGER trg_actividades_borrado;
ALTER TABLE asignaciones_recursos ENABLE TRIGGER trg_asignaciones_recursos_sin_borrado;
ALTER TABLE asistencia_correcciones ENABLE TRIGGER trg_asistencia_correcciones_sin_borrado;
ALTER TABLE asistencias ENABLE TRIGGER trg_asistencias_sin_borrado;
ALTER TABLE auditoria ENABLE TRIGGER trg_auditoria_solo_insercion;
ALTER TABLE autorizaciones_estudiante ENABLE TRIGGER trg_autorizaciones_anonimizadas;
ALTER TABLE avance_competencias ENABLE TRIGGER trg_avance_competencias_validar;
ALTER TABLE avances ENABLE TRIGGER trg_avances_sin_borrado;
ALTER TABLE avisos_correo ENABLE TRIGGER trg_avisos_correo_solo_insercion;
ALTER TABLE categorias_competencia ENABLE TRIGGER trg_categorias_sin_borrado;
ALTER TABLE certificados ENABLE TRIGGER trg_certificados_validar;
ALTER TABLE club_cambios_estado ENABLE TRIGGER trg_club_cambios_estado_proteger;
ALTER TABLE clubes ENABLE TRIGGER trg_clubes_sin_borrado;
ALTER TABLE competencias ENABLE TRIGGER trg_competencias_sin_borrado;
ALTER TABLE curso_cambios_estado ENABLE TRIGGER trg_curso_cambios_estado_proteger;
ALTER TABLE cursos ENABLE TRIGGER trg_cursos_borrado;
ALTER TABLE ediciones_competencia ENABLE TRIGGER trg_ediciones_sin_borrado;
ALTER TABLE estudiantes ENABLE TRIGGER trg_estudiantes_anonimizacion;
ALTER TABLE evidencia_estudiantes ENABLE TRIGGER trg_evidencia_estudiantes_declaracion_fotografia;
ALTER TABLE evidencia_estudiantes ENABLE TRIGGER trg_evidencia_estudiantes_validar;
ALTER TABLE evidencias ENABLE TRIGGER trg_evidencias_sin_borrado;
ALTER TABLE horarios ENABLE TRIGGER trg_horarios_validar;
ALTER TABLE inscripciones ENABLE TRIGGER trg_inscripciones_sin_borrado;
ALTER TABLE inscripciones_curso ENABLE TRIGGER trg_inscripciones_curso_sin_borrado;
ALTER TABLE institucion_documentos_adhesion ENABLE TRIGGER trg_documentos_adhesion_sin_borrado;
ALTER TABLE participaciones_competencia ENABLE TRIGGER trg_participaciones_competencia_validar;
ALTER TABLE proyecto_evidencias ENABLE TRIGGER trg_proyecto_evidencias_validar;
ALTER TABLE proyecto_integrantes ENABLE TRIGGER trg_proyecto_integrantes_validar;
ALTER TABLE proyectos ENABLE TRIGGER trg_proyectos_sin_borrado;
ALTER TABLE recursos ENABLE TRIGGER trg_recursos_sin_borrado;
ALTER TABLE solicitudes_inscripcion ENABLE TRIGGER trg_solicitudes_inscripcion_sin_borrado;
ALTER TABLE solicitudes_retiro ENABLE TRIGGER trg_solicitudes_retiro_validar;
ALTER TABLE solicitudes_retiro_cursos ENABLE TRIGGER trg_solicitudes_retiro_cursos_validar;

DO $$
DECLARE
    v_inactivos TEXT;
BEGIN
    SELECT string_agg(c.relname || '.' || t.tgname, ', ' ORDER BY c.relname, t.tgname) INTO v_inactivos
    FROM pg_trigger t
    JOIN pg_class c ON c.oid = t.tgrelid
    JOIN pg_namespace n ON n.oid = c.relnamespace
    WHERE n.nspname = 'public' AND t.tgenabled <> 'O';
    IF v_inactivos IS NOT NULL THEN
        RAISE EXCEPTION 'Quedaron disparadores desactivados: %; no se confirma la limpieza', v_inactivos;
    END IF;
END $$;

SELECT 'DISPARADORES_REACTIVADOS', count(*)
FROM pg_trigger t
JOIN pg_class c ON c.oid = t.tgrelid
WHERE (c.relname, t.tgname) IN (VALUES
           ('actividad_contenidos', 'trg_actividad_contenidos_validar'),
           ('actividad_reprogramaciones', 'trg_reprogramaciones_proteger'),
           ('actividades', 'trg_actividades_borrado'),
           ('asignaciones_recursos', 'trg_asignaciones_recursos_sin_borrado'),
           ('asistencia_correcciones', 'trg_asistencia_correcciones_sin_borrado'),
           ('asistencias', 'trg_asistencias_sin_borrado'),
           ('auditoria', 'trg_auditoria_solo_insercion'),
           ('autorizaciones_estudiante', 'trg_autorizaciones_anonimizadas'),
           ('avance_competencias', 'trg_avance_competencias_validar'),
           ('avances', 'trg_avances_sin_borrado'),
           ('avisos_correo', 'trg_avisos_correo_solo_insercion'),
           ('categorias_competencia', 'trg_categorias_sin_borrado'),
           ('certificados', 'trg_certificados_validar'),
           ('club_cambios_estado', 'trg_club_cambios_estado_proteger'),
           ('clubes', 'trg_clubes_sin_borrado'),
           ('competencias', 'trg_competencias_sin_borrado'),
           ('curso_cambios_estado', 'trg_curso_cambios_estado_proteger'),
           ('cursos', 'trg_cursos_borrado'),
           ('ediciones_competencia', 'trg_ediciones_sin_borrado'),
           ('estudiantes', 'trg_estudiantes_anonimizacion'),
           ('evidencia_estudiantes', 'trg_evidencia_estudiantes_declaracion_fotografia'),
           ('evidencia_estudiantes', 'trg_evidencia_estudiantes_validar'),
           ('evidencias', 'trg_evidencias_sin_borrado'),
           ('horarios', 'trg_horarios_validar'),
           ('inscripciones', 'trg_inscripciones_sin_borrado'),
           ('inscripciones_curso', 'trg_inscripciones_curso_sin_borrado'),
           ('institucion_documentos_adhesion', 'trg_documentos_adhesion_sin_borrado'),
           ('participaciones_competencia', 'trg_participaciones_competencia_validar'),
           ('proyecto_evidencias', 'trg_proyecto_evidencias_validar'),
           ('proyecto_integrantes', 'trg_proyecto_integrantes_validar'),
           ('proyectos', 'trg_proyectos_sin_borrado'),
           ('recursos', 'trg_recursos_sin_borrado'),
           ('solicitudes_inscripcion', 'trg_solicitudes_inscripcion_sin_borrado'),
           ('solicitudes_retiro', 'trg_solicitudes_retiro_validar'),
           ('solicitudes_retiro_cursos', 'trg_solicitudes_retiro_cursos_validar')
       )
  AND t.tgenabled = 'O';

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM instituciones WHERE codigo_amie LIKE '99D9%')
        OR EXISTS (SELECT 1 FROM usuarios WHERE username ~ '\.demo[0-9]*$' AND lower(email) LIKE '%@demo.tipi.test')
        OR EXISTS (SELECT 1 FROM periodos_academicos WHERE nombre = 'Período de demostración (datos ficticios)')
        OR EXISTS (SELECT 1 FROM competencias WHERE nombre LIKE '%(datos ficticios)')
        OR EXISTS (SELECT 1 FROM recursos WHERE codigo LIKE 'DEMO-%') THEN
        RAISE EXCEPTION 'Después de borrar todavía quedan datos ficticios; no se confirma la limpieza';
    END IF;
END $$;

COMMIT;
