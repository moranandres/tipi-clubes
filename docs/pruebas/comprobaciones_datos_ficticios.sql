\set ON_ERROR_STOP on
\set QUIET on
\pset format unaligned
\pset tuples_only on
\pset fieldsep '|'
\pset footer off
\if :{?base_confirmada}
\else
\echo 'Falta la variable base_confirmada. Ejecute: psql -v base_confirmada=<base conectada> -f docs/pruebas/comprobaciones_datos_ficticios.sql'
\set base_confirmada ''
\endif

BEGIN ISOLATION LEVEL REPEATABLE READ;

SELECT set_config('tipi.base_confirmada', :'base_confirmada', true) AS fic_a \gset

DO $$
BEGIN
    IF current_setting('tipi.base_confirmada') <> current_database() THEN
        RAISE EXCEPTION 'La base confirmada «%» no es la base conectada «%»; repita con -v base_confirmada=<base conectada>', current_setting('tipi.base_confirmada'), current_database();
    END IF;
END $$;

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

SELECT 'TABLA', tabla, ficticias, reales
FROM (
SELECT 01 AS orden, 'instituciones' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_institucion)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_institucion))) AS reales FROM instituciones
UNION ALL
SELECT 02 AS orden, 'periodos_academicos' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_periodo)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_periodo))) AS reales FROM periodos_academicos
UNION ALL
SELECT 03 AS orden, 'usuarios' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_usuario)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_usuario))) AS reales FROM usuarios
UNION ALL
SELECT 04 AS orden, 'docentes' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_docente)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_docente))) AS reales FROM docentes
UNION ALL
SELECT 05 AS orden, 'clubes' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_club)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_club))) AS reales FROM clubes
UNION ALL
SELECT 06 AS orden, 'club_cambios_estado' AS tabla, count(*) FILTER (WHERE club_id IN (SELECT id FROM fic_club)) AS ficticias, count(*) FILTER (WHERE NOT (club_id IN (SELECT id FROM fic_club))) AS reales FROM club_cambios_estado
UNION ALL
SELECT 07 AS orden, 'cursos' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_curso)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_curso))) AS reales FROM cursos
UNION ALL
SELECT 08 AS orden, 'curso_cambios_estado' AS tabla, count(*) FILTER (WHERE curso_id IN (SELECT id FROM fic_curso)) AS ficticias, count(*) FILTER (WHERE NOT (curso_id IN (SELECT id FROM fic_curso))) AS reales FROM curso_cambios_estado
UNION ALL
SELECT 09 AS orden, 'horarios' AS tabla, count(*) FILTER (WHERE curso_id IN (SELECT id FROM fic_curso)) AS ficticias, count(*) FILTER (WHERE NOT (curso_id IN (SELECT id FROM fic_curso))) AS reales FROM horarios
UNION ALL
SELECT 10 AS orden, 'estudiantes' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_estudiante)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_estudiante))) AS reales FROM estudiantes
UNION ALL
SELECT 11 AS orden, 'autorizaciones_estudiante' AS tabla, count(*) FILTER (WHERE estudiante_id IN (SELECT id FROM fic_estudiante)) AS ficticias, count(*) FILTER (WHERE NOT (estudiante_id IN (SELECT id FROM fic_estudiante))) AS reales FROM autorizaciones_estudiante
UNION ALL
SELECT 12 AS orden, 'inscripciones' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_inscripcion)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_inscripcion))) AS reales FROM inscripciones
UNION ALL
SELECT 13 AS orden, 'inscripciones_curso' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_inscripcion_curso)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_inscripcion_curso))) AS reales FROM inscripciones_curso
UNION ALL
SELECT 14 AS orden, 'solicitudes_inscripcion' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_solicitud)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_solicitud))) AS reales FROM solicitudes_inscripcion
UNION ALL
SELECT 15 AS orden, 'solicitudes_retiro' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_retiro)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_retiro))) AS reales FROM solicitudes_retiro
UNION ALL
SELECT 16 AS orden, 'solicitudes_retiro_cursos' AS tabla, count(*) FILTER (WHERE solicitud_retiro_id IN (SELECT id FROM fic_retiro)) AS ficticias, count(*) FILTER (WHERE NOT (solicitud_retiro_id IN (SELECT id FROM fic_retiro))) AS reales FROM solicitudes_retiro_cursos
UNION ALL
SELECT 17 AS orden, 'actividades' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_actividad)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_actividad))) AS reales FROM actividades
UNION ALL
SELECT 18 AS orden, 'actividad_contenidos' AS tabla, count(*) FILTER (WHERE actividad_id IN (SELECT id FROM fic_actividad)) AS ficticias, count(*) FILTER (WHERE NOT (actividad_id IN (SELECT id FROM fic_actividad))) AS reales FROM actividad_contenidos
UNION ALL
SELECT 19 AS orden, 'actividad_reprogramaciones' AS tabla, count(*) FILTER (WHERE actividad_id IN (SELECT id FROM fic_actividad)) AS ficticias, count(*) FILTER (WHERE NOT (actividad_id IN (SELECT id FROM fic_actividad))) AS reales FROM actividad_reprogramaciones
UNION ALL
SELECT 20 AS orden, 'asistencias' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_asistencia)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_asistencia))) AS reales FROM asistencias
UNION ALL
SELECT 21 AS orden, 'asistencia_correcciones' AS tabla, count(*) FILTER (WHERE asistencia_id IN (SELECT id FROM fic_asistencia)) AS ficticias, count(*) FILTER (WHERE NOT (asistencia_id IN (SELECT id FROM fic_asistencia))) AS reales FROM asistencia_correcciones
UNION ALL
SELECT 22 AS orden, 'evidencias' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_evidencia)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_evidencia))) AS reales FROM evidencias
UNION ALL
SELECT 23 AS orden, 'evidencia_estudiantes' AS tabla, count(*) FILTER (WHERE evidencia_id IN (SELECT id FROM fic_evidencia)) AS ficticias, count(*) FILTER (WHERE NOT (evidencia_id IN (SELECT id FROM fic_evidencia))) AS reales FROM evidencia_estudiantes
UNION ALL
SELECT 24 AS orden, 'proyectos' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_proyecto)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_proyecto))) AS reales FROM proyectos
UNION ALL
SELECT 25 AS orden, 'proyecto_integrantes' AS tabla, count(*) FILTER (WHERE proyecto_id IN (SELECT id FROM fic_proyecto)) AS ficticias, count(*) FILTER (WHERE NOT (proyecto_id IN (SELECT id FROM fic_proyecto))) AS reales FROM proyecto_integrantes
UNION ALL
SELECT 26 AS orden, 'proyecto_evidencias' AS tabla, count(*) FILTER (WHERE proyecto_id IN (SELECT id FROM fic_proyecto)) AS ficticias, count(*) FILTER (WHERE NOT (proyecto_id IN (SELECT id FROM fic_proyecto))) AS reales FROM proyecto_evidencias
UNION ALL
SELECT 27 AS orden, 'avances' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_avance)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_avance))) AS reales FROM avances
UNION ALL
SELECT 28 AS orden, 'avance_competencias' AS tabla, count(*) FILTER (WHERE avance_id IN (SELECT id FROM fic_avance)) AS ficticias, count(*) FILTER (WHERE NOT (avance_id IN (SELECT id FROM fic_avance))) AS reales FROM avance_competencias
UNION ALL
SELECT 29 AS orden, 'competencias' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_competencia)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_competencia))) AS reales FROM competencias
UNION ALL
SELECT 30 AS orden, 'ediciones_competencia' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_edicion)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_edicion))) AS reales FROM ediciones_competencia
UNION ALL
SELECT 31 AS orden, 'categorias_competencia' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_categoria)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_categoria))) AS reales FROM categorias_competencia
UNION ALL
SELECT 32 AS orden, 'participaciones_competencia' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_participacion)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_participacion))) AS reales FROM participaciones_competencia
UNION ALL
SELECT 33 AS orden, 'certificados' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_certificado)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_certificado))) AS reales FROM certificados
UNION ALL
SELECT 34 AS orden, 'avisos_correo' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_aviso)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_aviso))) AS reales FROM avisos_correo
UNION ALL
SELECT 35 AS orden, 'auditoria' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_auditoria)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_auditoria))) AS reales FROM auditoria
UNION ALL
SELECT 36 AS orden, 'tokens_recuperacion' AS tabla, count(*) FILTER (WHERE usuario_id IN (SELECT id FROM fic_usuario)) AS ficticias, count(*) FILTER (WHERE NOT (usuario_id IN (SELECT id FROM fic_usuario))) AS reales FROM tokens_recuperacion
UNION ALL
SELECT 37 AS orden, 'tokens_revocados' AS tabla, count(*) FILTER (WHERE usuario_id IN (SELECT id FROM fic_usuario)) AS ficticias, count(*) FILTER (WHERE NOT (usuario_id IN (SELECT id FROM fic_usuario))) AS reales FROM tokens_revocados
UNION ALL
SELECT 38 AS orden, 'catalogo_contenidos' AS tabla, count(*) FILTER (WHERE false) AS ficticias, count(*) FILTER (WHERE NOT (false)) AS reales FROM catalogo_contenidos
UNION ALL
SELECT 39 AS orden, 'parametros_seguimiento' AS tabla, count(*) FILTER (WHERE false) AS ficticias, count(*) FILTER (WHERE NOT (false)) AS reales FROM parametros_seguimiento
UNION ALL
SELECT 40 AS orden, 'respaldos' AS tabla, count(*) FILTER (WHERE false) AS ficticias, count(*) FILTER (WHERE NOT (false)) AS reales FROM respaldos
UNION ALL
SELECT 41 AS orden, 'roles' AS tabla, count(*) FILTER (WHERE false) AS ficticias, count(*) FILTER (WHERE NOT (false)) AS reales FROM roles
UNION ALL
SELECT 42 AS orden, 'institucion_documentos_adhesion' AS tabla, count(*) FILTER (WHERE institucion_id IN (SELECT id FROM fic_institucion)) AS ficticias, count(*) FILTER (WHERE NOT (institucion_id IN (SELECT id FROM fic_institucion))) AS reales FROM institucion_documentos_adhesion
UNION ALL
SELECT 43 AS orden, 'recursos' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_recurso)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_recurso))) AS reales FROM recursos
UNION ALL
SELECT 44 AS orden, 'asignaciones_recursos' AS tabla, count(*) FILTER (WHERE id IN (SELECT id FROM fic_asignacion_recurso)) AS ficticias, count(*) FILTER (WHERE NOT (id IN (SELECT id FROM fic_asignacion_recurso))) AS reales FROM asignaciones_recursos
) t
ORDER BY orden;

WITH hoy AS (SELECT fn_hoy_guayaquil() AS d),
gracia AS (SELECT coalesce((SELECT dias_gracia_registro FROM parametros_seguimiento WHERE id = 1), 2) AS g),
pantallas AS (
    SELECT 01 AS o, 'catálogo de clubes' AS pantalla, 'clubes activos publicados' AS detalle, count(*) AS filas
    FROM clubes c JOIN instituciones i ON i.id = c.institucion_id JOIN periodos_academicos p ON p.id = c.periodo_id
    WHERE c.id IN (SELECT id FROM fic_club) AND c.estado = 'ACTIVO' AND i.estado_adhesion = 'ADHERIDA' AND p.activo
    UNION ALL SELECT 02, 'instituciones', estado_adhesion::text, count(*) FROM instituciones WHERE id IN (SELECT id FROM fic_institucion) GROUP BY estado_adhesion
    UNION ALL SELECT 03, 'clubes', estado::text, count(*) FROM clubes WHERE id IN (SELECT id FROM fic_club) GROUP BY estado
    UNION ALL SELECT 04, 'clubes', 'cambios de estado con motivo', count(*) FROM club_cambios_estado WHERE club_id IN (SELECT id FROM fic_club) AND motivo IS NOT NULL
    UNION ALL SELECT 05, 'docentes', CASE WHEN usuario_id IS NULL THEN 'sin cuenta' ELSE 'con cuenta' END, count(*) FROM docentes WHERE id IN (SELECT id FROM fic_docente) GROUP BY usuario_id IS NULL
    UNION ALL SELECT 06, 'períodos', CASE WHEN activo THEN 'activo' ELSE 'inactivo' END, count(*) FROM periodos_academicos WHERE id IN (SELECT id FROM fic_periodo) GROUP BY activo
    UNION ALL SELECT 07, 'estudiantes', estado::text, count(*) FROM estudiantes WHERE id IN (SELECT id FROM fic_estudiante) GROUP BY estado
    UNION ALL SELECT 08, 'historial del estudiante', 'estudiantes en dos clubes', count(*) FROM (SELECT estudiante_id FROM inscripciones WHERE id IN (SELECT id FROM fic_inscripcion) GROUP BY estudiante_id HAVING count(DISTINCT club_id) > 1) x
    UNION ALL SELECT 09, 'historial del estudiante', 'inscripciones ' || estado::text, count(*) FROM inscripciones WHERE id IN (SELECT id FROM fic_inscripcion) GROUP BY estado
    UNION ALL SELECT 10, 'autorizaciones', tipo::text || ' ' || estado::text, count(*) FROM autorizaciones_estudiante WHERE estudiante_id IN (SELECT id FROM fic_estudiante) GROUP BY tipo, estado
    UNION ALL SELECT 11, 'solicitudes de inscripción', nivel::text || ' ' || estado::text, count(*) FROM solicitudes_inscripcion WHERE id IN (SELECT id FROM fic_solicitud) GROUP BY nivel, estado
    UNION ALL SELECT 12, 'solicitudes de retiro', estado::text, count(*) FROM solicitudes_retiro WHERE id IN (SELECT id FROM fic_retiro) GROUP BY estado
    UNION ALL SELECT 13, 'cursos y horarios', 'cursos ' || nivel::text || ' ' || estado::text, count(*) FROM cursos WHERE id IN (SELECT id FROM fic_curso) GROUP BY nivel, estado
    UNION ALL SELECT 14, 'cursos y horarios', 'horarios', count(*) FROM horarios WHERE curso_id IN (SELECT id FROM fic_curso)
    UNION ALL SELECT 15, 'cursos y horarios', 'inscripciones en cursos ' || estado::text, count(*) FROM inscripciones_curso WHERE id IN (SELECT id FROM fic_inscripcion_curso) GROUP BY estado
    UNION ALL SELECT 16, 'competencias', 'competencias', count(*) FROM fic_competencia
    UNION ALL SELECT 17, 'competencias', 'ediciones', count(*) FROM fic_edicion
    UNION ALL SELECT 18, 'competencias', 'categorías', count(*) FROM fic_categoria
    UNION ALL SELECT 19, 'competencias', 'participaciones', count(*) FROM fic_participacion
    UNION ALL SELECT 20, 'certificados', tipo::text || ' ' || estado::text, count(*) FROM certificados WHERE id IN (SELECT id FROM fic_certificado) GROUP BY tipo, estado
    UNION ALL SELECT 21, 'actividades y sesiones', estado::text, count(*) FROM actividades WHERE id IN (SELECT id FROM fic_actividad) GROUP BY estado
    UNION ALL SELECT 22, 'actividades y sesiones', 'reprogramaciones', count(*) FROM actividad_reprogramaciones WHERE actividad_id IN (SELECT id FROM fic_actividad)
    UNION ALL SELECT 23, 'actividades y sesiones', 'contenidos del catálogo', count(*) FROM actividad_contenidos WHERE actividad_id IN (SELECT id FROM fic_actividad)
    UNION ALL SELECT 24, 'asistencia', estado::text, count(*) FROM asistencias WHERE id IN (SELECT id FROM fic_asistencia) GROUP BY estado
    UNION ALL SELECT 25, 'asistencia', 'correcciones', count(*) FROM asistencia_correcciones WHERE asistencia_id IN (SELECT id FROM fic_asistencia)
    UNION ALL SELECT 26, 'evidencias', tipo::text || ' ' || estado::text, count(*) FROM evidencias WHERE id IN (SELECT id FROM fic_evidencia) GROUP BY tipo, estado
    UNION ALL SELECT 27, 'evidencias', 'estudiantes etiquetados', count(*) FROM evidencia_estudiantes WHERE evidencia_id IN (SELECT id FROM fic_evidencia)
    UNION ALL SELECT 28, 'evidencias', 'fotografías con estudiantes sin uso de imagen otorgado', count(*)
        FROM evidencia_estudiantes ee JOIN evidencias ev ON ev.id = ee.evidencia_id
        WHERE ev.id IN (SELECT id FROM fic_evidencia) AND ev.tipo = 'FOTOGRAFIA'
          AND NOT EXISTS (SELECT 1 FROM autorizaciones_estudiante a WHERE a.estudiante_id = ee.estudiante_id AND a.tipo = 'USO_IMAGEN' AND a.estado = 'OTORGADA')
    UNION ALL SELECT 29, 'proyectos', estado::text, count(*) FROM proyectos WHERE id IN (SELECT id FROM fic_proyecto) GROUP BY estado
    UNION ALL SELECT 30, 'proyectos', 'integrantes', count(*) FROM proyecto_integrantes WHERE proyecto_id IN (SELECT id FROM fic_proyecto)
    UNION ALL SELECT 31, 'proyectos', 'evidencias vinculadas', count(*) FROM proyecto_evidencias WHERE proyecto_id IN (SELECT id FROM fic_proyecto)
    UNION ALL SELECT 32, 'avances y resultados', alcance::text || ' ' || estado::text, count(*) FROM avances WHERE id IN (SELECT id FROM fic_avance) GROUP BY alcance, estado
    UNION ALL SELECT 33, 'avances y resultados', 'competencias evaluadas', count(*) FROM avance_competencias WHERE avance_id IN (SELECT id FROM fic_avance)
    UNION ALL SELECT 34, 'seguimiento', 'actividades ' || CASE
            WHEN a.estado = 'CANCELADA' THEN 'CANCELADA'
            WHEN a.estado = 'EJECUTADA' THEN 'EJECUTADA'
            WHEN a.fecha > (SELECT d FROM hoy) THEN 'POR_EJECUTAR'
            WHEN a.fecha < (SELECT d FROM hoy) - (SELECT g FROM gracia) THEN 'VENCIDA'
            ELSE 'POR_REGISTRAR' END, count(*)
        FROM actividades a WHERE a.id IN (SELECT id FROM fic_actividad) GROUP BY 3
    UNION ALL SELECT 35, 'seguimiento', 'sesiones ejecutadas registradas fuera de plazo', count(*)
        FROM actividades a WHERE a.id IN (SELECT id FROM fic_actividad) AND a.estado = 'EJECUTADA'
          AND (a.fecha_registro_ejecucion AT TIME ZONE 'America/Guayaquil')::date > a.fecha + (SELECT g FROM gracia)
    UNION ALL SELECT 36, 'reportes', 'clubes con sesiones ejecutadas y asistencia', count(DISTINCT a.club_id)
        FROM actividades a JOIN asistencias s ON s.actividad_id = a.id WHERE a.id IN (SELECT id FROM fic_actividad)
)
SELECT 'PANTALLA', pantalla, detalle, filas FROM pantallas ORDER BY o, detalle;

SELECT 'ARCHIVO', x.tabla, x.id, x.ruta, x.hash
FROM (
    SELECT 'autorizaciones_estudiante' AS tabla, a.id, a.documento_ruta AS ruta, a.documento_hash AS hash
    FROM autorizaciones_estudiante a
    WHERE a.estudiante_id IN (SELECT id FROM fic_estudiante) AND a.documento_ruta IS NOT NULL
    UNION ALL
    SELECT 'evidencias', ev.id, ev.archivo_ruta, ev.archivo_hash
    FROM evidencias ev
    WHERE ev.id IN (SELECT id FROM fic_evidencia) AND ev.archivo_ruta IS NOT NULL AND ev.archivo_eliminado_en IS NULL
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

SELECT 'REFERENCIA_REAL', tabla, id, columna, valor FROM fic_referencia_real ORDER BY tabla, id;

SELECT 'RESUMEN', 'filas reales que apuntan a datos ficticios', count(*) FROM fic_referencia_real;

SELECT 'RESUMEN', 'auditoria de cuentas reales que menciona ids ficticios', count(*)
FROM auditoria a
WHERE a.id NOT IN (SELECT id FROM fic_auditoria)
  AND EXISTS (SELECT 1 FROM fic_entidad fe WHERE fe.entidad = a.entidad AND fe.id = a.entidad_id);

SELECT 'RESUMEN', 'cuentas ficticias con contraseña', count(*)
FROM usuarios WHERE id IN (SELECT id FROM fic_usuario) AND password_hash <> 'sin-clave-asignada';

SELECT 'RESUMEN', 'cuentas ficticias con rol ADMIN', count(*)
FROM usuarios u JOIN roles r ON r.id = u.rol_id WHERE u.id IN (SELECT id FROM fic_usuario) AND r.codigo = 'ADMIN';

SELECT 'RESUMEN', 'disparadores desactivados', count(*)
FROM pg_trigger t JOIN pg_class c ON c.oid = t.tgrelid JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'public' AND t.tgenabled <> 'O';

ROLLBACK;
