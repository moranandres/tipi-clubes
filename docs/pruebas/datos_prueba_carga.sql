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

SELECT set_config('tipi.motivo_cambio_estado', 'Datos sintéticos del plan de carga', true);

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM usuarios WHERE username = 'admin') THEN
        RAISE EXCEPTION 'Falta el usuario admin del primer arranque; los datos de carga copian su contraseña';
    END IF;
    IF EXISTS (SELECT 1 FROM usuarios WHERE username LIKE 'carga%')
        OR EXISTS (SELECT 1 FROM instituciones WHERE codigo_amie LIKE '09H999%') THEN
        RAISE EXCEPTION 'Los datos de carga ya están cargados (usuarios carga* o AMIE 09H999xx); vuelva a crear la base del ensayo antes de ejecutar el script otra vez';
    END IF;
    IF EXISTS (SELECT 1 FROM periodos_academicos WHERE activo) THEN
        RAISE EXCEPTION 'Ya existe un período académico activo; los datos de carga solo se cargan en una base de ensayo sin período activo';
    END IF;
END $$;

CREATE FUNCTION pg_temp.cedula_carga(n integer) RETURNS text
LANGUAGE sql IMMUTABLE
AS $$
SELECT x.base || ((10 - sum(CASE WHEN y.producto > 9 THEN y.producto - 9 ELSE y.producto END) % 10) % 10)::text
FROM (SELECT '09' || (n % 6)::text || lpad((n % 1000000)::text, 6, '0') AS base) x
CROSS JOIN LATERAL (
    SELECT substr(x.base, i, 1)::integer * CASE WHEN i % 2 = 1 THEN 2 ELSE 1 END AS producto
    FROM generate_series(1, 9) i
) y
GROUP BY x.base
$$;

CREATE TEMP TABLE carga_nombres ON COMMIT DROP AS
SELECT ARRAY['Valeria', 'Mateo', 'Camila', 'Joaquín', 'Daniela', 'Thiago', 'Renata', 'Emilio', 'Antonella', 'Santiago',
             'Isabela', 'Martín', 'Paula', 'Gael', 'Doménica', 'Benjamín', 'Ariana', 'Sebastián', 'Fernanda', 'Nicolás']::text[] AS nombres,
       ARRAY['Quiñónez', 'Villacrés', 'Mendoza', 'Alvarado', 'Cedeño', 'Zambrano', 'Bajaña', 'Mora', 'Peralta', 'Cevallos',
             'Murillo', 'Chóez', 'Tomalá', 'Reyes', 'Vera', 'Franco', 'Salazar', 'Pincay', 'Yagual', 'Carriel']::text[] AS apellidos,
       ARRAY['Introducción a la robótica educativa', 'Algoritmos y diagramas de flujo', 'Programación por bloques en mBlock',
             'Sensores ultrasónicos', 'Control de motores DC', 'Secuencias y ciclos', 'Condicionales con sensores',
             'Diseño de piezas en Tinkercad', 'Robot seguidor de línea', 'Depuración de programas',
             'Retos de trabajo en equipo', 'Presentación de prototipos']::text[] AS temas;

INSERT INTO periodos_academicos (nombre, fecha_inicio, fecha_fin, activo)
VALUES ('Carga 2026-2027', DATE '2026-05-04', DATE '2027-02-26', true);

INSERT INTO instituciones (codigo_amie, nombre, zona, circuito, provincia, canton, direccion, telefono, correo_contacto,
                           autoridad_nombre, autoridad_cargo, estado_adhesion, fecha_adhesion)
SELECT '09H999' || lpad(i::text, 2, '0'),
       'Unidad Educativa Fiscal Carga ' || lpad(i::text, 2, '0'),
       'Zona 8',
       'Circuito de carga ' || i,
       'Guayas',
       'Guayaquil',
       'Avenida de prueba ' || i || ' y calle sintética',
       '04260' || lpad(i::text, 4, '0'),
       'institucion' || i || '@tipi-carga.test',
       n.nombres[1 + (i * 3) % 20] || ' ' || n.apellidos[1 + (i * 7) % 20],
       'Rector(a)',
       'ADHERIDA',
       DATE '2026-04-15'
FROM generate_series(1, 7) i
CROSS JOIN carga_nombres n;

INSERT INTO usuarios (username, email, password_hash, nombres, apellidos, rol_id, institucion_id, debe_cambiar_password)
SELECT u.username,
       u.username || '@tipi-carga.test',
       a.password_hash,
       n.nombres[1 + (u.k * 7) % 20],
       n.apellidos[1 + (u.k * 3) % 20] || ' ' || n.apellidos[1 + (u.k * 11 + 5) % 20],
       r.id,
       inst.id,
       false
FROM (
    SELECT 'cargaresp' || k AS username, 'RESP_INSTITUCIONAL' AS rol, (k + 1) / 2 AS inst_n, k FROM generate_series(1, 14) k
    UNION ALL
    SELECT 'cargadoc' || lpad(k::text, 2, '0'), 'DOCENTE', (k + 3) / 4, 100 + k FROM generate_series(1, 28) k
    UNION ALL
    SELECT 'cargacoord', 'COORDINADOR', NULL, 201
    UNION ALL
    SELECT 'cargaconsulta', 'CONSULTA', NULL, 202
) u
JOIN roles r ON r.codigo = u.rol
LEFT JOIN instituciones inst ON inst.codigo_amie = '09H999' || lpad(u.inst_n::text, 2, '0')
CROSS JOIN (SELECT password_hash FROM usuarios WHERE username = 'admin') a
CROSS JOIN carga_nombres n;

UPDATE instituciones inst
SET responsable_id = u.id
FROM usuarios u
WHERE inst.codigo_amie LIKE '09H999%'
  AND u.username = 'cargaresp' || (2 * substr(inst.codigo_amie, 7)::integer - 1);

INSERT INTO docentes (institucion_id, usuario_id, nombres, apellidos, correo, telefono)
SELECT u.institucion_id, u.id, u.nombres, u.apellidos, u.email, '09' || lpad((70000000 + substr(u.username, 9)::integer)::text, 8, '0')
FROM usuarios u
WHERE u.username LIKE 'cargadoc%';

CREATE TEMP TABLE carga_docente ON COMMIT DROP AS
SELECT substr(u.username, 9)::integer AS n,
       (substr(u.username, 9)::integer + 3) / 4 AS inst_n,
       (substr(u.username, 9)::integer - 1) % 4 + 1 AS k,
       d.id AS docente_id,
       u.id AS usuario_id,
       d.institucion_id,
       r.id AS resp_usuario_id
FROM usuarios u
JOIN docentes d ON d.usuario_id = u.id
JOIN instituciones inst ON inst.id = d.institucion_id
JOIN usuarios r ON r.id = inst.responsable_id
WHERE u.username LIKE 'cargadoc%';

INSERT INTO clubes (institucion_id, periodo_id, docente_id, nombre, objetivo, fecha_creacion, dia_semana, hora_inicio,
                    hora_fin, lugar, cupo_maximo, estado)
SELECT cd.institucion_id,
       p.id,
       cd.docente_id,
       'Club de robótica y programación ' || lpad(cd.n::text, 2, '0'),
       'Desarrollar el pensamiento computacional mediante retos de robótica educativa y programación por bloques',
       DATE '2026-04-27',
       1 + cd.n % 5,
       TIME '14:00',
       TIME '16:00',
       'Laboratorio de computación',
       30,
       'ACTIVO'
FROM carga_docente cd
CROSS JOIN (SELECT id FROM periodos_academicos WHERE nombre = 'Carga 2026-2027') p;

INSERT INTO clubes (institucion_id, periodo_id, docente_id, nombre, objetivo, fecha_creacion, dia_semana, hora_inicio,
                    hora_fin, lugar, cupo_maximo, estado)
SELECT cd.institucion_id,
       p.id,
       cd.docente_id,
       'Club vacacional de programación ' || cd.inst_n,
       'Ofrecer un taller corto de programación durante las vacaciones de mitad de período',
       DATE '2026-05-25',
       6,
       TIME '09:00',
       TIME '11:00',
       'Sala de audiovisuales',
       30,
       'ACTIVO'
FROM carga_docente cd
CROSS JOIN (SELECT id FROM periodos_academicos WHERE nombre = 'Carga 2026-2027') p
WHERE cd.k = 1;

CREATE TEMP TABLE carga_club ON COMMIT DROP AS
SELECT c.id AS club_id,
       c.dia_semana,
       c.periodo_id,
       c.nombre LIKE 'Club vacacional%' AS vacacional,
       cd.*
FROM clubes c
JOIN carga_docente cd ON cd.docente_id = c.docente_id
WHERE c.periodo_id = (SELECT id FROM periodos_academicos WHERE nombre = 'Carga 2026-2027');

CREATE TEMP TABLE carga_plan_estudiante ON COMMIT DROP AS
SELECT (cd.n - 1) * 25 + j AS g, cd.inst_n, cd.n AS club_n, j, NULL::integer AS b
FROM carga_docente cd
CROSS JOIN generate_series(1, 25) j
UNION ALL
SELECT 700 + (i - 1) * 32 + b, i, NULL, NULL, b
FROM generate_series(1, 7) i
CROSS JOIN generate_series(1, 32) b;

INSERT INTO estudiantes (codigo_interno, nombres, apellidos, institucion_id, curso)
SELECT 'EST-9' || lpad(pe.g::text, 5, '0'),
       n.nombres[1 + pe.g % 20] || ' ' || n.nombres[1 + (pe.g * 7 + 3) % 20],
       n.apellidos[1 + (pe.g / 20) % 20] || ' ' || n.apellidos[1 + (pe.g * 13 + 1) % 20],
       inst.id,
       (ARRAY['EGB_5', 'EGB_6', 'EGB_7', 'EGB_8', 'EGB_9', 'EGB_10', 'BGU_1', 'BGU_2', 'BGU_3'])[1 + pe.g % 9]
FROM carga_plan_estudiante pe
JOIN instituciones inst ON inst.codigo_amie = '09H999' || lpad(pe.inst_n::text, 2, '0')
CROSS JOIN carga_nombres n;

CREATE TEMP TABLE carga_estudiante ON COMMIT DROP AS
SELECT e.id AS estudiante_id, e.institucion_id, pe.*
FROM carga_plan_estudiante pe
JOIN estudiantes e ON e.codigo_interno = 'EST-9' || lpad(pe.g::text, 5, '0');

INSERT INTO autorizaciones_estudiante (estudiante_id, tipo, estado, fecha_registro, documento_ruta, observacion,
                                       registrado_por, documento_nombre, documento_tipo, documento_tamano,
                                       documento_hash, documento_subido_en, documento_subido_por,
                                       representante_nombres, representante_apellidos, representante_cedula,
                                       representante_parentesco, representante_telefono, representante_correo)
SELECT ce.estudiante_id,
       t.tipo,
       'OTORGADA',
       DATE '2026-04-28',
       'autorizaciones/' || ce.estudiante_id || '/' || lower(t.tipo) || '.pdf',
       'Autorización firmada por el representante',
       inst.responsable_id,
       lower(t.tipo) || '_' || ce.g || '.pdf',
       'application/pdf',
       98304 + ce.g,
       md5(ce.g || t.tipo) || md5(t.tipo || ce.g),
       TIMESTAMPTZ '2026-04-28 10:00:00-05',
       inst.responsable_id,
       n.nombres[1 + (ce.g * 3 + 2) % 20],
       n.apellidos[1 + (ce.g / 20) % 20] || ' ' || n.apellidos[1 + (ce.g * 5 + 4) % 20],
       pg_temp.cedula_carga(ce.g),
       (ARRAY['MADRE', 'PADRE', 'TUTOR_LEGAL', 'ABUELO', 'TIO', 'HERMANO'])[1 + ce.g % 6],
       '09' || lpad((80000000 + ce.g)::text, 8, '0'),
       'representante' || ce.g || '@tipi-carga.test'
FROM carga_estudiante ce
JOIN instituciones inst ON inst.id = ce.institucion_id
CROSS JOIN (VALUES ('PARTICIPACION'), ('USO_IMAGEN')) t(tipo)
CROSS JOIN carga_nombres n;

INSERT INTO inscripciones (estudiante_id, club_id, institucion_id, periodo_id, fecha_ingreso, estado)
SELECT ce.estudiante_id, cc.club_id, cc.institucion_id, cc.periodo_id, DATE '2026-05-04', 'ACTIVA'
FROM carga_estudiante ce
JOIN carga_club cc ON cc.n = ce.club_n AND NOT cc.vacacional
ORDER BY ce.g;

INSERT INTO inscripciones (estudiante_id, club_id, institucion_id, periodo_id, fecha_ingreso, estado)
SELECT ce.estudiante_id, cc.club_id, cc.institucion_id, cc.periodo_id, DATE '2026-06-01', 'ACTIVA'
FROM carga_club cc
JOIN carga_estudiante ce ON ce.club_n = cc.n AND ce.j <= 8
WHERE cc.vacacional
ORDER BY ce.g;

CREATE TEMP TABLE carga_retiro ON COMMIT DROP AS
SELECT i.id AS inscripcion_id, cc.institucion_id, cc.usuario_id, cc.resp_usuario_id
FROM inscripciones i
JOIN carga_club cc ON cc.club_id = i.club_id AND NOT cc.vacacional
JOIN carga_estudiante ce ON ce.estudiante_id = i.estudiante_id
WHERE ce.j BETWEEN 23 AND 25;

INSERT INTO solicitudes_retiro (inscripcion_id, institucion_id, motivo, solicitado_por, fecha_solicitud)
SELECT cr.inscripcion_id, cr.institucion_id, 'El representante informa un cambio de horario familiar', cr.usuario_id,
       TIMESTAMPTZ '2026-08-10 09:00:00-05'
FROM carga_retiro cr;

UPDATE inscripciones i
SET estado = 'RETIRADA', fecha_retiro = DATE '2026-08-14'
FROM carga_retiro cr
WHERE i.id = cr.inscripcion_id;

UPDATE solicitudes_retiro s
SET estado = 'APROBADA',
    resuelto_por = cr.resp_usuario_id,
    fecha_resolucion = TIMESTAMPTZ '2026-08-14 11:00:00-05',
    observacion_resolucion = 'Retiro aprobado con la firma del representante',
    fecha_retiro = DATE '2026-08-14'
FROM carga_retiro cr
WHERE s.inscripcion_id = cr.inscripcion_id
  AND s.estado = 'PENDIENTE';

INSERT INTO cursos (club_id, institucion_id, nombre, descripcion, nivel, modalidad, lugar, fecha_inicio, fecha_fin,
                    duracion_horas, cupo_maximo)
SELECT cc.club_id, cc.institucion_id, c.nombre, c.descripcion, c.nivel, 'PRESENCIAL', 'Laboratorio de computación',
       DATE '2026-06-01', DATE '2027-02-12', 36, 15
FROM carga_club cc
CROSS JOIN (VALUES
    ('Robótica inicial con mBot', 'Armado y programación por bloques de un robot móvil', 'PRINCIPIANTE'),
    ('Programación en Python', 'Fundamentos de Python con ejercicios de lógica', 'INTERMEDIO')
) c(nombre, descripcion, nivel)
WHERE NOT cc.vacacional;

INSERT INTO horarios (curso_id, dia_semana, hora_inicio, hora_fin, tipo_sesion)
SELECT cu.id,
       CASE cu.nivel WHEN 'PRINCIPIANTE' THEN 2 ELSE 4 END,
       TIME '16:30',
       TIME '18:00',
       'PRESENCIAL'
FROM cursos cu
JOIN carga_club cc ON cc.club_id = cu.club_id;

UPDATE cursos cu
SET estado = 'EN_CURSO'
FROM carga_club cc
WHERE cu.club_id = cc.club_id;

INSERT INTO inscripciones_curso (estudiante_id, curso_id, club_id, fecha_ingreso)
SELECT ce.estudiante_id, cu.id, cu.club_id, DATE '2026-06-01'
FROM cursos cu
JOIN carga_club cc ON cc.club_id = cu.club_id
JOIN carga_estudiante ce ON ce.club_n = cc.n
WHERE (cu.nivel = 'PRINCIPIANTE' AND ce.j BETWEEN 1 AND 12)
   OR (cu.nivel = 'INTERMEDIO' AND ce.j BETWEEN 11 AND 22)
ORDER BY cu.id, ce.g;

INSERT INTO actividades (club_id, institucion_id, responsable_id, fecha, hora_inicio, hora_fin, tema, objetivo, descripcion,
                         lugar, creado_por)
SELECT cc.club_id,
       cc.institucion_id,
       cc.docente_id,
       f.fecha,
       TIME '14:00',
       TIME '16:00',
       'Sesión ' || f.semana || ': ' || n.temas[1 + (f.semana - 1) % 12],
       'Aplicar los contenidos de la sesión en un reto práctico por equipos',
       'Sesión semanal del club con práctica guiada y reto final',
       'Laboratorio de computación',
       cc.usuario_id
FROM carga_club cc
CROSS JOIN LATERAL (
    SELECT d::date AS fecha, row_number() OVER (ORDER BY d) AS semana
    FROM generate_series(DATE '2026-05-04' + (cc.dia_semana - 1), DATE '2027-02-26', INTERVAL '7 days') d
) f
CROSS JOIN carga_nombres n
WHERE NOT cc.vacacional
ORDER BY cc.club_id, f.fecha;

INSERT INTO actividades (club_id, institucion_id, responsable_id, fecha, hora_inicio, hora_fin, tema, objetivo, descripcion,
                         lugar, creado_por)
SELECT cc.club_id,
       cc.institucion_id,
       cc.docente_id,
       d::date,
       TIME '09:00',
       TIME '11:00',
       'Taller vacacional: ' || n.temas[1 + (extract(day FROM d)::integer) % 12],
       'Practicar programación por bloques con un proyecto corto',
       'Sesión del taller vacacional',
       'Sala de audiovisuales',
       cc.usuario_id
FROM carga_club cc
CROSS JOIN generate_series(DATE '2026-06-06', DATE '2026-06-27', INTERVAL '7 days') d
CROSS JOIN carga_nombres n
WHERE cc.vacacional
ORDER BY cc.club_id, d;

CREATE TEMP TABLE carga_actividad ON COMMIT DROP AS
SELECT a.id AS actividad_id,
       a.club_id,
       a.fecha,
       row_number() OVER (PARTITION BY a.club_id ORDER BY a.fecha) AS rn,
       cc.vacacional
FROM actividades a
JOIN carga_club cc ON cc.club_id = a.club_id;

SELECT set_config('tipi.motivo_reprogramacion', 'Cambio de horario por uso del laboratorio en otra actividad institucional', true),
       set_config('tipi.usuario_id', (SELECT id::text FROM usuarios WHERE username = 'cargacoord'), true);

UPDATE actividades a
SET hora_inicio = TIME '15:00', hora_fin = TIME '17:00'
FROM carga_actividad ca
WHERE a.id = ca.actividad_id
  AND NOT ca.vacacional
  AND ca.rn % 8 = 5;

UPDATE actividades a
SET fecha = a.fecha + 1
FROM carga_actividad ca
WHERE a.id = ca.actividad_id
  AND NOT ca.vacacional
  AND ca.rn % 8 = 7
  AND a.fecha < DATE '2027-02-26';

SELECT set_config('tipi.motivo_reprogramacion', '', true),
       set_config('tipi.usuario_id', '', true);

UPDATE carga_actividad ca
SET fecha = a.fecha
FROM actividades a
WHERE a.id = ca.actividad_id;

UPDATE actividades a
SET estado = 'EJECUTADA',
    resumen_ejecucion = 'Se cumplió la sesión con el reto práctico previsto y la participación del grupo',
    ejecutada_por = cc.usuario_id,
    fecha_registro_ejecucion = (a.fecha + a.hora_fin + INTERVAL '30 minutes') AT TIME ZONE 'America/Guayaquil'
FROM carga_club cc
WHERE a.club_id = cc.club_id
  AND a.fecha < fn_hoy_guayaquil();

INSERT INTO asistencias (actividad_id, club_id, estudiante_id, inscripcion_id, estado, observacion, registrado_por, fecha_registro)
SELECT a.id,
       a.club_id,
       i.estudiante_id,
       i.id,
       CASE
           WHEN (i.estudiante_id + a.id) % 20 < 15 THEN 'PRESENTE'
           WHEN (i.estudiante_id + a.id) % 20 < 17 THEN 'ATRASADO'
           WHEN (i.estudiante_id + a.id) % 20 < 19 THEN 'AUSENTE'
           ELSE 'JUSTIFICADO'
       END,
       CASE WHEN (i.estudiante_id + a.id) % 20 = 19 THEN 'Cita médica justificada por el representante' END,
       cc.usuario_id,
       (a.fecha + a.hora_fin) AT TIME ZONE 'America/Guayaquil'
FROM actividades a
JOIN carga_club cc ON cc.club_id = a.club_id
JOIN inscripciones i ON i.club_id = a.club_id
                    AND i.fecha_ingreso <= a.fecha
                    AND (i.fecha_retiro IS NULL OR i.fecha_retiro >= a.fecha)
WHERE a.estado = 'EJECUTADA'
ORDER BY a.id, i.id;

INSERT INTO evidencias (actividad_id, club_id, institucion_id, tipo, titulo, descripcion, fecha_evidencia, url, archivo_ruta,
                        archivo_nombre, archivo_tipo, archivo_tamano, archivo_hash, sin_estudiantes_identificables,
                        registrado_por, fecha_registro)
SELECT a.id,
       a.club_id,
       a.institucion_id,
       t.tipo,
       CASE t.tipo WHEN 'FOTOGRAFIA' THEN 'Fotografía del reto' WHEN 'DOCUMENTO' THEN 'Informe de la sesión' ELSE 'Programa publicado' END,
       CASE t.tipo WHEN 'FOTOGRAFIA' THEN 'Mesa de trabajo con el prototipo armado' WHEN 'DOCUMENTO' THEN 'Informe breve con los resultados de la sesión' ELSE 'Enlace al programa realizado por los equipos' END,
       a.fecha,
       CASE WHEN t.tipo = 'ENLACE' THEN 'https://repositorio.tipi-carga.test/clubes/' || a.club_id || '/sesiones/' || a.id END,
       CASE t.tipo WHEN 'FOTOGRAFIA' THEN 'evidencias/' || a.club_id || '/' || a.id || '/foto.jpg' WHEN 'DOCUMENTO' THEN 'evidencias/' || a.club_id || '/' || a.id || '/informe.pdf' END,
       CASE t.tipo WHEN 'FOTOGRAFIA' THEN 'foto_' || a.id || '.jpg' WHEN 'DOCUMENTO' THEN 'informe_' || a.id || '.pdf' END,
       CASE t.tipo WHEN 'FOTOGRAFIA' THEN 'image/jpeg' WHEN 'DOCUMENTO' THEN 'application/pdf' END,
       CASE t.tipo WHEN 'FOTOGRAFIA' THEN 245760 + a.id WHEN 'DOCUMENTO' THEN 131072 + a.id END,
       CASE WHEN t.tipo <> 'ENLACE' THEN md5(a.id || t.tipo) || md5(t.tipo || a.id) END,
       t.tipo = 'FOTOGRAFIA',
       cc.usuario_id,
       (a.fecha + a.hora_fin + INTERVAL '45 minutes') AT TIME ZONE 'America/Guayaquil'
FROM actividades a
JOIN carga_actividad ca ON ca.actividad_id = a.id AND NOT ca.vacacional
JOIN carga_club cc ON cc.club_id = a.club_id
CROSS JOIN (VALUES ('FOTOGRAFIA', 2), ('ENLACE', 3), ('DOCUMENTO', 5)) t(tipo, cada)
WHERE a.estado = 'EJECUTADA'
  AND ca.rn % t.cada = 0
ORDER BY a.id, t.tipo;

INSERT INTO proyectos (club_id, institucion_id, docente_id, tipo, titulo, objetivo, descripcion, fecha_inicio,
                       fecha_fin_prevista, creado_por)
SELECT cc.club_id, cc.institucion_id, cc.docente_id, p.tipo, p.titulo, p.objetivo, p.descripcion, DATE '2026-07-06',
       DATE '2027-01-29', cc.usuario_id
FROM carga_club cc
CROSS JOIN (VALUES
    ('PROTOTIPO', 'Robot seguidor de línea', 'Construir un robot que siga una pista con sensores infrarrojos', 'Prototipo con chasis, dos motores y sensores infrarrojos'),
    ('SOFTWARE', 'Juego educativo en Scratch', 'Programar un juego que enseñe operaciones básicas', 'Juego por niveles con puntaje y retroalimentación')
) p(tipo, titulo, objetivo, descripcion)
WHERE NOT cc.vacacional;

INSERT INTO proyecto_integrantes (proyecto_id, estudiante_id)
SELECT pr.id, ce.estudiante_id
FROM proyectos pr
JOIN carga_club cc ON cc.club_id = pr.club_id
JOIN carga_estudiante ce ON ce.club_n = cc.n
WHERE (pr.tipo = 'PROTOTIPO' AND ce.j BETWEEN 1 AND 5)
   OR (pr.tipo = 'SOFTWARE' AND ce.j BETWEEN 6 AND 10);

INSERT INTO avances (club_id, institucion_id, alcance, actividad_id, fecha, resultados, logros, dificultades, proximos_pasos,
                     registrado_por)
SELECT a.club_id, a.institucion_id, 'CLUB', a.id, a.fecha,
       'El grupo completó el reto de la sesión y presentó sus resultados',
       'Mayor autonomía de los equipos al depurar sus programas',
       'Pocos kits disponibles para todos los equipos',
       'Rotar los kits entre equipos en la siguiente sesión',
       cc.usuario_id
FROM actividades a
JOIN carga_actividad ca ON ca.actividad_id = a.id AND NOT ca.vacacional
JOIN carga_club cc ON cc.club_id = a.club_id
WHERE a.estado = 'EJECUTADA'
  AND ca.rn % 4 = 0
ORDER BY a.id;

INSERT INTO avances (club_id, institucion_id, alcance, proyecto_id, actividad_id, fecha, resultados, logros, proximos_pasos,
                     porcentaje_avance, registrado_por)
SELECT x.club_id, x.institucion_id, 'PROYECTO', x.proyecto_id, x.actividad_id, x.fecha,
       'Se avanzó en la construcción y las pruebas del proyecto',
       'El equipo resolvió el problema principal de la etapa',
       'Continuar con las pruebas y documentar los cambios',
       least(95, 12 * x.orden)::smallint,
       x.usuario_id
FROM (
    SELECT a.club_id, a.institucion_id, pr.id AS proyecto_id, a.id AS actividad_id, a.fecha, cc.usuario_id,
           row_number() OVER (PARTITION BY pr.id ORDER BY a.fecha) AS orden
    FROM actividades a
    JOIN carga_actividad ca ON ca.actividad_id = a.id AND NOT ca.vacacional
    JOIN carga_club cc ON cc.club_id = a.club_id
    JOIN proyectos pr ON pr.club_id = a.club_id
    WHERE a.estado = 'EJECUTADA'
      AND ca.rn % 4 = 2
      AND a.fecha >= pr.fecha_inicio
) x
ORDER BY x.proyecto_id, x.fecha;

INSERT INTO avances (club_id, institucion_id, alcance, estudiante_id, actividad_id, fecha, resultados, logros, dificultades,
                     registrado_por)
SELECT a.club_id, a.institucion_id, 'ESTUDIANTE', ce.estudiante_id, a.id, a.fecha,
       'Resolvió el reto de la sesión con apoyo de su equipo',
       'Explica con sus palabras el algoritmo que programó',
       'Necesita practicar la depuración de errores',
       cc.usuario_id
FROM actividades a
JOIN carga_actividad ca ON ca.actividad_id = a.id AND NOT ca.vacacional
JOIN carga_club cc ON cc.club_id = a.club_id
JOIN carga_estudiante ce ON ce.club_n = cc.n AND ce.j <= 10
WHERE a.estado = 'EJECUTADA'
  AND ca.rn % 6 = 3
ORDER BY a.id, ce.g;

INSERT INTO avance_competencias (avance_id, contenido_id, nivel)
SELECT av.id,
       comp.ids[1 + ((av.id + c.desplazamiento) % array_length(comp.ids, 1))::integer],
       (ARRAY['INICIAL', 'EN_PROCESO', 'LOGRADO', 'DESTACADO'])[1 + ((av.id + c.desplazamiento) % 4)::integer]
FROM avances av
JOIN carga_club cc ON cc.club_id = av.club_id
CROSS JOIN (SELECT array_agg(id ORDER BY id) AS ids FROM catalogo_contenidos WHERE tipo = 'COMPETENCIA' AND activo) comp
CROSS JOIN (VALUES (0), (3)) c(desplazamiento)
WHERE av.alcance = 'ESTUDIANTE';

INSERT INTO solicitudes_inscripcion (estudiante_id, institucion_id, club_id, nivel, motivacion, solicitado_por, fecha_solicitud)
SELECT ce.estudiante_id, cc.institucion_id, cc.club_id, 'PRINCIPIANTE',
       'Quiere aprender a programar robots junto con sus compañeros del club',
       cc.usuario_id,
       TIMESTAMPTZ '2026-11-20 10:00:00-05'
FROM carga_estudiante ce
JOIN carga_club cc ON cc.inst_n = ce.inst_n AND cc.k = (ce.b - 1) / 8 + 1 AND NOT cc.vacacional
WHERE ce.b IS NOT NULL
ORDER BY ce.g;

UPDATE solicitudes_inscripcion s
SET estado = 'EN_REVISION',
    revisado_por = cc.resp_usuario_id,
    fecha_revision = TIMESTAMPTZ '2026-11-23 09:00:00-05'
FROM carga_club cc
WHERE s.club_id = cc.club_id
  AND s.estado = 'PENDIENTE';

UPDATE clubes c
SET estado = 'CERRADO'
FROM carga_club cc
WHERE c.id = cc.club_id
  AND cc.vacacional;

SELECT t.tabla, t.filas
FROM (
    SELECT 1 AS orden, 'periodos_academicos' AS tabla, (SELECT count(*) FROM periodos_academicos WHERE nombre = 'Carga 2026-2027') AS filas
    UNION ALL SELECT 2, 'instituciones', (SELECT count(*) FROM instituciones WHERE codigo_amie LIKE '09H999%')
    UNION ALL SELECT 3, 'usuarios', (SELECT count(*) FROM usuarios WHERE username LIKE 'carga%')
    UNION ALL SELECT 4, 'docentes', (SELECT count(*) FROM carga_docente)
    UNION ALL SELECT 5, 'clubes', (SELECT count(*) FROM carga_club)
    UNION ALL SELECT 6, 'estudiantes', (SELECT count(*) FROM carga_estudiante)
    UNION ALL SELECT 7, 'autorizaciones_estudiante', (SELECT count(*) FROM autorizaciones_estudiante a JOIN carga_estudiante ce ON ce.estudiante_id = a.estudiante_id)
    UNION ALL SELECT 8, 'inscripciones', (SELECT count(*) FROM inscripciones i JOIN carga_club cc ON cc.club_id = i.club_id)
    UNION ALL SELECT 9, 'solicitudes_retiro', (SELECT count(*) FROM solicitudes_retiro s JOIN carga_retiro cr ON cr.inscripcion_id = s.inscripcion_id)
    UNION ALL SELECT 10, 'cursos', (SELECT count(*) FROM cursos cu JOIN carga_club cc ON cc.club_id = cu.club_id)
    UNION ALL SELECT 11, 'horarios', (SELECT count(*) FROM horarios h JOIN cursos cu ON cu.id = h.curso_id JOIN carga_club cc ON cc.club_id = cu.club_id)
    UNION ALL SELECT 12, 'inscripciones_curso', (SELECT count(*) FROM inscripciones_curso ic JOIN carga_club cc ON cc.club_id = ic.club_id)
    UNION ALL SELECT 13, 'actividades', (SELECT count(*) FROM carga_actividad)
    UNION ALL SELECT 14, 'actividad_reprogramaciones', (SELECT count(*) FROM actividad_reprogramaciones r JOIN carga_actividad ca ON ca.actividad_id = r.actividad_id)
    UNION ALL SELECT 15, 'asistencias', (SELECT count(*) FROM asistencias s JOIN carga_club cc ON cc.club_id = s.club_id)
    UNION ALL SELECT 16, 'evidencias', (SELECT count(*) FROM evidencias e JOIN carga_club cc ON cc.club_id = e.club_id)
    UNION ALL SELECT 17, 'proyectos', (SELECT count(*) FROM proyectos p JOIN carga_club cc ON cc.club_id = p.club_id)
    UNION ALL SELECT 18, 'proyecto_integrantes', (SELECT count(*) FROM proyecto_integrantes pi JOIN proyectos p ON p.id = pi.proyecto_id JOIN carga_club cc ON cc.club_id = p.club_id)
    UNION ALL SELECT 19, 'avances', (SELECT count(*) FROM avances av JOIN carga_club cc ON cc.club_id = av.club_id)
    UNION ALL SELECT 20, 'avance_competencias', (SELECT count(*) FROM avance_competencias ac JOIN avances av ON av.id = ac.avance_id JOIN carga_club cc ON cc.club_id = av.club_id)
    UNION ALL SELECT 21, 'solicitudes_inscripcion', (SELECT count(*) FROM solicitudes_inscripcion s JOIN carga_club cc ON cc.club_id = s.club_id)
) t
ORDER BY t.orden;

SELECT i.estado, count(*) AS inscripciones
FROM inscripciones i
JOIN carga_club cc ON cc.club_id = i.club_id
GROUP BY i.estado
ORDER BY i.estado;

SELECT a.estado, count(*) AS actividades
FROM actividades a
JOIN carga_club cc ON cc.club_id = a.club_id
GROUP BY a.estado
ORDER BY a.estado;

COMMIT;
