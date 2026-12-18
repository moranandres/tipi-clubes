\set ON_ERROR_STOP on

CREATE TEMP TABLE sus_inst AS
SELECT i.id AS institucion_id, substr(i.codigo_amie, 7)::integer AS n, i.responsable_id
FROM instituciones i
WHERE i.codigo_amie LIKE '09H998%';

CREATE TEMP TABLE sus_est AS
SELECT e.id AS estudiante_id, e.institucion_id, e.apellidos, si.n
FROM estudiantes e
JOIN sus_inst si ON si.institucion_id = e.institucion_id;

WITH comprobaciones AS (
    SELECT 1 AS orden,
           'Diez instituciones de práctica con AMIE 09H998xx y responsable asignado' AS comprobacion,
           (SELECT count(*) = 10 AND count(responsable_id) = 10 FROM sus_inst) AS cumple
    UNION ALL
    SELECT 2, 'Un responsable y un docente con cuenta por institución, y una cuenta de coordinación',
           (SELECT count(*) FILTER (WHERE r.codigo = 'RESP_INSTITUCIONAL') = 10
                   AND count(*) FILTER (WHERE r.codigo = 'DOCENTE') = 10
                   AND count(*) FILTER (WHERE r.codigo = 'COORDINADOR') = 1
            FROM usuarios u JOIN roles r ON r.id = u.rol_id
            WHERE u.username LIKE '%.sus%' AND u.activo)
          AND (SELECT count(*) = 10 FROM docentes d JOIN usuarios u ON u.id = d.usuario_id WHERE u.username LIKE 'doc.sus%')
    UNION ALL
    SELECT 3, 'Las cuentas de práctica tienen una contraseña asignada por el script de credenciales',
           (SELECT bool_and(u.password_hash <> 'sin-clave-asignada') FROM usuarios u WHERE u.username LIKE '%.sus%')
    UNION ALL
    SELECT 4, 'Tarea R1: los responsables entran con contraseña temporal; docentes y coordinación no',
           (SELECT bool_and(u.debe_cambiar_password = (r.codigo = 'RESP_INSTITUCIONAL'))
            FROM usuarios u JOIN roles r ON r.id = u.rol_id WHERE u.username LIKE '%.sus%')
    UNION ALL
    SELECT 5, 'Un período académico activo que contiene la fecha de hoy',
           (SELECT count(*) = 1 FROM periodos_academicos
            WHERE activo AND fn_hoy_guayaquil() BETWEEN fecha_inicio AND fecha_fin)
    UNION ALL
    SELECT 6, 'Tarea R2: ningún estudiante de práctica se llama como la estudiante que registra el participante',
           (SELECT count(*) = 0 FROM sus_est WHERE apellidos = 'Granda Suárez')
    UNION ALL
    SELECT 7, 'Tarea R3: una solicitud pendiente por institución, registrada por el docente',
           (SELECT count(*) = 10 AND count(DISTINCT s.institucion_id) = 10
            FROM solicitudes_inscripcion s
            JOIN usuarios u ON u.id = s.solicitado_por
            JOIN sus_inst si ON si.institucion_id = s.institucion_id
            WHERE s.estado = 'PENDIENTE' AND u.username LIKE 'doc.sus%')
    UNION ALL
    SELECT 8, 'Tarea R4: un curso planificado sin horarios ni participantes por institución',
           (SELECT count(*) = 10 FROM cursos c JOIN sus_inst si ON si.institucion_id = c.institucion_id
            WHERE c.estado = 'PLANIFICADO'
              AND NOT EXISTS (SELECT 1 FROM horarios h WHERE h.curso_id = c.id)
              AND NOT EXISTS (SELECT 1 FROM inscripciones_curso ic WHERE ic.curso_id = c.id))
    UNION ALL
    SELECT 9, 'Tarea R5: en cada institución, Valeria Sofía aprobó el curso finalizado y aún no tiene certificado',
           (SELECT count(*) = 10 FROM inscripciones_curso ic
            JOIN cursos c ON c.id = ic.curso_id AND c.estado = 'FINALIZADO'
            JOIN sus_est se ON se.estudiante_id = ic.estudiante_id AND se.apellidos = 'Quiñónez Vera'
            WHERE ic.estado = 'FINALIZADA' AND ic.resultado = 'APROBADO'
              AND NOT EXISTS (SELECT 1 FROM certificados ce WHERE ce.inscripcion_curso_id = ic.id AND ce.estado = 'EMITIDO'))
    UNION ALL
    SELECT 10, 'Tarea R6: el club de robótica tiene asistencia registrada en el último mes completo',
           (SELECT count(DISTINCT a.club_id) = 10 FROM asistencias a
            JOIN clubes c ON c.id = a.club_id AND c.nombre LIKE 'Club de robótica Práctica%'
            JOIN actividades ac ON ac.id = a.actividad_id
            WHERE ac.fecha >= date_trunc('month', fn_hoy_guayaquil() - INTERVAL '1 month')::date
              AND ac.fecha < date_trunc('month', fn_hoy_guayaquil())::date)
    UNION ALL
    SELECT 11, 'Tarea D2: en cada institución, Isabela María tiene autorización de participación y no está en ningún club',
           (SELECT count(*) = 10 FROM sus_est se
            WHERE se.apellidos = 'Murillo Pincay'
              AND EXISTS (SELECT 1 FROM autorizaciones_estudiante a WHERE a.estudiante_id = se.estudiante_id
                          AND a.tipo = 'PARTICIPACION' AND a.estado = 'OTORGADA')
              AND NOT EXISTS (SELECT 1 FROM inscripciones i WHERE i.estudiante_id = se.estudiante_id AND i.estado = 'ACTIVA')
              AND NOT EXISTS (SELECT 1 FROM solicitudes_inscripcion s WHERE s.estudiante_id = se.estudiante_id
                              AND s.estado IN ('PENDIENTE', 'EN_REVISION')))
    UNION ALL
    SELECT 12, 'Tarea D3: el club de robótica no tiene sesión registrada para hoy',
           (SELECT count(*) = 0 FROM actividades ac
            JOIN clubes c ON c.id = ac.club_id AND c.nombre LIKE 'Club de robótica Práctica%'
            WHERE ac.fecha = fn_hoy_guayaquil())
    UNION ALL
    SELECT 13, 'Tarea D4: la sesión más reciente del club de robótica está ejecutada y sin evidencias, y Valeria Sofía y Mateo Andrés tienen autorización de imagen',
           (SELECT count(*) = 10 FROM actividades ac
            JOIN clubes c ON c.id = ac.club_id AND c.nombre LIKE 'Club de robótica Práctica%'
            WHERE ac.estado = 'EJECUTADA'
              AND ac.fecha = (SELECT max(a2.fecha) FROM actividades a2 WHERE a2.club_id = ac.club_id AND a2.fecha < fn_hoy_guayaquil())
              AND NOT EXISTS (SELECT 1 FROM evidencias ev WHERE ev.actividad_id = ac.id))
          AND (SELECT count(*) = 20 FROM autorizaciones_estudiante a
               JOIN sus_est se ON se.estudiante_id = a.estudiante_id AND se.apellidos IN ('Quiñónez Vera', 'Villacrés Mora')
               WHERE a.tipo = 'USO_IMAGEN' AND a.estado = 'OTORGADA')
    UNION ALL
    SELECT 14, 'Tarea D5: Camila Fernanda no tiene avances registrados',
           (SELECT count(*) = 0 FROM avances av
            JOIN sus_est se ON se.estudiante_id = av.estudiante_id AND se.apellidos = 'Mendoza Peralta')
    UNION ALL
    SELECT 15, 'Tarea D6: el club de robótica tiene exactamente dos sesiones atrasadas',
           (SELECT bool_and(t.atrasadas = 2) AND count(*) = 10 FROM (
                SELECT c.id, count(ac.id) FILTER (WHERE ac.estado = 'PLANIFICADA' AND ac.fecha < fn_hoy_guayaquil() - 2) AS atrasadas
                FROM clubes c
                JOIN sus_inst si ON si.institucion_id = c.institucion_id
                LEFT JOIN actividades ac ON ac.club_id = c.id
                WHERE c.nombre LIKE 'Club de robótica Práctica%'
                GROUP BY c.id) t)
    UNION ALL
    SELECT 16, 'Tareas C3 y C4: solo el club de programación de la institución 04 tiene menos del 60 % de sesiones ejecutadas',
           (SELECT array_agg(t.nombre::text ORDER BY t.nombre) = ARRAY['Club de programación Práctica 04']::text[] FROM (
                SELECT c.nombre,
                       count(*) FILTER (WHERE ac.estado = 'EJECUTADA')::numeric / nullif(count(*), 0) AS cumplimiento
                FROM clubes c
                JOIN sus_inst si ON si.institucion_id = c.institucion_id
                JOIN actividades ac ON ac.club_id = c.id AND ac.fecha < fn_hoy_guayaquil() - 2
                GROUP BY c.nombre) t
            WHERE t.cumplimiento < 0.6)
    UNION ALL
    SELECT 17, 'Tarea C6: existe un certificado emitido con su PDF en la institución 01',
           (SELECT count(*) >= 1 FROM certificados ce
            JOIN sus_inst si ON si.institucion_id = ce.institucion_id AND si.n = 1
            WHERE ce.estado = 'EMITIDO' AND ce.archivo_hash IS NOT NULL)
    UNION ALL
    SELECT 18, 'Las fotografías solo podrían mostrar estudiantes con autorización de imagen',
           (SELECT count(*) = 0 FROM evidencia_estudiantes ee
            JOIN sus_est se ON se.estudiante_id = ee.estudiante_id
            WHERE NOT EXISTS (SELECT 1 FROM autorizaciones_estudiante a WHERE a.estudiante_id = ee.estudiante_id
                              AND a.tipo = 'USO_IMAGEN' AND a.estado = 'OTORGADA'))
)
SELECT orden, comprobacion, CASE WHEN cumple THEN 'CUMPLE' ELSE 'NO CUMPLE' END AS resultado
FROM comprobaciones
ORDER BY orden;

SELECT si.n AS institucion,
       (SELECT round(100.0 * count(*) FILTER (WHERE a.estado IN ('PRESENTE', 'ATRASADO'))
                   / nullif(count(*) FILTER (WHERE a.estado IN ('PRESENTE', 'ATRASADO', 'AUSENTE')), 0), 1)
        FROM asistencias a
        JOIN clubes c ON c.id = a.club_id AND c.institucion_id = si.institucion_id AND c.nombre LIKE 'Club de robótica Práctica%'
        JOIN actividades ac ON ac.id = a.actividad_id
        WHERE ac.fecha >= date_trunc('month', fn_hoy_guayaquil() - INTERVAL '1 month')::date
          AND ac.fecha < date_trunc('month', fn_hoy_guayaquil())::date) AS r6_asistencia_efectiva_mes_pasado,
       (SELECT count(*) FROM actividades ac
        JOIN clubes c ON c.id = ac.club_id AND c.institucion_id = si.institucion_id AND c.nombre LIKE 'Club de robótica Práctica%'
        WHERE ac.estado = 'PLANIFICADA' AND ac.fecha < fn_hoy_guayaquil() - 2) AS d6_sesiones_vencidas,
       (SELECT to_char(max(ac.fecha), 'DD/MM/YYYY') FROM actividades ac
        JOIN clubes c ON c.id = ac.club_id AND c.institucion_id = si.institucion_id AND c.nombre LIKE 'Club de robótica Práctica%'
        WHERE ac.estado = 'EJECUTADA' AND ac.fecha < fn_hoy_guayaquil()) AS d4_fecha_sesion_reciente
FROM sus_inst si
ORDER BY si.n;

SELECT (SELECT count(*) FROM instituciones WHERE estado_adhesion = 'ADHERIDA') AS c2_instituciones_adheridas,
       (SELECT count(*) FROM clubes WHERE estado = 'ACTIVO') AS c2_clubes_activos,
       (SELECT string_agg(t.nombre, ', ') FROM (
            SELECT c.nombre FROM clubes c JOIN sus_inst si ON si.institucion_id = c.institucion_id AND si.n = 4
            JOIN actividades ac ON ac.club_id = c.id AND ac.fecha < fn_hoy_guayaquil() - 2
            GROUP BY c.nombre
            HAVING count(*) FILTER (WHERE ac.estado = 'EJECUTADA')::numeric / count(*) < 0.6) t) AS c3_club_critico,
       (SELECT count(*) FROM actividades ac JOIN clubes c ON c.id = ac.club_id
        WHERE c.nombre = 'Club de programación Práctica 04' AND ac.estado = 'PLANIFICADA' AND ac.fecha < fn_hoy_guayaquil() - 2) AS c4_sesiones_vencidas,
       (SELECT to_char(max(ac.fecha), 'DD/MM/YYYY') FROM actividades ac JOIN clubes c ON c.id = ac.club_id
        WHERE c.nombre = 'Club de programación Práctica 04' AND ac.estado = 'EJECUTADA') AS c4_ultima_sesion_ejecutada,
       (SELECT ce.codigo_verificacion FROM certificados ce JOIN sus_inst si ON si.institucion_id = ce.institucion_id AND si.n = 1
        WHERE ce.estado = 'EMITIDO' ORDER BY ce.id LIMIT 1) AS c6_codigo_certificado;
