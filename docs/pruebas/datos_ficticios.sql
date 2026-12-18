\set ON_ERROR_STOP on
\set QUIET on
\pset format unaligned
\pset tuples_only on
\pset fieldsep '|'
\pset footer off
\if :{?base_confirmada}
\else
\echo 'Falta la variable base_confirmada. Ejecute: psql -v base_confirmada=<base conectada> -v etapa=1 -f docs/pruebas/datos_ficticios.sql'
\set base_confirmada ''
\endif
\if :{?confirmar_produccion}
\else
\set confirmar_produccion ''
\endif
\if :{?etapa}
\else
\echo 'Falta la variable etapa: 1 antes del cargador de autorizaciones, 2 antes del cargador de evidencias y certificados, 3 al final'
\set etapa ''
\endif
\if :{?hash_carga}
\else
\set hash_carga ''
\endif
\if :{?hash_coord}
\else
\set hash_coord ''
\endif
\if :{?hash_consulta}
\else
\set hash_consulta ''
\endif
\if :{?hash_resp01}
\else
\set hash_resp01 ''
\endif
\if :{?hash_resp02}
\else
\set hash_resp02 ''
\endif
\if :{?hash_doc01}
\else
\set hash_doc01 ''
\endif
\if :{?hash_doc02}
\else
\set hash_doc02 ''
\endif

BEGIN;

SELECT set_config('tipi.base_confirmada', :'base_confirmada', true) AS fic_a,
       set_config('tipi.confirmar_produccion', :'confirmar_produccion', true) AS fic_b,
       set_config('tipi.etapa_ficticia', :'etapa', true) AS fic_c,
       set_config('tipi.hash_carga', :'hash_carga', true) AS fic_d \gset

DO $$
DECLARE
    v_base TEXT := current_setting('tipi.base_confirmada');
    v_etapa TEXT := current_setting('tipi.etapa_ficticia');
BEGIN
    IF v_base <> current_database() THEN
        RAISE EXCEPTION 'La base confirmada «%» no es la base conectada «%»; repita con -v base_confirmada=<base conectada>', v_base, current_database();
    END IF;
    IF current_database() = 'tipi_clubes_test' THEN
        RAISE EXCEPTION 'Los datos ficticios no se cargan en tipi_clubes_test, la base de las pruebas automatizadas';
    END IF;
    IF current_database() = 'tipi_clubes' AND current_setting('tipi.confirmar_produccion') <> 'CARGAR_DATOS_FICTICIOS' THEN
        RAISE EXCEPTION 'Sobre tipi_clubes la carga de datos ficticios exige -v confirmar_produccion=CARGAR_DATOS_FICTICIOS';
    END IF;
    IF v_etapa NOT IN ('1', '2', '3') THEN
        RAISE EXCEPTION 'Indique la etapa con -v etapa=1, -v etapa=2 o -v etapa=3';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM usuarios u JOIN roles r ON r.id = u.rol_id WHERE u.username = 'admin' AND r.codigo = 'ADMIN') THEN
        RAISE EXCEPTION 'Falta el usuario admin; los datos ficticios solo se cargan en una base ya inicializada por el backend';
    END IF;
END $$;

SELECT :'etapa' = '1' AS etapa_1, :'etapa' = '2' AS etapa_2, :'etapa' = '3' AS etapa_3 \gset

\if :etapa_1

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM instituciones WHERE codigo_amie LIKE '99D9%')
        OR EXISTS (SELECT 1 FROM usuarios WHERE username ~ '\.demo[0-9]*$' OR lower(email) LIKE '%@demo.tipi.test')
        OR EXISTS (SELECT 1 FROM periodos_academicos WHERE nombre = 'Período de demostración (datos ficticios)')
        OR EXISTS (SELECT 1 FROM competencias WHERE nombre LIKE '%(datos ficticios)') THEN
        RAISE EXCEPTION 'Los datos ficticios ya están cargados (AMIE 99D9xxxx, usuarios *.demo o período de demostración); bórrelos con limpiar_datos_ficticios.sql antes de cargarlos otra vez';
    END IF;
    IF EXISTS (SELECT 1 FROM periodos_academicos WHERE activo) THEN
        RAISE EXCEPTION 'Ya existe otro período académico activo; los datos ficticios necesitan su propio período activo';
    END IF;
    IF current_setting('tipi.hash_carga') !~ '^\$2[aby]\$12\$[./A-Za-z0-9]{53}$' THEN
        RAISE EXCEPTION 'La etapa 1 necesita -v hash_carga con el hash BCrypt (costo 12) de la clave temporal de carga';
    END IF;
END $$;

SELECT setseed(0.2026) AS fic_semilla \gset

CREATE TEMP TABLE fic_nombres ON COMMIT DROP AS
SELECT ARRAY['Valeria', 'Camila', 'Daniela', 'Renata', 'Antonella', 'Isabela', 'Paula', 'Doménica', 'Ariana', 'Fernanda',
             'Julieta', 'Abril', 'Sofía', 'Emilia', 'Martina', 'Luciana', 'Victoria', 'Samantha', 'Nicole', 'Melanie',
             'Dayana', 'Mía', 'Valentina', 'Kiara', 'Ximena', 'Paulette', 'Romina', 'Alejandra', 'Gabriela', 'Lucía']::text[] AS mujeres,
       ARRAY['Mateo', 'Joaquín', 'Thiago', 'Emilio', 'Santiago', 'Martín', 'Gael', 'Benjamín', 'Sebastián', 'Nicolás',
             'Matías', 'Lucas', 'Dylan', 'Josué', 'Ángel', 'Alexander', 'Adrián', 'Leonardo', 'Samuel', 'Daniel',
             'Gabriel', 'Diego', 'Iker', 'Andrés', 'Bruno', 'Elías', 'Julián', 'Tomás', 'Ignacio', 'Felipe']::text[] AS hombres,
       ARRAY['Quiñónez', 'Villacrés', 'Mendoza', 'Alvarado', 'Cedeño', 'Zambrano', 'Bajaña', 'Mora', 'Peralta', 'Cevallos',
             'Murillo', 'Chóez', 'Tomalá', 'Reyes', 'Vera', 'Franco', 'Salazar', 'Pincay', 'Yagual', 'Carriel',
             'Holguín', 'Plúas', 'Moncayo', 'Burgos', 'Macías', 'Vélez', 'Ponce', 'Andrade', 'Loor', 'Intriago',
             'Castro', 'León', 'Suárez', 'Rivas', 'Navarrete', 'Paredes', 'Ortiz', 'Bravo', 'Gómez', 'Ríos']::text[] AS apellidos;

CREATE TEMP TABLE fic_parametros ON COMMIT DROP AS
SELECT fn_hoy_guayaquil() AS hoy;

INSERT INTO periodos_academicos (nombre, fecha_inicio, fecha_fin, activo)
SELECT 'Período de demostración (datos ficticios)', p.hoy - 98, p.hoy + 112, true
FROM fic_parametros p;

INSERT INTO instituciones (codigo_amie, nombre, zona, circuito, provincia, canton, direccion, telefono, correo_contacto,
                           autoridad_nombre, autoridad_cargo, estado_adhesion, fecha_adhesion)
SELECT '99D900' || lpad(i::text, 2, '0'),
       'Unidad Educativa Demostración ' || lpad(i::text, 2, '0') || ' (datos ficticios)',
       'Zona 8',
       'Circuito de demostración ' || lpad(i::text, 2, '0'),
       'Guayas',
       (ARRAY['Guayaquil', 'Guayaquil', 'Durán', 'Guayaquil', 'Samborondón', 'Guayaquil', 'Daule', 'Guayaquil',
              'Durán', 'Guayaquil', 'Guayaquil', 'Guayaquil'])[i],
       'Calle ficticia ' || i || ' y avenida de demostración',
       '0400000' || lpad(i::text, 2, '0'),
       'institucion' || lpad(i::text, 2, '0') || '@demo.tipi.test',
       CASE WHEN i % 2 = 0 THEN f.mujeres[1 + (i * 7) % 30] ELSE f.hombres[1 + (i * 7) % 30] END
           || ' ' || f.apellidos[1 + (i * 11) % 40] || ' ' || f.apellidos[1 + (i * 17 + 3) % 40],
       'Rector(a)',
       'ADHERIDA',
       p.hoy - 120
FROM fic_parametros p
CROSS JOIN fic_nombres f
CROSS JOIN generate_series(1, 12) i;

INSERT INTO usuarios (username, email, password_hash, nombres, apellidos, rol_id, institucion_id, debe_cambiar_password)
SELECT u.username,
       u.username || '@demo.tipi.test',
       u.clave,
       u.nombres,
       u.apellidos,
       r.id,
       inst.id,
       false
FROM (
    SELECT 'coord.demo' AS username, 'COORDINADOR' AS rol, NULL::integer AS inst_n, 'sin-clave-asignada' AS clave,
           'Coordinación' AS nombres, 'Demostración TIPI' AS apellidos
    UNION ALL
    SELECT 'consulta.demo', 'CONSULTA', NULL, 'sin-clave-asignada', 'Consulta', 'Demostración TIPI'
    UNION ALL
    SELECT 'resp.demo' || lpad(i::text, 2, '0'), 'RESP_INSTITUCIONAL', i, current_setting('tipi.hash_carga'),
           CASE WHEN i % 2 = 1 THEN f.mujeres[1 + (i * 5 + 2) % 30] ELSE f.hombres[1 + (i * 5 + 2) % 30] END,
           f.apellidos[1 + (i * 3 + 5) % 40] || ' ' || f.apellidos[1 + (i * 13 + 1) % 40]
    FROM fic_nombres f CROSS JOIN generate_series(1, 12) i
    UNION ALL
    SELECT 'doc.demo' || lpad(i::text, 2, '0'), 'DOCENTE', i, 'sin-clave-asignada',
           CASE WHEN i % 2 = 0 THEN f.mujeres[1 + (i * 9 + 4) % 30] ELSE f.hombres[1 + (i * 9 + 4) % 30] END,
           f.apellidos[1 + (i * 7 + 9) % 40] || ' ' || f.apellidos[1 + (i * 19 + 6) % 40]
    FROM fic_nombres f CROSS JOIN generate_series(1, 12) i
) u
JOIN roles r ON r.codigo = u.rol
LEFT JOIN instituciones inst ON inst.codigo_amie = '99D900' || lpad(u.inst_n::text, 2, '0');

UPDATE instituciones inst
SET responsable_id = u.id
FROM usuarios u
WHERE inst.codigo_amie LIKE '99D9%'
  AND u.username = 'resp.demo' || right(inst.codigo_amie, 2);

INSERT INTO docentes (institucion_id, usuario_id, nombres, apellidos, correo, telefono)
SELECT u.institucion_id, u.id, u.nombres, u.apellidos, u.email, '0900000' || lpad((right(u.username, 2)::integer * 10 + 1)::text, 3, '0')
FROM usuarios u
WHERE u.username ~ '^doc\.demo[0-9]{2}$';

INSERT INTO docentes (institucion_id, usuario_id, nombres, apellidos, correo, telefono)
SELECT inst.id,
       NULL,
       CASE WHEN (i + j) % 2 = 0 THEN f.mujeres[1 + (i * 11 + j * 3) % 30] ELSE f.hombres[1 + (i * 11 + j * 3) % 30] END,
       f.apellidos[1 + (i * 5 + j * 7) % 40] || ' ' || f.apellidos[1 + (i * 23 + j * 2) % 40],
       'docente' || lpad(i::text, 2, '0') || CASE j WHEN 2 THEN 'b' ELSE 'c' END || '@demo.tipi.test',
       '0900000' || lpad((i * 10 + j)::text, 3, '0')
FROM fic_nombres f
CROSS JOIN generate_series(1, 12) i
CROSS JOIN generate_series(2, 3) j
JOIN instituciones inst ON inst.codigo_amie = '99D900' || lpad(i::text, 2, '0')
ORDER BY i, j;

CREATE TEMP TABLE fic_institucion ON COMMIT DROP AS
SELECT right(inst.codigo_amie, 2)::integer AS n,
       inst.id AS institucion_id,
       inst.responsable_id AS resp_id,
       d1.usuario_id AS doc_usuario_id,
       d1.id AS docente_1,
       (SELECT d.id FROM docentes d WHERE d.institucion_id = inst.id AND d.correo LIKE '%b@demo.tipi.test') AS docente_2,
       (SELECT d.id FROM docentes d WHERE d.institucion_id = inst.id AND d.correo LIKE '%c@demo.tipi.test') AS docente_3,
       1 + right(inst.codigo_amie, 2)::integer % 2 AS dia
FROM instituciones inst
JOIN docentes d1 ON d1.institucion_id = inst.id AND d1.usuario_id IS NOT NULL
WHERE inst.codigo_amie LIKE '99D9%'
ORDER BY inst.codigo_amie;

INSERT INTO clubes (institucion_id, periodo_id, docente_id, nombre, objetivo, fecha_creacion, dia_semana, hora_inicio,
                    hora_fin, lugar, cupo_maximo)
SELECT fi.institucion_id,
       pe.id,
       CASE c.letra WHEN 'R' THEN fi.docente_1 ELSE fi.docente_2 END,
       CASE c.letra
           WHEN 'R' THEN (ARRAY['Robótica educativa', 'Arduino y electrónica', 'Robots seguidores de línea',
                                'Robótica con mBot', 'Robótica con LEGO SPIKE', 'Sensores y automatización'])[1 + (fi.n - 1) % 6]
           ELSE (ARRAY['Programación con Python', 'Scratch creativo', 'Desarrollo web', 'Videojuegos con Scratch',
                       'Programación con MakeCode', 'JavaScript para principiantes'])[1 + (fi.n - 1) % 6]
       END || ' (demo ' || lpad(fi.n::text, 2, '0') || ')',
       CASE c.letra
           WHEN 'R' THEN 'Desarrollar el pensamiento computacional con retos de robótica educativa (dato ficticio)'
           ELSE 'Resolver problemas cotidianos con programación por bloques y por código (dato ficticio)'
       END,
       p.hoy - 98,
       CASE c.letra WHEN 'R' THEN fi.dia ELSE fi.dia + 2 END,
       TIME '14:00',
       TIME '15:30',
       CASE c.letra WHEN 'R' THEN 'Laboratorio de robótica' ELSE 'Laboratorio de computación' END,
       30
FROM fic_institucion fi
CROSS JOIN fic_parametros p
CROSS JOIN (SELECT id FROM periodos_academicos WHERE nombre = 'Período de demostración (datos ficticios)') pe
CROSS JOIN (VALUES ('R'), ('G')) c(letra)
ORDER BY fi.n, c.letra DESC;

SELECT set_config('tipi.motivo_cambio_estado', 'Apertura del club de demostración (dato ficticio)', true) AS fic_e,
       set_config('tipi.usuario_id', (SELECT id FROM usuarios WHERE username = 'coord.demo')::text, true) AS fic_f \gset

UPDATE clubes c
SET estado = 'ACTIVO'
FROM fic_institucion fi
WHERE c.institucion_id = fi.institucion_id
  AND NOT (fi.n = 11 AND c.docente_id = fi.docente_2);

CREATE TEMP TABLE fic_club ON COMMIT DROP AS
SELECT c.id AS club_id,
       CASE WHEN c.docente_id = fi.docente_1 THEN 'R' ELSE 'G' END AS letra,
       c.dia_semana AS dia,
       fi.n,
       fi.institucion_id
FROM clubes c
JOIN fic_institucion fi ON fi.institucion_id = c.institucion_id;

INSERT INTO cursos (club_id, institucion_id, nombre, descripcion, nivel, modalidad, lugar, fecha_inicio, fecha_fin,
                    duracion_horas, cupo_maximo)
SELECT fc.club_id,
       fc.institucion_id,
       CASE fc.letra WHEN 'R' THEN 'Robótica' ELSE 'Programación' END || ' ' || lower(cu.etiqueta) || ' (demo ' || lpad(fc.n::text, 2, '0') || ')',
       cu.descripcion,
       cu.nivel,
       'PRESENCIAL',
       CASE fc.letra WHEN 'R' THEN 'Laboratorio de robótica' ELSE 'Laboratorio de computación' END,
       p.hoy + CASE WHEN fc.n = 11 AND fc.letra = 'G' THEN cu.inicio_planificado ELSE cu.inicio END,
       p.hoy + CASE WHEN fc.n = 11 AND fc.letra = 'G' THEN cu.fin_planificado ELSE cu.fin END,
       cu.horas,
       20
FROM fic_club fc
CROSS JOIN fic_parametros p
CROSS JOIN (VALUES
    ('PRINCIPIANTE', 'Principiante', 'Primeros pasos con secuencias, ciclos y condicionales (dato ficticio)', -98, -14, 7, 35, 24),
    ('INTERMEDIO', 'Intermedio', 'Sensores, variables y estructuras de control (dato ficticio)', -56, 42, 42, 80, 30),
    ('AVANZADO', 'Avanzado', 'Proyecto integrador para competencias (dato ficticio)', 14, 98, 84, 105, 30)
) cu(nivel, etiqueta, descripcion, inicio, fin, inicio_planificado, fin_planificado, horas)
ORDER BY fc.club_id, cu.inicio;

CREATE TEMP TABLE fic_curso ON COMMIT DROP AS
SELECT cu.id AS curso_id, left(cu.nivel, 1) AS nivel_codigo, fc.*
FROM cursos cu
JOIN fic_club fc ON fc.club_id = cu.club_id;

INSERT INTO horarios (curso_id, dia_semana, hora_inicio, hora_fin, tipo_sesion)
SELECT fcu.curso_id,
       CASE fcu.nivel_codigo WHEN 'A' THEN fcu.dia + 1 ELSE fcu.dia END,
       CASE fcu.nivel_codigo WHEN 'I' THEN TIME '16:00' ELSE TIME '14:00' END,
       CASE fcu.nivel_codigo WHEN 'I' THEN TIME '17:30' ELSE TIME '15:30' END,
       'PRESENCIAL'
FROM fic_curso fcu
ORDER BY fcu.curso_id;

SELECT set_config('tipi.motivo_cambio_estado', 'Inicio del curso de demostración (dato ficticio)', true) AS fic_g \gset

UPDATE cursos cu
SET estado = 'EN_CURSO'
FROM fic_curso fcu
WHERE cu.id = fcu.curso_id
  AND fcu.nivel_codigo IN ('P', 'I')
  AND NOT (fcu.n = 11 AND fcu.letra = 'G');

CREATE TEMP TABLE fic_alumno ON COMMIT DROP AS
SELECT (g - 1) / 40 + 1 AS n,
       (g - 1) % 40 + 1 AS k,
       random() < 0.5 AS mujer,
       1 + floor(random() * 30)::integer AS nombre_1,
       1 + floor(random() * 30)::integer AS nombre_2,
       random() < 0.6 AS dos_nombres,
       1 + floor(random() * 40)::integer AS apellido_1,
       1 + floor(random() * 40)::integer AS apellido_2,
       1 + floor(random() * 40)::integer AS apellido_rep,
       1 + floor(random() * 30)::integer AS nombre_rep,
       random() < 0.5 AS madre,
       (ARRAY['EGB_5', 'EGB_6', 'EGB_7', 'EGB_8', 'EGB_9', 'EGB_10', 'BGU_1', 'BGU_2'])[1 + floor(random() * 8)::integer] AS curso
FROM generate_series(1, 480) g;

INSERT INTO estudiantes (nombres, apellidos, institucion_id, curso)
SELECT CASE WHEN a.mujer THEN f.mujeres[a.nombre_1] ELSE f.hombres[a.nombre_1] END
           || CASE WHEN a.dos_nombres AND a.nombre_2 <> a.nombre_1
                   THEN ' ' || CASE WHEN a.mujer THEN f.mujeres[a.nombre_2] ELSE f.hombres[a.nombre_2] END
                   ELSE '' END,
       f.apellidos[a.apellido_1] || ' ' || f.apellidos[a.apellido_2],
       fi.institucion_id,
       a.curso
FROM fic_alumno a
JOIN fic_institucion fi ON fi.n = a.n
CROSS JOIN fic_nombres f
ORDER BY a.n, a.k;

CREATE TEMP TABLE fic_estudiante ON COMMIT DROP AS
SELECT e.id AS estudiante_id,
       fi.n,
       row_number() OVER (PARTITION BY fi.n ORDER BY e.id)::integer AS k
FROM estudiantes e
JOIN fic_institucion fi ON fi.institucion_id = e.institucion_id;

INSERT INTO autorizaciones_estudiante (estudiante_id, tipo)
SELECT fe.estudiante_id, t.tipo
FROM fic_estudiante fe
CROSS JOIN (VALUES ('PARTICIPACION'), ('USO_IMAGEN')) t(tipo)
ORDER BY fe.estudiante_id, t.tipo;

SELECT 'AUTORIZACION', fe.n, fe.estudiante_id, t.tipo,
       CASE
           WHEN t.tipo = 'PARTICIPACION' AND fe.k = 39 THEN 'NO_OTORGADA'
           WHEN t.tipo = 'PARTICIPACION' AND fe.k IN (37, 38) THEN 'PENDIENTE'
           WHEN t.tipo = 'PARTICIPACION' THEN 'OTORGADA'
           WHEN fe.k IN (7, 19, 31) THEN 'NO_OTORGADA'
           WHEN fe.k >= 37 THEN 'PENDIENTE'
           ELSE 'OTORGADA'
       END,
       p.hoy - 96,
       CASE WHEN a.madre THEN f.mujeres[a.nombre_rep] ELSE f.hombres[a.nombre_rep] END,
       f.apellidos[a.apellido_1] || ' ' || f.apellidos[a.apellido_rep],
       CASE WHEN fe.k % 13 = 0 THEN 'TUTOR_LEGAL' WHEN fe.k % 11 = 0 THEN 'ABUELO' WHEN a.madre THEN 'MADRE' ELSE 'PADRE' END,
       '02000' || lpad((fe.n * 100 + fe.k)::text, 4, '0'),
       'representante.' || lpad(fe.n::text, 2, '0') || '.' || lpad(fe.k::text, 2, '0') || '@demo.tipi.test',
       CASE
           WHEN t.tipo = 'PARTICIPACION' AND fe.k = 39 THEN 'El representante no autoriza la participación (dato ficticio)'
           WHEN t.tipo = 'USO_IMAGEN' AND fe.k IN (7, 19, 31) THEN 'El representante no autoriza el uso de la imagen (dato ficticio)'
           ELSE 'Autorización firmada por el representante (dato ficticio)'
       END,
       CASE WHEN fe.k % 5 = 0 THEN 'png' ELSE 'pdf' END
FROM fic_estudiante fe
JOIN fic_alumno a ON a.n = fe.n AND a.k = fe.k
CROSS JOIN fic_nombres f
CROSS JOIN fic_parametros p
CROSS JOIN (VALUES ('PARTICIPACION'), ('USO_IMAGEN')) t(tipo)
ORDER BY fe.n, fe.k, t.tipo;

\endif

\if :etapa_2

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM periodos_academicos WHERE nombre = 'Período de demostración (datos ficticios)' AND activo) THEN
        RAISE EXCEPTION 'No hay un período de demostración activo; ejecute primero la etapa 1';
    END IF;
    IF EXISTS (SELECT 1 FROM inscripciones i JOIN instituciones inst ON inst.id = i.institucion_id WHERE inst.codigo_amie LIKE '99D9%') THEN
        RAISE EXCEPTION 'La etapa 2 ya se ejecutó: las instituciones ficticias ya tienen inscripciones';
    END IF;
    IF (SELECT count(*) FROM autorizaciones_estudiante a
        JOIN estudiantes e ON e.id = a.estudiante_id
        JOIN instituciones inst ON inst.id = e.institucion_id
        WHERE inst.codigo_amie LIKE '99D9%' AND a.tipo = 'PARTICIPACION' AND a.estado = 'OTORGADA') < 444 THEN
        RAISE EXCEPTION 'Faltan autorizaciones de participación otorgadas; ejecute antes el cargador con la orden autorizaciones';
    END IF;
END $$;

CREATE TEMP TABLE fic_parametros ON COMMIT DROP AS
SELECT fn_hoy_guayaquil() AS hoy,
       (SELECT id FROM usuarios WHERE username = 'coord.demo') AS coord_id;

CREATE TEMP TABLE fic_institucion ON COMMIT DROP AS
SELECT right(inst.codigo_amie, 2)::integer AS n,
       inst.id AS institucion_id,
       inst.responsable_id AS resp_id,
       d1.usuario_id AS doc_usuario_id,
       d1.id AS docente_1,
       (SELECT d.id FROM docentes d WHERE d.institucion_id = inst.id AND d.correo LIKE '%b@demo.tipi.test') AS docente_2,
       (SELECT d.id FROM docentes d WHERE d.institucion_id = inst.id AND d.correo LIKE '%c@demo.tipi.test') AS docente_3
FROM instituciones inst
JOIN docentes d1 ON d1.institucion_id = inst.id AND d1.usuario_id IS NOT NULL
WHERE inst.codigo_amie LIKE '99D9%'
ORDER BY inst.codigo_amie;

CREATE TEMP TABLE fic_club ON COMMIT DROP AS
SELECT c.id AS club_id,
       c.periodo_id,
       c.estado,
       CASE WHEN c.docente_id = fi.docente_1 THEN 'R' ELSE 'G' END AS letra,
       c.docente_id,
       c.dia_semana AS dia,
       CASE WHEN c.docente_id = fi.docente_1 THEN fi.doc_usuario_id ELSE fi.resp_id END AS autor_id,
       fi.n,
       fi.institucion_id,
       fi.resp_id,
       fi.doc_usuario_id
FROM clubes c
JOIN fic_institucion fi ON fi.institucion_id = c.institucion_id;

CREATE TEMP TABLE fic_curso ON COMMIT DROP AS
SELECT cu.id AS curso_id, left(cu.nivel, 1) AS nivel_codigo, cu.nivel, cu.fecha_inicio, cu.fecha_fin, fc.*
FROM cursos cu
JOIN fic_club fc ON fc.club_id = cu.club_id;

CREATE TEMP TABLE fic_estudiante ON COMMIT DROP AS
SELECT e.id AS estudiante_id,
       fi.n,
       fi.institucion_id,
       row_number() OVER (PARTITION BY fi.n ORDER BY e.id)::integer AS k
FROM estudiantes e
JOIN fic_institucion fi ON fi.institucion_id = e.institucion_id;

SELECT set_config('tipi.usuario_id', (SELECT coord_id FROM fic_parametros)::text, true) AS fic_a,
       set_config('tipi.motivo_cambio_estado', 'Cambio de estado de la demostración (dato ficticio)', true) AS fic_b \gset

INSERT INTO inscripciones (estudiante_id, club_id, institucion_id, periodo_id, fecha_ingreso)
SELECT fe.estudiante_id, fc.club_id, fc.institucion_id, fc.periodo_id, p.hoy - 95
FROM fic_estudiante fe
JOIN fic_club fc ON fc.n = fe.n
CROSS JOIN fic_parametros p
WHERE fc.estado = 'ACTIVO'
  AND ((fc.letra = 'R' AND fe.k BETWEEN 1 AND 20) OR (fc.letra = 'G' AND fe.k BETWEEN 17 AND 32))
ORDER BY fc.club_id, fe.k;

INSERT INTO inscripciones_curso (estudiante_id, curso_id, club_id, fecha_ingreso)
SELECT fe.estudiante_id, fcu.curso_id, fcu.club_id, p.hoy + CASE fcu.nivel_codigo WHEN 'P' THEN -95 ELSE -56 END
FROM fic_curso fcu
JOIN fic_estudiante fe ON fe.n = fcu.n
CROSS JOIN fic_parametros p
WHERE fcu.estado = 'ACTIVO'
  AND ((fcu.letra = 'R' AND fcu.nivel_codigo = 'P' AND fe.k BETWEEN 1 AND 12)
    OR (fcu.letra = 'R' AND fcu.nivel_codigo = 'I' AND fe.k BETWEEN 1 AND 10)
    OR (fcu.letra = 'G' AND fcu.nivel_codigo = 'P' AND fe.k BETWEEN 17 AND 28)
    OR (fcu.letra = 'G' AND fcu.nivel_codigo = 'I' AND fe.k BETWEEN 17 AND 26))
ORDER BY fcu.curso_id, fe.k;

SELECT set_config('tipi.motivo_cambio_estado', 'Cierre del curso de demostración (dato ficticio)', true) AS fic_c \gset

UPDATE cursos cu
SET estado = 'FINALIZADO'
FROM fic_curso fcu
WHERE cu.id = fcu.curso_id
  AND fcu.nivel_codigo = 'P'
  AND fcu.estado = 'ACTIVO';

UPDATE inscripciones_curso ic
SET estado = 'FINALIZADA',
    fecha_fin = p.hoy - 14,
    resultado = CASE WHEN fe.k IN (5, 11, 25) THEN 'NO_APROBADO' ELSE 'APROBADO' END
FROM fic_curso fcu
JOIN fic_estudiante fe ON fe.n = fcu.n
CROSS JOIN fic_parametros p
WHERE ic.curso_id = fcu.curso_id
  AND ic.estudiante_id = fe.estudiante_id
  AND fcu.nivel_codigo = 'P';

INSERT INTO solicitudes_retiro (inscripcion_id, institucion_id, motivo, solicitado_por, fecha_solicitud)
SELECT i.id,
       fc.institucion_id,
       CASE fe.k
           WHEN 10 THEN 'Cambio de horario de transporte escolar (dato ficticio)'
           WHEN 12 THEN 'La familia reconsidera la salida del club (dato ficticio)'
           WHEN 13 THEN 'Dificultad para asistir los días del club (dato ficticio)'
           WHEN 14 THEN 'Se incorpora a otra actividad extracurricular (dato ficticio)'
           ELSE 'Cambio de domicilio de la familia (dato ficticio)'
       END,
       fc.doc_usuario_id,
       ((p.hoy - CASE fe.k WHEN 10 THEN 24 WHEN 16 THEN 33 WHEN 13 THEN 20 WHEN 12 THEN 12 ELSE 3 END) + TIME '09:30') AT TIME ZONE 'America/Guayaquil'
FROM fic_club fc
JOIN fic_estudiante fe ON fe.n = fc.n AND fe.k IN (10, 12, 13, 14, 16)
JOIN inscripciones i ON i.club_id = fc.club_id AND i.estudiante_id = fe.estudiante_id
CROSS JOIN fic_parametros p
WHERE fc.letra = 'R'
ORDER BY fc.n, fe.k;

CREATE TEMP TABLE fic_retiro ON COMMIT DROP AS
SELECT sr.id AS retiro_id, sr.inscripcion_id, fe.k, fe.estudiante_id, fc.club_id, fc.resp_id, fc.n
FROM solicitudes_retiro sr
JOIN inscripciones i ON i.id = sr.inscripcion_id
JOIN fic_club fc ON fc.club_id = i.club_id
JOIN fic_estudiante fe ON fe.estudiante_id = i.estudiante_id;

UPDATE inscripciones_curso ic
SET estado = 'RETIRADA', fecha_fin = p.hoy - 21
FROM fic_retiro r
JOIN fic_curso fcu ON fcu.club_id = r.club_id AND fcu.nivel_codigo = 'I'
CROSS JOIN fic_parametros p
WHERE r.k = 10
  AND ic.curso_id = fcu.curso_id
  AND ic.estudiante_id = r.estudiante_id;

INSERT INTO solicitudes_retiro_cursos (solicitud_retiro_id, inscripcion_curso_id, fecha_fin)
SELECT r.retiro_id, ic.id, ic.fecha_fin
FROM fic_retiro r
JOIN fic_curso fcu ON fcu.club_id = r.club_id AND fcu.nivel_codigo = 'I'
JOIN inscripciones_curso ic ON ic.curso_id = fcu.curso_id AND ic.estudiante_id = r.estudiante_id
WHERE r.k = 10;

UPDATE inscripciones i
SET estado = 'RETIRADA', fecha_retiro = p.hoy - CASE r.k WHEN 10 THEN 21 ELSE 30 END
FROM fic_retiro r
CROSS JOIN fic_parametros p
WHERE i.id = r.inscripcion_id
  AND r.k IN (10, 16);

UPDATE solicitudes_retiro sr
SET estado = 'APROBADA',
    resuelto_por = r.resp_id,
    fecha_resolucion = ((p.hoy - CASE r.k WHEN 10 THEN 21 ELSE 30 END) + TIME '11:00') AT TIME ZONE 'America/Guayaquil',
    fecha_retiro = p.hoy - CASE r.k WHEN 10 THEN 21 ELSE 30 END,
    observacion_resolucion = 'Retiro aprobado con el representante (dato ficticio)'
FROM fic_retiro r
CROSS JOIN fic_parametros p
WHERE sr.id = r.retiro_id
  AND r.k IN (10, 16);

UPDATE solicitudes_retiro sr
SET estado = 'RECHAZADA',
    resuelto_por = r.resp_id,
    fecha_resolucion = ((p.hoy - 18) + TIME '11:00') AT TIME ZONE 'America/Guayaquil',
    observacion_resolucion = 'Se acordó un horario alterno con el docente (dato ficticio)'
FROM fic_retiro r
CROSS JOIN fic_parametros p
WHERE sr.id = r.retiro_id
  AND r.k = 13;

UPDATE solicitudes_retiro sr
SET estado = 'CANCELADA',
    resuelto_por = r.resp_id,
    fecha_resolucion = ((p.hoy - 10) + TIME '11:00') AT TIME ZONE 'America/Guayaquil',
    observacion_resolucion = 'El representante desistió del retiro (dato ficticio)'
FROM fic_retiro r
CROSS JOIN fic_parametros p
WHERE sr.id = r.retiro_id
  AND r.k = 12;

UPDATE estudiantes e
SET estado = 'RETIRADO'
FROM fic_estudiante fe
WHERE e.id = fe.estudiante_id
  AND fe.k = 16;

INSERT INTO solicitudes_inscripcion (estudiante_id, institucion_id, club_id, curso_id, nivel, experiencia_previa,
                                     conocimientos, motivacion, solicitado_por, fecha_solicitud)
SELECT fe.estudiante_id,
       fc.institucion_id,
       fc.club_id,
       CASE WHEN s.curso_nivel IS NULL THEN NULL
            ELSE (SELECT fcu.curso_id FROM fic_curso fcu WHERE fcu.club_id = fc.club_id AND fcu.nivel_codigo = s.curso_nivel) END,
       s.nivel,
       CASE WHEN s.nivel = 'AVANZADO' THEN 'Participó en una feria escolar de ciencias con un prototipo (dato ficticio)' END,
       CASE WHEN s.nivel IN ('INTERMEDIO', 'AVANZADO') THEN 'Programación por bloques y uso básico de sensores (dato ficticio)' END,
       'Quiere aprender a construir y programar proyectos con sus compañeros (dato ficticio)',
       fc.doc_usuario_id,
       ((p.hoy - s.dias) + TIME '10:00') AT TIME ZONE 'America/Guayaquil'
FROM (VALUES
    (33, 'R', 'PRINCIPIANTE', NULL, 45),
    (34, 'R', 'INTERMEDIO', 'I', 45),
    (35, 'R', 'AVANZADO', NULL, 45),
    (36, 'R', 'PRINCIPIANTE', NULL, 45),
    (37, 'R', 'PRINCIPIANTE', NULL, 4),
    (38, 'G', 'INTERMEDIO', NULL, 2),
    (1, 'G', 'AVANZADO', 'A', 6),
    (2, 'G', 'PRINCIPIANTE', NULL, 25),
    (3, 'G', 'INTERMEDIO', NULL, 15)
) s(k, letra, nivel, curso_nivel, dias)
JOIN fic_club fc ON fc.letra = s.letra
JOIN fic_estudiante fe ON fe.n = fc.n AND fe.k = s.k
CROSS JOIN fic_parametros p
WHERE fc.estado IN ('ACTIVO', 'PLANIFICADO')
ORDER BY fc.n, s.dias DESC, s.k;

CREATE TEMP TABLE fic_solicitud ON COMMIT DROP AS
SELECT si.id AS solicitud_id, si.estudiante_id, si.club_id, fe.k, fc.resp_id, fc.letra, fc.n
FROM solicitudes_inscripcion si
JOIN fic_club fc ON fc.club_id = si.club_id
JOIN fic_estudiante fe ON fe.estudiante_id = si.estudiante_id;

UPDATE solicitudes_inscripcion si
SET estado = 'EN_REVISION',
    revisado_por = s.resp_id,
    fecha_revision = ((p.hoy - CASE WHEN s.k BETWEEN 33 AND 36 THEN 43 WHEN s.k = 1 THEN 5 ELSE 24 END) + TIME '15:00') AT TIME ZONE 'America/Guayaquil'
FROM fic_solicitud s
CROSS JOIN fic_parametros p
WHERE si.id = s.solicitud_id
  AND (s.k BETWEEN 33 AND 36 OR (s.letra = 'G' AND s.k IN (1, 2)));

INSERT INTO inscripciones (estudiante_id, club_id, institucion_id, periodo_id, fecha_ingreso)
SELECT s.estudiante_id, s.club_id, fc.institucion_id, fc.periodo_id, p.hoy - 40
FROM fic_solicitud s
JOIN fic_club fc ON fc.club_id = s.club_id
CROSS JOIN fic_parametros p
WHERE s.k BETWEEN 33 AND 36
ORDER BY s.club_id, s.k;

INSERT INTO inscripciones_curso (estudiante_id, curso_id, club_id, fecha_ingreso)
SELECT s.estudiante_id, fcu.curso_id, s.club_id, p.hoy - 40
FROM fic_solicitud s
JOIN fic_curso fcu ON fcu.club_id = s.club_id AND fcu.nivel_codigo = 'I'
CROSS JOIN fic_parametros p
WHERE s.k = 34;

UPDATE solicitudes_inscripcion si
SET estado = 'APROBADA',
    resuelto_por = s.resp_id,
    fecha_resolucion = ((p.hoy - 40) + TIME '09:00') AT TIME ZONE 'America/Guayaquil',
    nivel_asignado = si.nivel,
    inscripcion_id = i.id,
    curso_asignado_id = ic.curso_id,
    inscripcion_curso_id = ic.id,
    observacion_resolucion = 'Cumple con el perfil del club (dato ficticio)'
FROM fic_solicitud s
JOIN inscripciones i ON i.club_id = s.club_id AND i.estudiante_id = s.estudiante_id
LEFT JOIN fic_curso fcu ON fcu.club_id = s.club_id AND fcu.nivel_codigo = 'I' AND s.k = 34
LEFT JOIN inscripciones_curso ic ON ic.curso_id = fcu.curso_id AND ic.estudiante_id = s.estudiante_id
CROSS JOIN fic_parametros p
WHERE si.id = s.solicitud_id
  AND s.k BETWEEN 33 AND 36;

UPDATE solicitudes_inscripcion si
SET estado = 'RECHAZADA',
    resuelto_por = s.resp_id,
    fecha_resolucion = ((p.hoy - 22) + TIME '09:00') AT TIME ZONE 'America/Guayaquil',
    observacion_resolucion = 'El club alcanzó el número de integrantes previsto para el nivel (dato ficticio)'
FROM fic_solicitud s
CROSS JOIN fic_parametros p
WHERE si.id = s.solicitud_id
  AND s.letra = 'G'
  AND s.k = 2;

UPDATE solicitudes_inscripcion si
SET estado = 'CANCELADA',
    resuelto_por = s.resp_id,
    fecha_resolucion = ((p.hoy - 12) + TIME '09:00') AT TIME ZONE 'America/Guayaquil',
    observacion_resolucion = 'El representante retiró la solicitud (dato ficticio)'
FROM fic_solicitud s
CROSS JOIN fic_parametros p
WHERE si.id = s.solicitud_id
  AND s.letra = 'G'
  AND s.k = 3;

CREATE TEMP TABLE fic_sesion ON COMMIT DROP AS
SELECT fc.club_id,
       fc.n,
       fc.letra,
       fc.institucion_id,
       fc.docente_id,
       fc.autor_id,
       fc.resp_id,
       s.semana,
       u.ultima + 7 * s.semana AS fecha,
       CASE
           WHEN s.semana > 0 THEN 'FUTURA'
           WHEN fc.n = 12 AND fc.letra = 'G' AND s.semana IN (-5) THEN 'CANCELADA'
           WHEN fc.n = 12 AND fc.letra = 'G' THEN 'EJECUTADA'
           WHEN s.semana = 0 AND fc.n % 3 = 0 THEN 'PENDIENTE'
           WHEN s.semana = -2 AND fc.n % 4 = 1 THEN 'PENDIENTE'
           WHEN s.semana = -5 AND fc.n % 2 = 0 THEN 'CANCELADA'
           ELSE 'EJECUTADA'
       END AS destino,
       s.semana = -7 AND fc.n % 2 = 1 AND NOT (fc.n = 12 AND fc.letra = 'G') AS reprogramada,
       (ARRAY['Bienvenida y normas del club', 'Algoritmos y diagramas de flujo', 'Secuencias y ciclos',
              'Condicionales y decisiones', 'Variables y contadores', 'Sensores y entradas', 'Motores y salidas',
              'Depuración de programas', 'Retos por equipos', 'Diseño del proyecto', 'Prototipo del proyecto',
              'Pruebas y mejoras', 'Ensayo de presentación', 'Presentación de resultados'])[12 + s.semana] AS tema
FROM fic_club fc
CROSS JOIN fic_parametros p
CROSS JOIN LATERAL (
    SELECT max(d)::date AS ultima
    FROM generate_series(p.hoy - 7, p.hoy - 1, INTERVAL '1 day') d
    WHERE extract(isodow FROM d) = fc.dia
) u
CROSS JOIN LATERAL generate_series(-11, CASE WHEN fc.n = 12 AND fc.letra = 'G' THEN 0 ELSE 2 END) s(semana)
WHERE fc.estado = 'ACTIVO';

INSERT INTO actividades (club_id, institucion_id, responsable_id, fecha, hora_inicio, hora_fin, tema, objetivo, descripcion,
                         lugar, creado_por, created_at)
SELECT fs.club_id,
       fs.institucion_id,
       fs.docente_id,
       fs.fecha,
       TIME '14:00',
       TIME '15:30',
       fs.tema || ' (demo)',
       'Aplicar los contenidos de la sesión en un reto práctico por equipos (dato ficticio)',
       'Sesión semanal del club con práctica guiada y reto final (dato ficticio)',
       CASE fs.letra WHEN 'R' THEN 'Laboratorio de robótica' ELSE 'Laboratorio de computación' END,
       fs.autor_id,
       ((fs.fecha - 10) + TIME '08:00') AT TIME ZONE 'America/Guayaquil'
FROM fic_sesion fs
ORDER BY fs.club_id, fs.fecha;

CREATE TEMP TABLE fic_actividad ON COMMIT DROP AS
SELECT a.id AS actividad_id, fs.*
FROM actividades a
JOIN fic_sesion fs ON fs.club_id = a.club_id AND fs.fecha = a.fecha;

DO $$
DECLARE
    r RECORD;
BEGIN
    PERFORM set_config('tipi.motivo_reprogramacion', 'Se cruzó con un acto cívico de la institución (dato ficticio)', true);
    FOR r IN SELECT actividad_id, resp_id FROM fic_actividad WHERE reprogramada ORDER BY actividad_id LOOP
        PERFORM set_config('tipi.usuario_id', r.resp_id::text, true);
        UPDATE actividades SET fecha = fecha + 1, actualizado_en = now() WHERE id = r.actividad_id;
    END LOOP;
    PERFORM set_config('tipi.usuario_id', (SELECT coord_id FROM fic_parametros)::text, true);
END $$;

UPDATE fic_actividad fa
SET fecha = a.fecha
FROM actividades a
WHERE a.id = fa.actividad_id;

INSERT INTO actividad_contenidos (actividad_id, contenido_id)
SELECT fa.actividad_id, cc.id
FROM fic_actividad fa
JOIN catalogo_contenidos cc ON cc.activo AND cc.nombre = ANY (
    CASE
        WHEN fa.letra = 'R' AND fa.n % 3 = 1 THEN ARRAY['mBlock', 'Kit Makeblock (mBot)', 'Programación por bloques']
        WHEN fa.letra = 'R' AND fa.n % 3 = 2 THEN ARRAY['Arduino IDE', 'Placa Arduino UNO', 'C++ para Arduino']
        WHEN fa.letra = 'R' THEN ARRAY['LEGO Education SPIKE', 'Kit LEGO', 'Sensor ultrasónico']
        WHEN fa.n % 3 = 1 THEN ARRAY['Thonny', 'Python']
        WHEN fa.n % 3 = 2 THEN ARRAY['Scratch', 'Programación por bloques']
        ELSE ARRAY['MakeCode', 'JavaScript']
    END)
WHERE fa.destino <> 'CANCELADA'
ORDER BY fa.actividad_id, cc.id;

UPDATE actividades a
SET estado = 'EJECUTADA',
    resumen_ejecucion = 'Se cumplió la sesión con el reto previsto y la participación del grupo (dato ficticio)',
    observaciones = CASE WHEN fa.semana % 4 = 0 THEN 'Se reforzó el tema con ejercicios adicionales (dato ficticio)' END,
    ejecutada_por = fa.autor_id,
    fecha_registro_ejecucion = CASE
        WHEN fa.semana IN (-3, -9) THEN ((a.fecha + 5) + TIME '18:00') AT TIME ZONE 'America/Guayaquil'
        ELSE (a.fecha + a.hora_fin + INTERVAL '40 minutes') AT TIME ZONE 'America/Guayaquil'
    END,
    actualizado_en = now()
FROM fic_actividad fa
WHERE a.id = fa.actividad_id
  AND fa.destino = 'EJECUTADA';

UPDATE actividades a
SET estado = 'CANCELADA',
    motivo_cancelacion = 'Suspensión de clases por jornada institucional (dato ficticio)',
    cancelada_por = fa.resp_id,
    fecha_cancelacion = ((a.fecha - 1) + TIME '16:00') AT TIME ZONE 'America/Guayaquil',
    actualizado_en = now()
FROM fic_actividad fa
WHERE a.id = fa.actividad_id
  AND fa.destino = 'CANCELADA';

INSERT INTO asistencias (actividad_id, club_id, estudiante_id, inscripcion_id, estado, observacion, registrado_por, fecha_registro)
SELECT fa.actividad_id,
       fa.club_id,
       i.estudiante_id,
       i.id,
       CASE
           WHEN (fe.k * 7 + fa.semana * 3) % 20 < 15 THEN 'PRESENTE'
           WHEN (fe.k * 7 + fa.semana * 3) % 20 < 17 THEN 'ATRASADO'
           WHEN (fe.k * 7 + fa.semana * 3) % 20 < 19 THEN 'AUSENTE'
           ELSE 'JUSTIFICADO'
       END,
       CASE WHEN (fe.k * 7 + fa.semana * 3) % 20 = 19 THEN 'Cita médica justificada por el representante (dato ficticio)' END,
       fa.autor_id,
       (fa.fecha + TIME '15:40') AT TIME ZONE 'America/Guayaquil'
FROM fic_actividad fa
JOIN inscripciones i ON i.club_id = fa.club_id
    AND i.fecha_ingreso <= fa.fecha
    AND (i.fecha_retiro IS NULL OR i.fecha_retiro > fa.fecha)
JOIN fic_estudiante fe ON fe.estudiante_id = i.estudiante_id
WHERE fa.destino = 'EJECUTADA'
ORDER BY fa.actividad_id, i.id;

UPDATE asistencias s
SET estado = 'JUSTIFICADO',
    observacion = 'Presentó el certificado médico al día siguiente (dato ficticio)',
    corregido_por = x.resp_id,
    fecha_correccion = least(s.fecha_registro + INTERVAL '2 days', now()),
    motivo_correccion = 'Corrección por justificación tardía del representante (dato ficticio)'
FROM (
    SELECT DISTINCT ON (fa.club_id, fa.semana) s2.id, fa.resp_id
    FROM asistencias s2
    JOIN fic_actividad fa ON fa.actividad_id = s2.actividad_id
    WHERE s2.estado = 'AUSENTE'
      AND fa.semana IN (-4, -8)
    ORDER BY fa.club_id, fa.semana, s2.id
) x
WHERE s.id = x.id;

INSERT INTO competencias (nombre, organizador, sitio_web)
VALUES ('Desafío de Robótica de Demostración (datos ficticios)', 'Organización ficticia de demostración', 'https://demo.tipi.test/desafio-robotica'),
       ('Olimpiada de Programación de Demostración (datos ficticios)', 'Organización ficticia de demostración', 'https://demo.tipi.test/olimpiada-programacion'),
       ('Feria Tecnológica de Demostración (datos ficticios)', 'Organización ficticia de demostración', NULL);

INSERT INTO ediciones_competencia (competencia_id, nombre, anio, fecha_inicio, fecha_fin, sede)
SELECT c.id, e.nombre, extract(year FROM p.hoy + e.inicio)::smallint, p.hoy + e.inicio, p.hoy + e.inicio + 1, e.sede
FROM fic_parametros p
CROSS JOIN (VALUES
    ('Desafío de Robótica de Demostración (datos ficticios)', 'Edición de demostración', -30, 'Coliseo ficticio de Guayaquil'),
    ('Olimpiada de Programación de Demostración (datos ficticios)', 'Edición de demostración', -10, 'Auditorio ficticio de Durán'),
    ('Feria Tecnológica de Demostración (datos ficticios)', 'Edición de demostración', 40, 'Centro de convenciones ficticio')
) e(competencia, nombre, inicio, sede)
JOIN competencias c ON c.nombre = e.competencia;

INSERT INTO categorias_competencia (competencia_id, nivel, nombre, descripcion)
SELECT c.id, k.nivel, k.nombre, k.descripcion
FROM competencias c
CROSS JOIN (VALUES
    ('BASICA', 'Categoría básica', 'Equipos de educación general básica (dato ficticio)'),
    ('AVANZADA', 'Categoría avanzada', 'Equipos de bachillerato (dato ficticio)')
) k(nivel, nombre, descripcion)
WHERE c.nombre LIKE '%(datos ficticios)'
ORDER BY c.id, k.nivel DESC;

CREATE TEMP TABLE fic_categoria ON COMMIT DROP AS
SELECT c.id AS competencia_id, e.id AS edicion_id, cat.id AS categoria_id, cat.nivel,
       CASE WHEN c.nombre LIKE 'Desafío%' THEN 1 WHEN c.nombre LIKE 'Olimpiada%' THEN 2 ELSE 3 END AS numero
FROM competencias c
JOIN ediciones_competencia e ON e.competencia_id = c.id
JOIN categorias_competencia cat ON cat.competencia_id = c.id
WHERE c.nombre LIKE '%(datos ficticios)';

INSERT INTO participaciones_competencia (estudiante_id, institucion_id, club_id, competencia_id, edicion_id, categoria_id,
                                         inscripcion_id, equipo_nombre, puesto, reconocimiento, observaciones, registrado_por)
SELECT fe.estudiante_id,
       fc.institucion_id,
       fc.club_id,
       cat.competencia_id,
       cat.edicion_id,
       cat.categoria_id,
       i.id,
       x.equipo || ' ' || lpad(fc.n::text, 2, '0'),
       CASE WHEN x.con_resultado AND fc.n <= 3 THEN fc.n END,
       CASE WHEN x.con_resultado AND fc.n = 4 THEN 'Mención al mejor diseño (dato ficticio)' END,
       'Participación de demostración (dato ficticio)',
       fc.resp_id
FROM (VALUES
    (1, 'BASICA', 'R', 3, 'Equipo Rayo', true),
    (1, 'BASICA', 'R', 4, 'Equipo Rayo', true),
    (1, 'AVANZADA', 'R', 5, 'Equipo Titán', false),
    (2, 'BASICA', 'G', 21, 'Equipo Código', true),
    (2, 'BASICA', 'G', 22, 'Equipo Código', true),
    (3, 'BASICA', 'R', 6, 'Equipo Feria', false)
) x(numero, nivel, letra, k, equipo, con_resultado)
JOIN fic_categoria cat ON cat.numero = x.numero AND cat.nivel = x.nivel
JOIN fic_club fc ON fc.letra = x.letra AND fc.estado = 'ACTIVO'
JOIN fic_estudiante fe ON fe.n = fc.n AND fe.k = x.k
JOIN inscripciones i ON i.club_id = fc.club_id AND i.estudiante_id = fe.estudiante_id AND i.estado = 'ACTIVA'
WHERE (x.numero <> 1 OR x.nivel <> 'AVANZADA' OR fc.n % 2 = 1)
  AND (x.numero <> 3 OR fc.n <= 4)
ORDER BY x.numero, fc.n, x.k;

INSERT INTO proyectos (club_id, institucion_id, docente_id, tipo, titulo, objetivo, descripcion, fecha_inicio,
                       fecha_fin_prevista, creado_por)
SELECT fc.club_id,
       fc.institucion_id,
       fc.docente_id,
       CASE WHEN fc.letra = 'R' THEN 'PROTOTIPO' WHEN x.orden = 3 THEN 'OTRO' ELSE 'SOFTWARE' END,
       CASE
           WHEN fc.letra = 'R' AND x.orden = 1 THEN 'Robot clasificador de residuos'
           WHEN fc.letra = 'R' AND x.orden = 2 THEN 'Semáforo inteligente para la escuela'
           WHEN fc.letra = 'R' THEN 'Brazo robótico de cartón'
           WHEN x.orden = 1 THEN 'Juego educativo de matemáticas'
           WHEN x.orden = 2 THEN 'Página web del club'
           ELSE 'Encuesta digital de hábitos de lectura'
       END || ' (demo ' || lpad(fc.n::text, 2, '0') || ')',
       'Aplicar lo aprendido en el club a un problema de la comunidad educativa (dato ficticio)',
       'Proyecto de demostración con datos ficticios',
       p.hoy - CASE x.orden WHEN 1 THEN 60 WHEN 2 THEN 75 ELSE 50 END,
       p.hoy + CASE x.orden WHEN 1 THEN 60 ELSE 30 END,
       fc.autor_id
FROM fic_club fc
CROSS JOIN fic_parametros p
CROSS JOIN (VALUES (1), (2), (3)) x(orden)
WHERE fc.estado = 'ACTIVO'
  AND (x.orden = 1 OR (x.orden = 2 AND (fc.letra = 'R' OR fc.n % 2 = 0)) OR (x.orden = 3 AND fc.n % 3 = 0))
ORDER BY fc.club_id, x.orden;

CREATE TEMP TABLE fic_proyecto ON COMMIT DROP AS
SELECT pr.id AS proyecto_id,
       CASE WHEN pr.fecha_inicio = p.hoy - 60 THEN 1 WHEN pr.fecha_inicio = p.hoy - 75 THEN 2 ELSE 3 END AS orden,
       fc.*
FROM proyectos pr
JOIN fic_club fc ON fc.club_id = pr.club_id
CROSS JOIN fic_parametros p;

INSERT INTO proyecto_integrantes (proyecto_id, estudiante_id)
SELECT fp.proyecto_id, fe.estudiante_id
FROM fic_proyecto fp
JOIN fic_estudiante fe ON fe.n = fp.n
JOIN inscripciones i ON i.club_id = fp.club_id AND i.estudiante_id = fe.estudiante_id AND i.estado = 'ACTIVA'
WHERE (fp.letra = 'R' AND fp.orden = 1 AND fe.k IN (1, 2, 3))
   OR (fp.letra = 'R' AND fp.orden = 2 AND fe.k IN (4, 5))
   OR (fp.letra = 'G' AND fp.orden = 1 AND fe.k IN (21, 22, 23))
   OR (fp.letra = 'G' AND fp.orden = 2 AND fe.k IN (24, 27))
ORDER BY fp.proyecto_id, fe.k;

UPDATE proyectos pr
SET estado = 'FINALIZADO',
    resultado_final = 'El prototipo funcionó en la presentación ante la comunidad educativa (dato ficticio)',
    fecha_finalizacion = p.hoy - 7,
    finalizado_por = fp.autor_id,
    actualizado_en = now()
FROM fic_proyecto fp
CROSS JOIN fic_parametros p
WHERE pr.id = fp.proyecto_id
  AND fp.orden = 2;

UPDATE proyectos pr
SET estado = 'CANCELADO',
    motivo_cancelacion = 'El grupo decidió unirse al proyecto principal del club (dato ficticio)',
    cancelado_por = fp.resp_id,
    fecha_cancelacion = ((p.hoy - 20) + TIME '10:00') AT TIME ZONE 'America/Guayaquil',
    actualizado_en = now()
FROM fic_proyecto fp
CROSS JOIN fic_parametros p
WHERE pr.id = fp.proyecto_id
  AND fp.orden = 3;

INSERT INTO avances (club_id, institucion_id, alcance, fecha, resultados, logros, dificultades, proximos_pasos, registrado_por)
SELECT fc.club_id, fc.institucion_id, 'CLUB', p.hoy - d.dias,
       'El grupo avanzó en los contenidos previstos del mes (dato ficticio)',
       'Mayor autonomía al resolver los retos (dato ficticio)',
       CASE WHEN d.dias = 35 THEN 'Asistencia irregular en dos sesiones (dato ficticio)' END,
       'Preparar la presentación del proyecto (dato ficticio)',
       fc.autor_id
FROM fic_club fc
CROSS JOIN fic_parametros p
CROSS JOIN (VALUES (63), (35), (7)) d(dias)
WHERE fc.estado = 'ACTIVO'
ORDER BY fc.club_id, d.dias DESC;

INSERT INTO avances (club_id, institucion_id, alcance, estudiante_id, fecha, resultados, logros, registrado_por)
SELECT fc.club_id, fc.institucion_id, 'ESTUDIANTE', fe.estudiante_id, p.hoy - 14,
       'Resuelve los retos de la sesión con poca ayuda (dato ficticio)',
       'Explica su programa a sus compañeros (dato ficticio)',
       fc.autor_id
FROM fic_club fc
JOIN fic_estudiante fe ON fe.n = fc.n
JOIN inscripciones i ON i.club_id = fc.club_id AND i.estudiante_id = fe.estudiante_id AND i.estado = 'ACTIVA'
CROSS JOIN fic_parametros p
WHERE fc.estado = 'ACTIVO'
  AND ((fc.letra = 'R' AND fe.k IN (1, 2, 8)) OR (fc.letra = 'G' AND fe.k IN (21, 22)))
ORDER BY fc.club_id, fe.k;

INSERT INTO avance_competencias (avance_id, contenido_id, nivel)
SELECT av.id, cc.id,
       (ARRAY['INICIAL', 'EN_PROCESO', 'LOGRADO', 'DESTACADO'])[1 + (av.id + cc.id) % 4]
FROM avances av
JOIN fic_club fc ON fc.club_id = av.club_id
JOIN catalogo_contenidos cc ON cc.tipo = 'COMPETENCIA' AND cc.activo
    AND cc.nombre IN ('Pensamiento computacional', 'Trabajo en equipo', 'Resolución de problemas')
WHERE av.alcance = 'ESTUDIANTE'
ORDER BY av.id, cc.id;

INSERT INTO avances (club_id, institucion_id, alcance, proyecto_id, fecha, resultados, logros, porcentaje_avance, registrado_por)
SELECT fp.club_id, fp.institucion_id, 'PROYECTO', fp.proyecto_id, p.hoy - d.dias,
       'Se completaron las tareas previstas del proyecto (dato ficticio)',
       'El prototipo ya responde a las pruebas básicas (dato ficticio)',
       d.porcentaje,
       fp.autor_id
FROM fic_proyecto fp
CROSS JOIN fic_parametros p
CROSS JOIN (VALUES (30, 40), (5, 70)) d(dias, porcentaje)
WHERE fp.orden = 1
ORDER BY fp.proyecto_id, d.dias DESC;

UPDATE avances av
SET estado = 'ANULADO',
    motivo_anulacion = 'Se registró en el club equivocado (dato ficticio)',
    anulado_por = fc.resp_id,
    fecha_anulacion = ((p.hoy - 30) + TIME '12:00') AT TIME ZONE 'America/Guayaquil',
    actualizado_en = now()
FROM fic_club fc
CROSS JOIN fic_parametros p
WHERE av.club_id = fc.club_id
  AND av.alcance = 'CLUB'
  AND av.fecha = p.hoy - 35
  AND fc.n % 2 = 0;

UPDATE estudiantes e
SET estado = 'EGRESADO'
FROM fic_estudiante fe
WHERE e.id = fe.estudiante_id
  AND fe.k = 40;

SELECT set_config('tipi.motivo_cambio_estado', 'Suspensión temporal por mantenimiento del laboratorio (dato ficticio)', true) AS fic_d,
       set_config('tipi.usuario_id', (SELECT fc.resp_id FROM fic_club fc WHERE fc.n = 12 AND fc.letra = 'G')::text, true) AS fic_e \gset

UPDATE clubes c
SET estado = 'SUSPENDIDO'
FROM fic_club fc
WHERE c.id = fc.club_id
  AND fc.n = 12
  AND fc.letra = 'G';

CREATE TEMP TABLE fic_evidencia ON COMMIT DROP AS
SELECT x.*
FROM (
    SELECT fa.*, row_number() OVER (PARTITION BY fa.club_id ORDER BY fa.fecha DESC) AS reciente
    FROM fic_actividad fa
    JOIN actividades a ON a.id = fa.actividad_id AND a.estado = 'EJECUTADA'
    WHERE NOT (fa.n = 12 AND fa.letra = 'G')
) x
WHERE x.reciente <= 3;

SELECT 'EVIDENCIA', ev.n, ev.actividad_id, t.tipo, t.titulo || ' · ' || ev.tema,
       t.descripcion, ev.fecha, CASE WHEN t.tipo = 'ENLACE' THEN 'https://demo.tipi.test/clubes/' || ev.club_id || '/sesiones/' || ev.actividad_id END,
       CASE WHEN t.con_estudiantes THEN (
           SELECT string_agg(y.estudiante_id::text, ',' ORDER BY y.estudiante_id)
           FROM (
               SELECT i.estudiante_id
               FROM inscripciones i
               JOIN autorizaciones_estudiante au ON au.estudiante_id = i.estudiante_id AND au.tipo = 'USO_IMAGEN' AND au.estado = 'OTORGADA'
               WHERE i.club_id = ev.club_id
                 AND i.fecha_ingreso <= ev.fecha
                 AND (i.fecha_retiro IS NULL OR i.fecha_retiro > ev.fecha)
               ORDER BY (i.estudiante_id * 31 + ev.actividad_id) % 97
               LIMIT t.cuantos
           ) y) END,
       t.sin_identificables,
       t.formato,
       CASE WHEN t.vincular THEN (SELECT fp.proyecto_id FROM fic_proyecto fp WHERE fp.club_id = ev.club_id AND fp.orden = 1) END,
       CASE WHEN t.retirar AND ev.n IN (1, 2) AND ev.letra = 'R' THEN 'El enlace dejó de estar disponible (dato ficticio)' END
FROM fic_evidencia ev
JOIN (VALUES
    (1, 'FOTOGRAFIA', 'Fotografía del reto', 'Integrantes trabajando en el reto de la sesión (evidencia ficticia)', true, 3, false, 'png', true, false),
    (1, 'FOTOGRAFIA', 'Fotografía del laboratorio', 'Materiales de la sesión sin personas identificables (evidencia ficticia)', false, 0, true, 'png', false, false),
    (1, 'DOCUMENTO', 'Informe de la sesión', 'Informe breve del docente sobre la sesión (evidencia ficticia)', false, 0, false, 'pdf', false, false),
    (1, 'ENLACE', 'Enlace al material', 'Material de apoyo publicado para el grupo (evidencia ficticia)', false, 0, false, '', false, true),
    (2, 'PRODUCTO', 'Producto del equipo', 'Ficha del producto construido por el equipo (evidencia ficticia)', true, 2, false, 'pdf', true, false),
    (2, 'FOTOGRAFIA', 'Fotografía de la presentación', 'Presentación del avance del equipo (evidencia ficticia)', true, 2, false, 'png', false, false),
    (3, 'FOTOGRAFIA', 'Fotografía del montaje', 'Montaje del prototipo de la sesión (evidencia ficticia)', true, 4, false, 'png', false, false),
    (3, 'DOCUMENTO', 'Guía de la sesión', 'Guía de trabajo entregada al grupo (evidencia ficticia)', false, 0, false, 'pdf', false, false)
) t(reciente, tipo, titulo, descripcion, con_estudiantes, cuantos, sin_identificables, formato, vincular, retirar)
    ON t.reciente = ev.reciente
ORDER BY ev.n, ev.club_id, ev.reciente, t.tipo, t.titulo;

SELECT 'CERTIFICADO', fc.n, c.tipo, c.inscripcion_curso_id, c.participacion_id, c.anular, c.reemitir
FROM (
    SELECT fcu.n,
           CASE WHEN ic.resultado = 'APROBADO' THEN 'APROBACION_CURSO' ELSE 'PARTICIPACION_CURSO' END AS tipo,
           ic.id AS inscripcion_curso_id,
           NULL::bigint AS participacion_id,
           CASE WHEN (fcu.n = 1 AND fe.k = 1) OR (fcu.n = 2 AND fe.k = 2) THEN 'Se emitió con un error en el nombre del curso (dato ficticio)' END AS anular,
           fcu.n = 1 AND fe.k = 1 AS reemitir,
           fcu.club_id,
           fe.k AS orden
    FROM fic_curso fcu
    JOIN inscripciones_curso ic ON ic.curso_id = fcu.curso_id AND ic.estado = 'FINALIZADA'
    JOIN fic_estudiante fe ON fe.estudiante_id = ic.estudiante_id
    WHERE fcu.nivel_codigo = 'P'
      AND ((fcu.letra = 'R' AND fcu.n <= 3 AND fe.k IN (1, 2, 3, 4, 5, 6, 8))
        OR (fcu.letra = 'G' AND fcu.n = 1 AND fe.k IN (17, 18)))
    UNION ALL
    SELECT fc2.n,
           CASE WHEN pc.puesto IS NOT NULL OR pc.reconocimiento IS NOT NULL THEN 'RECONOCIMIENTO_COMPETENCIA' ELSE 'PARTICIPACION_COMPETENCIA' END,
           NULL,
           pc.id,
           CASE WHEN fc2.n = 3 AND fe.k = 3 THEN 'El puesto se registró en la categoría equivocada (dato ficticio)' END,
           false,
           fc2.club_id,
           100 + fe.k
    FROM participaciones_competencia pc
    JOIN fic_club fc2 ON fc2.club_id = pc.club_id
    JOIN fic_estudiante fe ON fe.estudiante_id = pc.estudiante_id
    JOIN fic_categoria cat ON cat.categoria_id = pc.categoria_id AND cat.numero IN (1, 2)
    WHERE (cat.numero = 1 AND cat.nivel = 'BASICA' AND fc2.n <= 4 AND fe.k = 3)
       OR (cat.numero = 1 AND cat.nivel = 'AVANZADA' AND fc2.n IN (1, 3) AND fe.k = 5)
       OR (cat.numero = 2 AND fc2.n <= 2 AND fe.k = 21)
) c
JOIN fic_club fc ON fc.club_id = c.club_id
ORDER BY c.n, c.club_id, c.orden;

\endif

\if :etapa_3

SELECT set_config('tipi.hash_coord', :'hash_coord', true) AS fic_a,
       set_config('tipi.hash_consulta', :'hash_consulta', true) AS fic_b,
       set_config('tipi.hash_resp01', :'hash_resp01', true) AS fic_c,
       set_config('tipi.hash_resp02', :'hash_resp02', true) AS fic_d,
       set_config('tipi.hash_doc01', :'hash_doc01', true) AS fic_e,
       set_config('tipi.hash_doc02', :'hash_doc02', true) AS fic_f \gset

DO $$
DECLARE
    v_variable TEXT;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM evidencias ev JOIN instituciones inst ON inst.id = ev.institucion_id WHERE inst.codigo_amie LIKE '99D9%')
        OR NOT EXISTS (SELECT 1 FROM certificados ce JOIN instituciones inst ON inst.id = ce.institucion_id WHERE inst.codigo_amie LIKE '99D9%') THEN
        RAISE EXCEPTION 'Faltan las evidencias o los certificados ficticios; ejecute antes la etapa 2 y el cargador con la orden evidencias';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM usuarios WHERE username ~ '^resp\.demo[0-9]{2}$' AND password_hash <> 'sin-clave-asignada') THEN
        RAISE EXCEPTION 'La etapa 3 ya se ejecutó: las cuentas de carga ya no tienen clave';
    END IF;
    FOREACH v_variable IN ARRAY ARRAY['hash_coord', 'hash_consulta', 'hash_resp01', 'hash_resp02', 'hash_doc01', 'hash_doc02'] LOOP
        IF current_setting('tipi.' || v_variable) !~ '^\$2[aby]\$12\$[./A-Za-z0-9]{53}$' THEN
            RAISE EXCEPTION 'La etapa 3 necesita -v % con el hash BCrypt (costo 12) de la clave de esa cuenta', v_variable;
        END IF;
    END LOOP;
END $$;

UPDATE usuarios u
SET password_hash = CASE u.username
        WHEN 'coord.demo' THEN current_setting('tipi.hash_coord')
        WHEN 'consulta.demo' THEN current_setting('tipi.hash_consulta')
        WHEN 'resp.demo01' THEN current_setting('tipi.hash_resp01')
        WHEN 'resp.demo02' THEN current_setting('tipi.hash_resp02')
        WHEN 'doc.demo01' THEN current_setting('tipi.hash_doc01')
        WHEN 'doc.demo02' THEN current_setting('tipi.hash_doc02')
        ELSE 'sin-clave-asignada'
    END,
    debe_cambiar_password = false,
    intentos_fallidos = 0,
    bloqueado_hasta = NULL,
    version_token = u.version_token + 1
WHERE u.username ~ '\.demo[0-9]*$'
  AND lower(u.email) LIKE '%@demo.tipi.test';

\endif

SELECT 'RESUMEN', t.tabla, t.filas
FROM (
    SELECT 1 AS orden, 'instituciones' AS tabla, (SELECT count(*) FROM instituciones WHERE codigo_amie LIKE '99D9%') AS filas
    UNION ALL SELECT 2, 'usuarios', (SELECT count(*) FROM usuarios WHERE username ~ '\.demo[0-9]*$' AND lower(email) LIKE '%@demo.tipi.test')
    UNION ALL SELECT 3, 'docentes', (SELECT count(*) FROM docentes d JOIN instituciones i ON i.id = d.institucion_id WHERE i.codigo_amie LIKE '99D9%')
    UNION ALL SELECT 4, 'clubes', (SELECT count(*) FROM clubes c JOIN instituciones i ON i.id = c.institucion_id WHERE i.codigo_amie LIKE '99D9%')
    UNION ALL SELECT 5, 'cursos', (SELECT count(*) FROM cursos c JOIN instituciones i ON i.id = c.institucion_id WHERE i.codigo_amie LIKE '99D9%')
    UNION ALL SELECT 6, 'estudiantes', (SELECT count(*) FROM estudiantes e JOIN instituciones i ON i.id = e.institucion_id WHERE i.codigo_amie LIKE '99D9%')
    UNION ALL SELECT 7, 'inscripciones', (SELECT count(*) FROM inscripciones x JOIN instituciones i ON i.id = x.institucion_id WHERE i.codigo_amie LIKE '99D9%')
    UNION ALL SELECT 8, 'actividades', (SELECT count(*) FROM actividades x JOIN instituciones i ON i.id = x.institucion_id WHERE i.codigo_amie LIKE '99D9%')
    UNION ALL SELECT 9, 'asistencias', (SELECT count(*) FROM asistencias x JOIN clubes c ON c.id = x.club_id JOIN instituciones i ON i.id = c.institucion_id WHERE i.codigo_amie LIKE '99D9%')
    UNION ALL SELECT 10, 'evidencias', (SELECT count(*) FROM evidencias x JOIN instituciones i ON i.id = x.institucion_id WHERE i.codigo_amie LIKE '99D9%')
    UNION ALL SELECT 11, 'certificados', (SELECT count(*) FROM certificados x JOIN instituciones i ON i.id = x.institucion_id WHERE i.codigo_amie LIKE '99D9%')
) t
ORDER BY t.orden;

COMMIT;
