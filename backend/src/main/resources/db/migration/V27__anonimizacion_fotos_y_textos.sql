ALTER TABLE evidencias ADD COLUMN archivo_eliminado_en TIMESTAMPTZ;

ALTER TABLE evidencias DROP CONSTRAINT ck_evidencias_archivo_completo;

ALTER TABLE evidencias
    ADD CONSTRAINT ck_evidencias_archivo_completo CHECK (
        (archivo_hash IS NULL AND archivo_nombre IS NULL AND archivo_tipo IS NULL
            AND archivo_tamano IS NULL AND archivo_ruta IS NULL AND archivo_eliminado_en IS NULL)
        OR (archivo_hash ~ '^[0-9a-f]{64}$' AND btrim(archivo_nombre) <> ''
            AND archivo_tipo IN ('application/pdf', 'image/jpeg', 'image/png')
            AND archivo_tamano BETWEEN 1 AND 5242880
            AND (archivo_ruta IS NOT NULL OR estado = 'RETIRADA' OR archivo_eliminado_en IS NOT NULL))
    ),
    ADD CONSTRAINT ck_evidencias_archivo_eliminado CHECK (
        archivo_eliminado_en IS NULL OR (tipo = 'FOTOGRAFIA' AND archivo_ruta IS NULL)
    );

CREATE FUNCTION fn_estudiante_en_anonimizacion() RETURNS BIGINT AS $$
DECLARE
    v_valor TEXT := nullif(btrim(current_setting('tipi.anonimizacion_estudiante', true)), '');
BEGIN
    IF v_valor IS NULL OR v_valor !~ '^[0-9]{1,18}$' THEN
        RETURN NULL;
    END IF;
    IF EXISTS (SELECT 1 FROM estudiantes WHERE id = v_valor::BIGINT AND anonimizado) THEN
        RETURN v_valor::BIGINT;
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql STABLE;

CREATE FUNCTION fn_anonimizacion_alcanza(p_club_id BIGINT, p_estudiante_id BIGINT) RETURNS BOOLEAN AS $$
DECLARE
    v_estudiante BIGINT := fn_estudiante_en_anonimizacion();
BEGIN
    IF v_estudiante IS NULL THEN
        RETURN FALSE;
    END IF;
    IF p_estudiante_id IS NOT NULL AND p_estudiante_id = v_estudiante THEN
        RETURN TRUE;
    END IF;
    RETURN p_club_id IS NOT NULL AND EXISTS (
        SELECT 1 FROM inscripciones WHERE estudiante_id = v_estudiante AND club_id = p_club_id
    );
END;
$$ LANGUAGE plpgsql STABLE;

CREATE FUNCTION fn_anonimizacion_alcanza_asistencia(p_asistencia_id BIGINT) RETURNS BOOLEAN AS $$
DECLARE
    v_club BIGINT;
    v_estudiante BIGINT;
BEGIN
    IF fn_estudiante_en_anonimizacion() IS NULL THEN
        RETURN FALSE;
    END IF;
    SELECT club_id, estudiante_id INTO v_club, v_estudiante FROM asistencias WHERE id = p_asistencia_id;
    RETURN fn_anonimizacion_alcanza(v_club, v_estudiante);
END;
$$ LANGUAGE plpgsql STABLE;

CREATE FUNCTION fn_anonimizacion_alcanza_actividad(p_actividad_id BIGINT) RETURNS BOOLEAN AS $$
DECLARE
    v_club BIGINT;
BEGIN
    IF fn_estudiante_en_anonimizacion() IS NULL THEN
        RETURN FALSE;
    END IF;
    SELECT club_id INTO v_club FROM actividades WHERE id = p_actividad_id;
    RETURN fn_anonimizacion_alcanza(v_club, NULL);
END;
$$ LANGUAGE plpgsql STABLE;

CREATE FUNCTION fn_anonimizacion_alcanza_inscripcion(p_inscripcion_id BIGINT) RETURNS BOOLEAN AS $$
DECLARE
    v_club BIGINT;
    v_estudiante BIGINT;
BEGIN
    IF fn_estudiante_en_anonimizacion() IS NULL THEN
        RETURN FALSE;
    END IF;
    SELECT club_id, estudiante_id INTO v_club, v_estudiante FROM inscripciones WHERE id = p_inscripcion_id;
    RETURN fn_anonimizacion_alcanza(v_club, v_estudiante);
END;
$$ LANGUAGE plpgsql STABLE;

CREATE FUNCTION fn_texto_corregido_al_anonimizar(p_anterior TEXT, p_nuevo TEXT) RETURNS BOOLEAN AS $$
    SELECT p_nuevo IS NOT DISTINCT FROM p_anterior
        OR (p_anterior IS NOT NULL AND p_nuevo = 'Texto retirado al anonimizar al estudiante.')
        OR (p_anterior IS NOT NULL AND p_nuevo IS NOT NULL AND EXISTS (
            SELECT 1 FROM estudiantes e
            WHERE e.id = fn_estudiante_en_anonimizacion()
              AND position(e.codigo_interno IN p_nuevo) > 0
        ));
$$ LANGUAGE sql STABLE;

CREATE FUNCTION fn_verificar_correccion_por_anonimizacion() RETURNS trigger AS $$
DECLARE
    v_anterior JSONB := to_jsonb(OLD);
    v_nuevo JSONB := to_jsonb(NEW);
    v_textos TEXT[] := TG_ARGV::TEXT[];
    v_libres TEXT[] := TG_ARGV::TEXT[];
    v_columna TEXT;
    v_elimina_foto BOOLEAN := FALSE;
BEGIN
    IF TG_TABLE_NAME = 'evidencias' THEN
        v_libres := v_libres || ARRAY['archivo_ruta', 'archivo_eliminado_en'];
        IF (v_nuevo -> 'archivo_eliminado_en') IS DISTINCT FROM (v_anterior -> 'archivo_eliminado_en') THEN
            IF v_anterior ->> 'archivo_eliminado_en' IS NOT NULL
               OR v_nuevo ->> 'archivo_ruta' IS NOT NULL
               OR v_anterior ->> 'tipo' <> 'FOTOGRAFIA'
               OR v_anterior ->> 'estado' <> 'ACTIVA'
               OR v_nuevo ->> 'archivo_nombre' NOT IN ('fotografia-eliminada.jpg', 'fotografia-eliminada.png')
               OR NOT EXISTS (
                   SELECT 1 FROM evidencia_estudiantes ee
                   WHERE ee.evidencia_id = OLD.id AND ee.estudiante_id = fn_estudiante_en_anonimizacion()
               ) THEN
                RAISE EXCEPTION 'Al anonimizar a un estudiante solo se elimina el archivo de las fotografías activas en las que aparece'
                    USING ERRCODE = '23TP1';
            END IF;
            v_elimina_foto := TRUE;
        ELSIF (v_nuevo -> 'archivo_ruta') IS DISTINCT FROM (v_anterior -> 'archivo_ruta') THEN
            RAISE EXCEPTION 'Al anonimizar a un estudiante el archivo de una evidencia solo se libera junto con su marca de eliminación'
                USING ERRCODE = '23TP1';
        END IF;
    END IF;

    IF (v_nuevo - v_libres) IS DISTINCT FROM (v_anterior - v_libres) THEN
        RAISE EXCEPTION 'La anonimización de un estudiante solo corrige textos libres; el resto del registro de % no cambia',
            TG_TABLE_NAME
            USING ERRCODE = '23TP1';
    END IF;

    FOREACH v_columna IN ARRAY v_textos LOOP
        IF v_elimina_foto AND v_columna = 'archivo_nombre' THEN
            CONTINUE;
        END IF;
        IF NOT fn_texto_corregido_al_anonimizar(v_anterior ->> v_columna, v_nuevo ->> v_columna) THEN
            RAISE EXCEPTION 'Al anonimizar a un estudiante, el texto de %.% solo se reemplaza por el texto fijo o por su código',
                TG_TABLE_NAME, v_columna
                USING ERRCODE = '23TP1';
        END IF;
    END LOOP;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE FUNCTION fn_proteger_archivo_eliminado_evidencia() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.archivo_eliminado_en IS NOT NULL THEN
            RAISE EXCEPTION 'Una evidencia nueva se registra con su archivo disponible'
                USING ERRCODE = '23TP1';
        END IF;
        RETURN NEW;
    END IF;
    IF NEW.archivo_eliminado_en IS DISTINCT FROM OLD.archivo_eliminado_en THEN
        IF OLD.archivo_eliminado_en IS NOT NULL THEN
            RAISE EXCEPTION 'El archivo de la evidencia «%» ya se eliminó y no se restituye', OLD.titulo
                USING ERRCODE = '23TP1';
        END IF;
        IF NOT fn_anonimizacion_alcanza(OLD.club_id, NULL) THEN
            RAISE EXCEPTION 'El archivo de la evidencia «%» solo se marca como eliminado al anonimizar a un estudiante que aparece en ella',
                OLD.titulo
                USING ERRCODE = '23TP1';
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_evidencias_archivo_eliminado
    BEFORE INSERT OR UPDATE ON evidencias
    FOR EACH ROW EXECUTE FUNCTION fn_proteger_archivo_eliminado_evidencia();

DROP TRIGGER trg_asistencias_validar ON asistencias;
CREATE TRIGGER trg_asistencias_validar
    BEFORE INSERT ON asistencias
    FOR EACH ROW EXECUTE FUNCTION fn_validar_asistencia();
CREATE TRIGGER trg_asistencias_validar_cambio
    BEFORE UPDATE ON asistencias
    FOR EACH ROW WHEN (NOT fn_anonimizacion_alcanza(OLD.club_id, OLD.estudiante_id))
    EXECUTE FUNCTION fn_validar_asistencia();
CREATE TRIGGER trg_asistencias_anonimizacion
    BEFORE UPDATE ON asistencias
    FOR EACH ROW WHEN (fn_anonimizacion_alcanza(OLD.club_id, OLD.estudiante_id))
    EXECUTE FUNCTION fn_verificar_correccion_por_anonimizacion('observacion', 'motivo_correccion');

DROP TRIGGER trg_asistencias_correccion ON asistencias;
CREATE TRIGGER trg_asistencias_correccion
    AFTER UPDATE ON asistencias
    FOR EACH ROW
    WHEN ((NEW.estado, NEW.observacion) IS DISTINCT FROM (OLD.estado, OLD.observacion)
          AND NOT fn_anonimizacion_alcanza(OLD.club_id, OLD.estudiante_id))
    EXECUTE FUNCTION fn_registrar_correccion_asistencia();

DROP TRIGGER trg_asistencia_correcciones_sin_edicion ON asistencia_correcciones;
CREATE TRIGGER trg_asistencia_correcciones_sin_edicion
    BEFORE UPDATE ON asistencia_correcciones
    FOR EACH ROW WHEN (NOT fn_anonimizacion_alcanza_asistencia(OLD.asistencia_id))
    EXECUTE FUNCTION fn_impedir_borrado_historial('El historial de correcciones de asistencia no se modifica');
CREATE TRIGGER trg_asistencia_correcciones_anonimizacion
    BEFORE UPDATE ON asistencia_correcciones
    FOR EACH ROW WHEN (fn_anonimizacion_alcanza_asistencia(OLD.asistencia_id))
    EXECUTE FUNCTION fn_verificar_correccion_por_anonimizacion('observacion_anterior', 'observacion_nueva', 'motivo');

DROP TRIGGER trg_evidencias_validar ON evidencias;
CREATE TRIGGER trg_evidencias_validar
    BEFORE INSERT ON evidencias
    FOR EACH ROW EXECUTE FUNCTION fn_validar_evidencia();
CREATE TRIGGER trg_evidencias_validar_cambio
    BEFORE UPDATE ON evidencias
    FOR EACH ROW WHEN (NOT fn_anonimizacion_alcanza(OLD.club_id, NULL))
    EXECUTE FUNCTION fn_validar_evidencia();
CREATE TRIGGER trg_evidencias_anonimizacion
    BEFORE UPDATE ON evidencias
    FOR EACH ROW WHEN (fn_anonimizacion_alcanza(OLD.club_id, NULL))
    EXECUTE FUNCTION fn_verificar_correccion_por_anonimizacion('titulo', 'descripcion', 'archivo_nombre', 'motivo_retiro');

DROP TRIGGER trg_avances_validar ON avances;
CREATE TRIGGER trg_avances_validar
    BEFORE INSERT ON avances
    FOR EACH ROW EXECUTE FUNCTION fn_validar_avance();
CREATE TRIGGER trg_avances_validar_cambio
    BEFORE UPDATE ON avances
    FOR EACH ROW WHEN (NOT fn_anonimizacion_alcanza(OLD.club_id, OLD.estudiante_id))
    EXECUTE FUNCTION fn_validar_avance();
CREATE TRIGGER trg_avances_anonimizacion
    BEFORE UPDATE ON avances
    FOR EACH ROW WHEN (fn_anonimizacion_alcanza(OLD.club_id, OLD.estudiante_id))
    EXECUTE FUNCTION fn_verificar_correccion_por_anonimizacion('resultados', 'logros', 'dificultades',
        'proximos_pasos', 'motivo_anulacion');

DROP TRIGGER trg_proyectos_validar ON proyectos;
CREATE TRIGGER trg_proyectos_validar
    BEFORE INSERT ON proyectos
    FOR EACH ROW EXECUTE FUNCTION fn_validar_proyecto();
CREATE TRIGGER trg_proyectos_validar_cambio
    BEFORE UPDATE ON proyectos
    FOR EACH ROW WHEN (NOT fn_anonimizacion_alcanza(OLD.club_id, NULL))
    EXECUTE FUNCTION fn_validar_proyecto();
CREATE TRIGGER trg_proyectos_anonimizacion
    BEFORE UPDATE ON proyectos
    FOR EACH ROW WHEN (fn_anonimizacion_alcanza(OLD.club_id, NULL))
    EXECUTE FUNCTION fn_verificar_correccion_por_anonimizacion('titulo', 'objetivo', 'descripcion',
        'resultado_final', 'motivo_cancelacion');

DROP TRIGGER trg_actividades_validar ON actividades;
CREATE TRIGGER trg_actividades_validar
    BEFORE INSERT ON actividades
    FOR EACH ROW EXECUTE FUNCTION fn_validar_actividad();
CREATE TRIGGER trg_actividades_validar_cambio
    BEFORE UPDATE ON actividades
    FOR EACH ROW WHEN (NOT fn_anonimizacion_alcanza(OLD.club_id, NULL))
    EXECUTE FUNCTION fn_validar_actividad();
CREATE TRIGGER trg_actividades_anonimizacion
    BEFORE UPDATE ON actividades
    FOR EACH ROW WHEN (fn_anonimizacion_alcanza(OLD.club_id, NULL))
    EXECUTE FUNCTION fn_verificar_correccion_por_anonimizacion('tema', 'objetivo', 'descripcion', 'lugar',
        'resumen_ejecucion', 'observaciones', 'motivo_cancelacion');

DROP TRIGGER trg_reprogramaciones_proteger ON actividad_reprogramaciones;
CREATE TRIGGER trg_reprogramaciones_proteger
    BEFORE INSERT OR DELETE ON actividad_reprogramaciones
    FOR EACH ROW EXECUTE FUNCTION fn_proteger_reprogramacion();
CREATE TRIGGER trg_reprogramaciones_proteger_cambio
    BEFORE UPDATE ON actividad_reprogramaciones
    FOR EACH ROW WHEN (NOT fn_anonimizacion_alcanza_actividad(OLD.actividad_id))
    EXECUTE FUNCTION fn_proteger_reprogramacion();
CREATE TRIGGER trg_reprogramaciones_anonimizacion
    BEFORE UPDATE ON actividad_reprogramaciones
    FOR EACH ROW WHEN (fn_anonimizacion_alcanza_actividad(OLD.actividad_id))
    EXECUTE FUNCTION fn_verificar_correccion_por_anonimizacion('motivo');

DROP TRIGGER trg_solicitudes_inscripcion_validar ON solicitudes_inscripcion;
CREATE TRIGGER trg_solicitudes_inscripcion_validar
    BEFORE INSERT ON solicitudes_inscripcion
    FOR EACH ROW EXECUTE FUNCTION fn_validar_solicitud_inscripcion();
CREATE TRIGGER trg_solicitudes_inscripcion_validar_cambio
    BEFORE UPDATE ON solicitudes_inscripcion
    FOR EACH ROW WHEN (NOT fn_anonimizacion_alcanza(OLD.club_id, OLD.estudiante_id))
    EXECUTE FUNCTION fn_validar_solicitud_inscripcion();
CREATE TRIGGER trg_solicitudes_inscripcion_anonimizacion
    BEFORE UPDATE ON solicitudes_inscripcion
    FOR EACH ROW WHEN (fn_anonimizacion_alcanza(OLD.club_id, OLD.estudiante_id))
    EXECUTE FUNCTION fn_verificar_correccion_por_anonimizacion('motivacion', 'conocimientos', 'experiencia_previa',
        'observacion_resolucion');

DROP TRIGGER trg_solicitudes_retiro_validar ON solicitudes_retiro;
CREATE TRIGGER trg_solicitudes_retiro_validar
    BEFORE INSERT OR DELETE ON solicitudes_retiro
    FOR EACH ROW EXECUTE FUNCTION fn_validar_solicitud_retiro();
CREATE TRIGGER trg_solicitudes_retiro_validar_cambio
    BEFORE UPDATE ON solicitudes_retiro
    FOR EACH ROW WHEN (NOT fn_anonimizacion_alcanza_inscripcion(OLD.inscripcion_id))
    EXECUTE FUNCTION fn_validar_solicitud_retiro();
CREATE TRIGGER trg_solicitudes_retiro_anonimizacion
    BEFORE UPDATE ON solicitudes_retiro
    FOR EACH ROW WHEN (fn_anonimizacion_alcanza_inscripcion(OLD.inscripcion_id))
    EXECUTE FUNCTION fn_verificar_correccion_por_anonimizacion('motivo', 'observacion_resolucion');

DROP TRIGGER trg_participaciones_certificados ON participaciones_competencia;
CREATE TRIGGER trg_participaciones_certificados
    BEFORE UPDATE ON participaciones_competencia
    FOR EACH ROW WHEN (NOT fn_anonimizacion_alcanza(OLD.club_id, OLD.estudiante_id))
    EXECUTE FUNCTION fn_proteger_participacion_certificada();

DROP TRIGGER trg_participaciones_competencia_validar ON participaciones_competencia;
CREATE TRIGGER trg_participaciones_competencia_validar
    BEFORE INSERT OR DELETE ON participaciones_competencia
    FOR EACH ROW EXECUTE FUNCTION fn_validar_participacion_competencia();
CREATE TRIGGER trg_participaciones_competencia_validar_cambio
    BEFORE UPDATE ON participaciones_competencia
    FOR EACH ROW WHEN (NOT fn_anonimizacion_alcanza(OLD.club_id, OLD.estudiante_id))
    EXECUTE FUNCTION fn_validar_participacion_competencia();
CREATE TRIGGER trg_participaciones_competencia_anonimizacion
    BEFORE UPDATE ON participaciones_competencia
    FOR EACH ROW WHEN (fn_anonimizacion_alcanza(OLD.club_id, OLD.estudiante_id))
    EXECUTE FUNCTION fn_verificar_correccion_por_anonimizacion('observaciones', 'equipo_nombre', 'reconocimiento');

DROP TRIGGER trg_certificados_validar ON certificados;
CREATE TRIGGER trg_certificados_validar
    BEFORE INSERT OR DELETE ON certificados
    FOR EACH ROW EXECUTE FUNCTION fn_validar_certificado();
CREATE TRIGGER trg_certificados_validar_cambio
    BEFORE UPDATE ON certificados
    FOR EACH ROW WHEN (NOT fn_anonimizacion_alcanza(OLD.club_id, OLD.estudiante_id))
    EXECUTE FUNCTION fn_validar_certificado();
CREATE TRIGGER trg_certificados_anonimizacion
    BEFORE UPDATE ON certificados
    FOR EACH ROW WHEN (fn_anonimizacion_alcanza(OLD.club_id, OLD.estudiante_id))
    EXECUTE FUNCTION fn_verificar_correccion_por_anonimizacion('motivo_anulacion');
