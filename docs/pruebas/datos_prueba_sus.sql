\set ON_ERROR_STOP on
\if :{?base_confirmada}
\else
\echo 'Falta la variable base_confirmada. Ejecute: psql -v base_confirmada=<nombre de la base de ensayo> -f <script>'
\set base_confirmada ''
\endif

BEGIN;

SELECT set_config('tipi.base_confirmada', :'base_confirmada', true);

DO $$
BEGIN
    IF current_setting('tipi.base_confirmada') <> current_database() THEN
        RAISE EXCEPTION 'La base confirmada «%» no es la base conectada «%»; repita con psql -v base_confirmada=<nombre de la base de ensayo>', current_setting('tipi.base_confirmada'), current_database();
    END IF;
    IF current_database() IN ('tipi_clubes', 'tipi_clubes_test') THEN
        RAISE EXCEPTION 'Este script no se ejecuta sobre la base «%»; cree una base de ensayo aparte', current_database();
    END IF;
END $$;

SELECT set_config('tipi.motivo_cambio_estado', 'Datos sintéticos de la prueba de usabilidad SUS', true);

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM usuarios WHERE username = 'admin') THEN
        RAISE EXCEPTION 'Falta el usuario admin del primer arranque; arranque el backend sobre la base vacía antes de cargar los datos de práctica';
    END IF;
    IF EXISTS (SELECT 1 FROM usuarios WHERE username LIKE '%.sus%')
        OR EXISTS (SELECT 1 FROM instituciones WHERE codigo_amie LIKE '09H998%') THEN
        RAISE EXCEPTION 'Los datos de práctica ya están cargados (usuarios *.sus* o AMIE 09H998xx); vuelva a crear la base antes de ejecutar el script otra vez';
    END IF;
    IF EXISTS (SELECT 1 FROM periodos_academicos WHERE activo) THEN
        RAISE EXCEPTION 'Ya existe un período académico activo; los datos de práctica solo se cargan en una base exclusiva para la prueba';
    END IF;
    IF EXISTS (SELECT 1 FROM estudiantes) OR EXISTS (SELECT 1 FROM clubes) THEN
        RAISE EXCEPTION 'La base ya tiene estudiantes o clubes; los datos de práctica solo se cargan en una base vacía recién migrada';
    END IF;
END $$;

CREATE FUNCTION pg_temp.cedula_sus(n integer) RETURNS text
LANGUAGE sql IMMUTABLE
AS $$
SELECT x.base || ((10 - sum(CASE WHEN y.producto > 9 THEN y.producto - 9 ELSE y.producto END) % 10) % 10)::text
FROM (SELECT '30' || (n % 6)::text || lpad((n % 1000000)::text, 6, '0') AS base) x
CROSS JOIN LATERAL (
    SELECT substr(x.base, i, 1)::integer * CASE WHEN i % 2 = 1 THEN 2 ELSE 1 END AS producto
    FROM generate_series(1, 9) i
) y
GROUP BY x.base
$$;

CREATE TEMP TABLE sus_parametros ON COMMIT DROP AS
SELECT h.hoy,
       h.ultima_a,
       (SELECT max(d)::date FROM generate_series(h.hoy - 9, h.hoy - 2, INTERVAL '1 day') d
        WHERE extract(isodow FROM d) <= 5 AND extract(isodow FROM d) <> extract(isodow FROM h.ultima_a)) AS ultima_b,
       10 AS instituciones,
       ARRAY['Valeria', 'Mateo', 'Camila', 'Joaquín', 'Daniela', 'Thiago', 'Renata', 'Emilio', 'Antonella', 'Santiago',
             'Isabela', 'Martín', 'Paula', 'Gael', 'Doménica', 'Benjamín', 'Ariana', 'Sebastián', 'Fernanda', 'Nicolás',
             'Julieta', 'Matías', 'Abril', 'Lucas']::text[] AS nombres,
       ARRAY['Quiñónez', 'Villacrés', 'Mendoza', 'Alvarado', 'Cedeño', 'Zambrano', 'Bajaña', 'Mora', 'Peralta', 'Cevallos',
             'Murillo', 'Chóez', 'Tomalá', 'Reyes', 'Vera', 'Franco', 'Salazar', 'Pincay', 'Yagual', 'Carriel',
             'Holguín', 'Plúas', 'Moncayo', 'Burgos']::text[] AS apellidos,
       ARRAY['Valeria Sofía', 'Mateo Andrés', 'Camila Fernanda', 'Joaquín Esteban', 'Daniela Abigail', 'Thiago Alejandro',
             'Renata Belén', 'Emilio José', 'Antonella Paz', 'Santiago David', 'Isabela María', 'Martín Eduardo',
             'Paula Andrea', 'Gael Sebastián', 'Doménica Lucía', 'Benjamín Tomás', 'Ariana Nicole', 'Sebastián Ignacio',
             'Fernanda Julieta', 'Nicolás Adrián']::text[] AS est_nombres,
       ARRAY['Quiñónez Vera', 'Villacrés Mora', 'Mendoza Peralta', 'Alvarado Cevallos', 'Cedeño Murillo', 'Zambrano Chóez',
             'Bajaña Tomalá', 'Mora Reyes', 'Peralta Franco', 'Cevallos Salazar', 'Murillo Pincay', 'Chóez Yagual',
             'Tomalá Carriel', 'Reyes Holguín', 'Vera Plúas', 'Franco Moncayo', 'Salazar Burgos', 'Pincay Quiñónez',
             'Yagual Villacrés', 'Carriel Mendoza']::text[] AS est_apellidos,
       ARRAY['Marisol', 'Jorge Luis', 'Patricia', 'Wilson', 'Gladys', 'Fabián', 'Mónica', 'Héctor', 'Rosa Elena', 'Kléber',
             'Lorena', 'Byron', 'Jessica', 'Washington', 'Narcisa', 'Freddy', 'Verónica', 'Segundo', 'Mariuxi',
             'Ángel']::text[] AS rep_nombres,
       ARRAY['Bravo', 'León', 'Gómez', 'Ríos', 'Paredes', 'Castro', 'Ortiz', 'Navarrete', 'Suárez', 'Rivas']::text[] AS rep_apellidos
FROM (
    SELECT fn_hoy_guayaquil() AS hoy,
           (SELECT max(d)::date FROM generate_series(fn_hoy_guayaquil() - 7, fn_hoy_guayaquil() - 1, INTERVAL '1 day') d
            WHERE extract(isodow FROM d) <= 5) AS ultima_a
) h;

INSERT INTO periodos_academicos (nombre, fecha_inicio, fecha_fin, activo)
SELECT 'Período de práctica SUS', p.hoy - 120, p.hoy + 150, true
FROM sus_parametros p;

INSERT INTO instituciones (codigo_amie, nombre, zona, circuito, provincia, canton, direccion, telefono, correo_contacto,
                           autoridad_nombre, autoridad_cargo, estado_adhesion, fecha_adhesion)
SELECT '09H998' || lpad(i::text, 2, '0'),
       'Unidad Educativa Fiscal de Práctica ' || lpad(i::text, 2, '0'),
       'Zona 8',
       'Circuito de práctica ' || i,
       'Guayas',
       'Guayaquil',
       'Avenida de práctica ' || i || ' y calle ficticia',
       '04270' || lpad(i::text, 4, '0'),
       'practica' || i || '@practica.tipi.test',
       p.nombres[1 + (i * 5) % 24] || ' ' || p.apellidos[1 + (i * 7) % 24],
       'Rector(a)',
       'ADHERIDA',
       p.hoy - 130
FROM sus_parametros p
CROSS JOIN generate_series(1, p.instituciones) i;

INSERT INTO usuarios (username, email, password_hash, nombres, apellidos, rol_id, institucion_id, debe_cambiar_password)
SELECT u.username,
       u.username || '@practica.tipi.test',
       'sin-clave-asignada',
       u.nombres,
       u.apellidos,
       r.id,
       inst.id,
       true
FROM (
    SELECT 'resp.sus' || lpad(i::text, 2, '0') AS username, 'RESP_INSTITUCIONAL' AS rol, i AS inst_n,
           'Responsable' AS nombres, 'Práctica ' || lpad(i::text, 2, '0') AS apellidos
    FROM sus_parametros p CROSS JOIN generate_series(1, p.instituciones) i
    UNION ALL
    SELECT 'doc.sus' || lpad(i::text, 2, '0'), 'DOCENTE', i,
           'Docente', 'Práctica ' || lpad(i::text, 2, '0')
    FROM sus_parametros p CROSS JOIN generate_series(1, p.instituciones) i
    UNION ALL
    SELECT 'coord.sus', 'COORDINADOR', NULL, 'Coordinación', 'Práctica'
) u
JOIN roles r ON r.codigo = u.rol
LEFT JOIN instituciones inst ON inst.codigo_amie = '09H998' || lpad(u.inst_n::text, 2, '0');

UPDATE instituciones inst
SET responsable_id = u.id
FROM usuarios u
WHERE inst.codigo_amie LIKE '09H998%'
  AND u.username = 'resp.sus' || substr(inst.codigo_amie, 7);

INSERT INTO docentes (institucion_id, usuario_id, nombres, apellidos, correo, telefono)
SELECT u.institucion_id, u.id, u.nombres, u.apellidos, u.email, '09' || lpad((71000000 + substr(u.username, 8)::integer)::text, 8, '0')
FROM usuarios u
WHERE u.username LIKE 'doc.sus%';

INSERT INTO docentes (institucion_id, usuario_id, nombres, apellidos, correo, telefono)
SELECT inst.id,
       NULL,
       p.nombres[1 + (i * 11 + 4) % 24],
       p.apellidos[1 + (i * 5 + 9) % 24] || ' ' || p.apellidos[1 + (i * 13 + 2) % 24],
       'docente.programacion' || i || '@practica.tipi.test',
       '09' || lpad((72000000 + i)::text, 8, '0')
FROM sus_parametros p
CROSS JOIN generate_series(1, p.instituciones) i
JOIN instituciones inst ON inst.codigo_amie = '09H998' || lpad(i::text, 2, '0');

CREATE TEMP TABLE sus_institucion ON COMMIT DROP AS
SELECT substr(inst.codigo_amie, 7)::integer AS n,
       inst.id AS institucion_id,
       inst.responsable_id AS resp_usuario_id,
       da.id AS docente_a_id,
       da.usuario_id AS docente_a_usuario_id,
       db.id AS docente_b_id
FROM instituciones inst
JOIN docentes da ON da.institucion_id = inst.id AND da.usuario_id IS NOT NULL
JOIN docentes db ON db.institucion_id = inst.id AND db.usuario_id IS NULL
WHERE inst.codigo_amie LIKE '09H998%';

INSERT INTO clubes (institucion_id, periodo_id, docente_id, nombre, objetivo, fecha_creacion, dia_semana, hora_inicio,
                    hora_fin, lugar, cupo_maximo, estado)
SELECT si.institucion_id,
       pe.id,
       CASE c.letra WHEN 'A' THEN si.docente_a_id ELSE si.docente_b_id END,
       c.nombre || ' Práctica ' || lpad(si.n::text, 2, '0'),
       c.objetivo,
       p.hoy - 110,
       extract(isodow FROM CASE c.letra WHEN 'A' THEN p.ultima_a ELSE p.ultima_b END)::integer,
       TIME '14:00',
       TIME '15:30',
       c.lugar,
       25,
       'ACTIVO'
FROM sus_institucion si
CROSS JOIN sus_parametros p
CROSS JOIN (SELECT id FROM periodos_academicos WHERE nombre = 'Período de práctica SUS') pe
CROSS JOIN (VALUES
    ('A', 'Club de robótica', 'Desarrollar el pensamiento computacional con retos de robótica educativa', 'Laboratorio de computación'),
    ('B', 'Club de programación', 'Programar juegos y animaciones por bloques para resolver problemas cotidianos', 'Sala de audiovisuales')
) c(letra, nombre, objetivo, lugar);

CREATE TEMP TABLE sus_club ON COMMIT DROP AS
SELECT c.id AS club_id,
       c.periodo_id,
       CASE WHEN c.nombre LIKE 'Club de robótica%' THEN 'A' ELSE 'B' END AS letra,
       si.*
FROM clubes c
JOIN sus_institucion si ON si.institucion_id = c.institucion_id;

INSERT INTO estudiantes (nombres, apellidos, institucion_id, curso)
SELECT p.est_nombres[k],
       p.est_apellidos[k],
       si.institucion_id,
       (ARRAY['EGB_5', 'EGB_6', 'EGB_7', 'EGB_8', 'EGB_9', 'EGB_10', 'BGU_1', 'BGU_2'])[1 + k % 8]
FROM sus_institucion si
CROSS JOIN sus_parametros p
CROSS JOIN generate_series(1, 20) k
ORDER BY si.n, k;

CREATE TEMP TABLE sus_estudiante ON COMMIT DROP AS
SELECT e.id AS estudiante_id,
       si.n,
       si.institucion_id,
       row_number() OVER (PARTITION BY si.n ORDER BY e.id)::integer AS k
FROM estudiantes e
JOIN sus_institucion si ON si.institucion_id = e.institucion_id;

INSERT INTO autorizaciones_estudiante (estudiante_id, tipo, estado, fecha_registro, documento_ruta, observacion,
                                       registrado_por, documento_nombre, documento_tipo, documento_tamano,
                                       documento_hash, documento_subido_en, documento_subido_por,
                                       representante_nombres, representante_apellidos, representante_cedula,
                                       representante_parentesco, representante_telefono, representante_correo)
SELECT se.estudiante_id,
       t.tipo,
       CASE WHEN t.tipo = 'USO_IMAGEN' AND se.k BETWEEN 8 AND 10 THEN 'NO_OTORGADA' ELSE 'OTORGADA' END,
       p.hoy - 105,
       CASE WHEN t.tipo = 'USO_IMAGEN' AND se.k BETWEEN 8 AND 10 THEN NULL
            ELSE 'autorizaciones/practica/' || se.estudiante_id || '/' || lower(t.tipo) || '.pdf' END,
       CASE WHEN t.tipo = 'USO_IMAGEN' AND se.k BETWEEN 8 AND 10 THEN 'El representante no autoriza el uso de la imagen'
            ELSE 'Autorización firmada por el representante' END,
       si.resp_usuario_id,
       CASE WHEN t.tipo = 'USO_IMAGEN' AND se.k BETWEEN 8 AND 10 THEN NULL ELSE lower(t.tipo) || '_practica.pdf' END,
       CASE WHEN t.tipo = 'USO_IMAGEN' AND se.k BETWEEN 8 AND 10 THEN NULL ELSE 'application/pdf' END,
       CASE WHEN t.tipo = 'USO_IMAGEN' AND se.k BETWEEN 8 AND 10 THEN NULL ELSE 90000 + se.estudiante_id END,
       CASE WHEN t.tipo = 'USO_IMAGEN' AND se.k BETWEEN 8 AND 10 THEN NULL
            ELSE md5(se.estudiante_id || t.tipo) || md5(t.tipo || se.estudiante_id) END,
       CASE WHEN t.tipo = 'USO_IMAGEN' AND se.k BETWEEN 8 AND 10 THEN NULL
            ELSE ((p.hoy - 105) + TIME '10:00') AT TIME ZONE 'America/Guayaquil' END,
       CASE WHEN t.tipo = 'USO_IMAGEN' AND se.k BETWEEN 8 AND 10 THEN NULL ELSE si.resp_usuario_id END,
       p.rep_nombres[se.k],
       split_part(p.est_apellidos[se.k], ' ', 1) || ' ' || p.rep_apellidos[1 + se.k % 10],
       pg_temp.cedula_sus(se.n * 100 + se.k),
       CASE WHEN se.k = 6 THEN 'ABUELO' WHEN se.k = 9 THEN 'TUTOR_LEGAL' WHEN se.k % 2 = 1 THEN 'MADRE' ELSE 'PADRE' END,
       '09' || lpad((81000000 + se.n * 100 + se.k)::text, 8, '0'),
       'representante' || se.n || '.' || se.k || '@practica.tipi.test'
FROM sus_estudiante se
JOIN sus_institucion si ON si.n = se.n
CROSS JOIN sus_parametros p
CROSS JOIN (VALUES ('PARTICIPACION'), ('USO_IMAGEN')) t(tipo)
WHERE t.tipo = 'PARTICIPACION' OR se.k NOT IN (11, 12);

INSERT INTO inscripciones (estudiante_id, club_id, institucion_id, periodo_id, fecha_ingreso, estado)
SELECT se.estudiante_id, sc.club_id, sc.institucion_id, sc.periodo_id, p.hoy - 100, 'ACTIVA'
FROM sus_estudiante se
JOIN sus_club sc ON sc.n = se.n
CROSS JOIN sus_parametros p
WHERE (sc.letra = 'A' AND (se.k <= 10 OR se.k IN (13, 14)))
   OR (sc.letra = 'B' AND se.k BETWEEN 15 AND 20)
ORDER BY se.estudiante_id;

INSERT INTO cursos (club_id, institucion_id, nombre, descripcion, nivel, modalidad, lugar, fecha_inicio, fecha_fin,
                    duracion_horas, cupo_maximo)
SELECT sc.club_id, sc.institucion_id, c.nombre, c.descripcion, c.nivel, 'PRESENCIAL', 'Laboratorio de computación',
       p.hoy + c.inicio, p.hoy + c.fin, c.horas, 15
FROM sus_club sc
CROSS JOIN sus_parametros p
CROSS JOIN (VALUES
    ('Introducción a la programación por bloques', 'Secuencias, ciclos y condicionales con mBlock', 'PRINCIPIANTE', -110, -40, 20),
    ('Robótica con mBot', 'Armado y programación de un robot móvil con sensores', 'PRINCIPIANTE', -60, 90, 30),
    ('Programación en Python', 'Fundamentos de Python con ejercicios de lógica', 'INTERMEDIO', 20, 140, 30)
) c(nombre, descripcion, nivel, inicio, fin, horas)
WHERE sc.letra = 'A';

CREATE TEMP TABLE sus_curso ON COMMIT DROP AS
SELECT cu.id AS curso_id,
       CASE cu.nombre
           WHEN 'Introducción a la programación por bloques' THEN 'A0'
           WHEN 'Robótica con mBot' THEN 'A1'
           ELSE 'A2'
       END AS codigo,
       sc.*
FROM cursos cu
JOIN sus_club sc ON sc.club_id = cu.club_id;

INSERT INTO horarios (curso_id, dia_semana, hora_inicio, hora_fin, tipo_sesion)
SELECT scu.curso_id,
       CASE scu.codigo WHEN 'A0' THEN 3 ELSE extract(isodow FROM p.ultima_a)::integer END,
       CASE scu.codigo WHEN 'A0' THEN TIME '16:00' ELSE TIME '14:00' END,
       CASE scu.codigo WHEN 'A0' THEN TIME '17:30' ELSE TIME '15:30' END,
       'PRESENCIAL'
FROM sus_curso scu
CROSS JOIN sus_parametros p
WHERE scu.codigo IN ('A0', 'A1');

UPDATE cursos cu
SET estado = 'EN_CURSO'
FROM sus_curso scu
WHERE cu.id = scu.curso_id
  AND scu.codigo IN ('A0', 'A1');

INSERT INTO inscripciones_curso (estudiante_id, curso_id, club_id, fecha_ingreso)
SELECT se.estudiante_id, scu.curso_id, scu.club_id, p.hoy + CASE scu.codigo WHEN 'A0' THEN -100 ELSE -60 END
FROM sus_curso scu
JOIN sus_estudiante se ON se.n = scu.n
CROSS JOIN sus_parametros p
WHERE (scu.codigo = 'A0' AND se.k IN (1, 2, 13, 14))
   OR (scu.codigo = 'A1' AND se.k BETWEEN 1 AND 8)
ORDER BY scu.curso_id, se.estudiante_id;

UPDATE cursos cu
SET estado = 'FINALIZADO'
FROM sus_curso scu
WHERE cu.id = scu.curso_id
  AND scu.codigo = 'A0';

UPDATE inscripciones_curso ic
SET estado = 'FINALIZADA',
    fecha_fin = p.hoy - 40,
    resultado = CASE WHEN se.k = 2 THEN 'NO_APROBADO' ELSE 'APROBADO' END
FROM sus_curso scu
JOIN sus_estudiante se ON se.n = scu.n
CROSS JOIN sus_parametros p
WHERE ic.curso_id = scu.curso_id
  AND ic.estudiante_id = se.estudiante_id
  AND scu.codigo = 'A0';

INSERT INTO actividades (club_id, institucion_id, responsable_id, fecha, hora_inicio, hora_fin, tema, objetivo, descripcion,
                         lugar, creado_por)
SELECT sc.club_id,
       sc.institucion_id,
       CASE sc.letra WHEN 'A' THEN sc.docente_a_id ELSE sc.docente_b_id END,
       CASE sc.letra WHEN 'A' THEN p.ultima_a ELSE p.ultima_b END - 7 * s.semana,
       TIME '14:00',
       TIME '15:30',
       'Sesión ' || (11 - s.semana) || ': ' || (ARRAY['Secuencias y ciclos', 'Condicionales con sensores', 'Sensores ultrasónicos',
            'Control de motores', 'Robot seguidor de línea', 'Depuración de programas', 'Retos de trabajo en equipo',
            'Diseño de piezas en Tinkercad', 'Presentación de prototipos', 'Introducción al club', 'Algoritmos y diagramas'])[1 + s.semana],
       'Aplicar los contenidos de la sesión en un reto práctico por equipos',
       'Sesión semanal del club con práctica guiada y reto final',
       CASE sc.letra WHEN 'A' THEN 'Laboratorio de computación' ELSE 'Sala de audiovisuales' END,
       CASE sc.letra WHEN 'A' THEN sc.docente_a_usuario_id ELSE sc.resp_usuario_id END
FROM sus_club sc
CROSS JOIN sus_parametros p
CROSS JOIN LATERAL generate_series(0, CASE sc.letra WHEN 'A' THEN 10 ELSE 8 END) s(semana)
ORDER BY sc.club_id, s.semana DESC;

CREATE TEMP TABLE sus_actividad ON COMMIT DROP AS
SELECT a.id AS actividad_id,
       a.fecha,
       sc.club_id,
       sc.letra,
       sc.n,
       sc.docente_a_usuario_id,
       sc.resp_usuario_id,
       (p.hoy - a.fecha) AS dias,
       CASE
           WHEN sc.letra = 'A' THEN (p.ultima_a - a.fecha) / 7 NOT IN (2, 4)
           WHEN sc.n = 4 THEN (p.ultima_b - a.fecha) / 7 >= 6
           ELSE true
       END AS ejecutada
FROM actividades a
JOIN sus_club sc ON sc.club_id = a.club_id
CROSS JOIN sus_parametros p;

INSERT INTO actividad_contenidos (actividad_id, contenido_id)
SELECT sa.actividad_id, cc.id
FROM sus_actividad sa
JOIN catalogo_contenidos cc ON cc.nombre IN ('mBlock', 'Programación por bloques', 'Kit Makeblock (mBot)')
WHERE sa.ejecutada;

UPDATE actividades a
SET estado = 'EJECUTADA',
    resumen_ejecucion = 'Se cumplió la sesión con el reto práctico previsto y la participación del grupo',
    ejecutada_por = CASE sa.letra WHEN 'A' THEN sa.docente_a_usuario_id ELSE sa.resp_usuario_id END,
    fecha_registro_ejecucion = (a.fecha + a.hora_fin + INTERVAL '30 minutes') AT TIME ZONE 'America/Guayaquil'
FROM sus_actividad sa
WHERE a.id = sa.actividad_id
  AND sa.ejecutada;

INSERT INTO asistencias (actividad_id, club_id, estudiante_id, inscripcion_id, estado, observacion, registrado_por, fecha_registro)
SELECT sa.actividad_id,
       sa.club_id,
       i.estudiante_id,
       i.id,
       CASE
           WHEN (se.k + sa.dias) % 10 < 7 THEN 'PRESENTE'
           WHEN (se.k + sa.dias) % 10 = 7 THEN 'ATRASADO'
           WHEN (se.k + sa.dias) % 10 = 8 THEN 'AUSENTE'
           ELSE 'JUSTIFICADO'
       END,
       CASE WHEN (se.k + sa.dias) % 10 = 9 THEN 'Cita médica justificada por el representante' END,
       CASE sa.letra WHEN 'A' THEN sa.docente_a_usuario_id ELSE sa.resp_usuario_id END,
       (sa.fecha + TIME '15:30') AT TIME ZONE 'America/Guayaquil'
FROM sus_actividad sa
JOIN inscripciones i ON i.club_id = sa.club_id AND i.fecha_ingreso <= sa.fecha
JOIN sus_estudiante se ON se.estudiante_id = i.estudiante_id
WHERE sa.ejecutada
ORDER BY sa.actividad_id, i.id;

INSERT INTO solicitudes_inscripcion (estudiante_id, institucion_id, club_id, curso_id, nivel, motivacion, solicitado_por,
                                     fecha_solicitud)
SELECT se.estudiante_id, scu.institucion_id, scu.club_id, scu.curso_id, 'PRINCIPIANTE',
       'Quiere aprender a armar y programar robots junto con sus compañeros',
       scu.docente_a_usuario_id,
       ((p.hoy - 2) + TIME '10:00') AT TIME ZONE 'America/Guayaquil'
FROM sus_curso scu
JOIN sus_estudiante se ON se.n = scu.n AND se.k = 12
CROSS JOIN sus_parametros p
WHERE scu.codigo = 'A1';

SELECT t.tabla, t.filas
FROM (
    SELECT 1 AS orden, 'periodos_academicos' AS tabla, (SELECT count(*) FROM periodos_academicos WHERE nombre = 'Período de práctica SUS') AS filas
    UNION ALL SELECT 2, 'instituciones', (SELECT count(*) FROM sus_institucion)
    UNION ALL SELECT 3, 'usuarios', (SELECT count(*) FROM usuarios WHERE username LIKE '%.sus%')
    UNION ALL SELECT 4, 'docentes', (SELECT count(*) FROM docentes d JOIN sus_institucion si ON si.institucion_id = d.institucion_id)
    UNION ALL SELECT 5, 'clubes', (SELECT count(*) FROM sus_club)
    UNION ALL SELECT 6, 'estudiantes', (SELECT count(*) FROM sus_estudiante)
    UNION ALL SELECT 7, 'autorizaciones_estudiante', (SELECT count(*) FROM autorizaciones_estudiante a JOIN sus_estudiante se ON se.estudiante_id = a.estudiante_id)
    UNION ALL SELECT 8, 'inscripciones', (SELECT count(*) FROM inscripciones i JOIN sus_club sc ON sc.club_id = i.club_id)
    UNION ALL SELECT 9, 'cursos', (SELECT count(*) FROM sus_curso)
    UNION ALL SELECT 10, 'horarios', (SELECT count(*) FROM horarios h JOIN sus_curso scu ON scu.curso_id = h.curso_id)
    UNION ALL SELECT 11, 'inscripciones_curso', (SELECT count(*) FROM inscripciones_curso ic JOIN sus_curso scu ON scu.curso_id = ic.curso_id)
    UNION ALL SELECT 12, 'actividades', (SELECT count(*) FROM sus_actividad)
    UNION ALL SELECT 13, 'asistencias', (SELECT count(*) FROM asistencias s JOIN sus_club sc ON sc.club_id = s.club_id)
    UNION ALL SELECT 14, 'solicitudes_inscripcion', (SELECT count(*) FROM solicitudes_inscripcion s JOIN sus_club sc ON sc.club_id = s.club_id)
) t
ORDER BY t.orden;

COMMIT;
