\set ON_ERROR_STOP on
\if :{?clave}
\else
DO $$ BEGIN RAISE EXCEPTION 'Falta la variable clave: psql -v clave=... -v rol=DOCENTE -f generar_credenciales.sql'; END $$;
\endif
\if :{?rol}
\else
DO $$ BEGIN RAISE EXCEPTION 'Falta la variable rol: DOCENTE, RESP_INSTITUCIONAL, COORDINADOR, CONSULTA o ADMIN'; END $$;
\endif
\if :{?filas}
\else
\set filas ''
\endif
\if :{?avances}
\else
\set avances 80
\endif
\if :{?aprobaciones}
\else
\set aprobaciones 4
\endif

COPY (
WITH parametros AS (
    SELECT :'rol'::text AS rol,
           :'clave'::text AS clave,
           :'avances'::integer AS avances,
           :'aprobaciones'::integer AS aprobaciones,
           (SELECT id FROM periodos_academicos WHERE activo) AS periodo_id
),
cuentas AS (
    SELECT row_number() OVER (ORDER BY length(u.username), u.username) - 1 AS orden,
           u.username,
           u.institucion_id,
           CASE WHEN r.codigo = 'RESP_INSTITUCIONAL'
                THEN (substr(u.username, 10)::integer + 1) % 2 END AS turno_resp
    FROM usuarios u
    JOIN roles r ON r.id = u.rol_id
    CROSS JOIN parametros p
    WHERE u.activo
      AND r.codigo = p.rol
      AND (u.username LIKE 'carga%' OR (p.rol = 'ADMIN' AND u.username = 'admin'))
),
total AS (
    SELECT count(*) AS cuentas,
           coalesce(nullif(:'filas', '')::integer,
                    CASE (SELECT rol FROM parametros)
                        WHEN 'DOCENTE' THEN 28
                        WHEN 'RESP_INSTITUCIONAL' THEN 14
                        WHEN 'COORDINADOR' THEN 4
                        ELSE 2
                    END) AS filas
    FROM cuentas
),
filas AS (
    SELECT f AS fila,
           c.username,
           c.institucion_id,
           c.turno_resp,
           f / t.cuentas AS copia,
           (t.filas + t.cuentas - 1) / t.cuentas AS copias
    FROM total t
    CROSS JOIN generate_series(0, t.filas - 1) f
    JOIN cuentas c ON c.orden = f % t.cuentas
),
primera_institucion AS (
    SELECT min(id) AS id FROM instituciones WHERE codigo_amie LIKE '09H999%'
),
club_de_fila AS (
    SELECT fi.fila,
           coalesce(cd.id, ci.id) AS club_id,
           coalesce(fi.institucion_id, pi.id) AS institucion_id
    FROM filas fi
    CROSS JOIN primera_institucion pi
    CROSS JOIN parametros p
    LEFT JOIN usuarios u ON u.username = fi.username
    LEFT JOIN docentes d ON d.usuario_id = u.id
    LEFT JOIN LATERAL (
        SELECT c.id FROM clubes c
        WHERE c.docente_id = d.id AND c.estado = 'ACTIVO' AND c.periodo_id = p.periodo_id
        ORDER BY c.id LIMIT 1
    ) cd ON true
    LEFT JOIN LATERAL (
        SELECT c.id FROM clubes c
        WHERE c.institucion_id = coalesce(fi.institucion_id, pi.id) AND c.estado = 'ACTIVO' AND c.periodo_id = p.periodo_id
        ORDER BY c.id LIMIT 1
    ) ci ON true
),
ejecutadas AS (
    SELECT a.club_id, a.id, row_number() OVER (PARTITION BY a.club_id ORDER BY a.fecha DESC, a.id DESC) AS reciente
    FROM actividades a
    WHERE a.estado = 'EJECUTADA'
      AND a.club_id IN (SELECT club_id FROM club_de_fila)
),
pares AS (
    SELECT i.club_id,
           i.estudiante_id,
           d::date AS fecha,
           row_number() OVER (PARTITION BY i.club_id ORDER BY md5(i.estudiante_id::text || d::date::text)) AS orden
    FROM inscripciones i
    CROSS JOIN parametros p
    CROSS JOIN generate_series(fn_hoy_guayaquil() - 90, fn_hoy_guayaquil() - 1, INTERVAL '1 day') d
    WHERE p.rol = 'DOCENTE'
      AND i.estado = 'ACTIVA'
      AND i.club_id IN (SELECT club_id FROM club_de_fila)
      AND i.fecha_ingreso <= d::date
      AND NOT EXISTS (
          SELECT 1 FROM avances av
          WHERE av.club_id = i.club_id
            AND av.estudiante_id = i.estudiante_id
            AND av.fecha = d::date
            AND av.alcance = 'ESTUDIANTE'
            AND av.estado = 'ACTIVO'
      )
),
solicitudes AS (
    SELECT s.id,
           s.institucion_id,
           row_number() OVER (PARTITION BY s.institucion_id ORDER BY s.id) - 1 AS orden
    FROM solicitudes_inscripcion s
    CROSS JOIN parametros p
    WHERE p.rol = 'RESP_INSTITUCIONAL'
      AND s.estado = 'EN_REVISION'
      AND s.club_id IN (SELECT c.id FROM clubes c WHERE c.periodo_id = p.periodo_id)
)
SELECT fi.username AS usuario,
       p.clave,
       p.periodo_id AS "periodoId",
       cf.institucion_id AS "institucionId",
       cf.club_id AS "clubId",
       (SELECT e.id FROM ejecutadas e WHERE e.club_id = cf.club_id AND e.reciente = 1) AS "actividadId",
       (SELECT min(pr.id) FROM proyectos pr WHERE pr.club_id = cf.club_id AND pr.estado = 'EN_DESARROLLO') AS "proyectoId",
       (SELECT min(cc.id) FROM catalogo_contenidos cc WHERE cc.tipo = 'COMPETENCIA' AND cc.activo) AS "competenciaId",
       CASE WHEN p.rol = 'DOCENTE' THEN (
           SELECT string_agg(e.id::text, '|' ORDER BY e.reciente)
           FROM ejecutadas e
           WHERE e.club_id = cf.club_id AND e.reciente <= 10
       ) END AS actividades,
       (
           SELECT string_agg(x.estudiante_id || ':' || x.fecha, '|' ORDER BY x.orden)
           FROM (
               SELECT pa.estudiante_id, pa.fecha, pa.orden
               FROM pares pa
               WHERE pa.club_id = cf.club_id
                 AND pa.orden % fi.copias = fi.copia
               ORDER BY pa.orden
               LIMIT p.avances
           ) x
       ) AS avances,
       (
           SELECT string_agg(x.id::text, '|' ORDER BY x.orden)
           FROM (
               SELECT so.id, so.orden
               FROM solicitudes so
               WHERE so.institucion_id = fi.institucion_id
                 AND so.orden % (2 * fi.copias) = fi.turno_resp + 2 * fi.copia
               ORDER BY so.orden
               LIMIT p.aprobaciones
           ) x
       ) AS solicitudes
FROM filas fi
JOIN club_de_fila cf ON cf.fila = fi.fila
CROSS JOIN parametros p
ORDER BY fi.fila
) TO STDOUT WITH (FORMAT csv, HEADER true);
