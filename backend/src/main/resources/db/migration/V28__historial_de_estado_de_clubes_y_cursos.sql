CREATE TABLE club_cambios_estado (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    club_id         BIGINT       NOT NULL REFERENCES clubes (id),
    estado_anterior VARCHAR(20)  NOT NULL,
    estado_nuevo    VARCHAR(20)  NOT NULL,
    motivo          VARCHAR(255),
    registrado_por  BIGINT       REFERENCES usuarios (id),
    fecha_registro  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_club_cambios_estado_valores CHECK (
        estado_anterior IN ('PLANIFICADO', 'ACTIVO', 'SUSPENDIDO', 'CERRADO')
        AND estado_nuevo IN ('PLANIFICADO', 'ACTIVO', 'SUSPENDIDO', 'CERRADO')
        AND estado_anterior <> estado_nuevo
    ),
    CONSTRAINT ck_club_cambios_estado_motivo CHECK (motivo IS NULL OR btrim(motivo) <> ''),
    CONSTRAINT ck_club_cambios_estado_exige_motivo CHECK (
        motivo IS NOT NULL OR NOT (estado_nuevo IN ('SUSPENDIDO', 'CERRADO') OR estado_anterior = 'CERRADO')
    )
);

CREATE INDEX ix_club_cambios_estado_club ON club_cambios_estado (club_id, fecha_registro, id);
CREATE INDEX ix_club_cambios_estado_usuario ON club_cambios_estado (registrado_por);

CREATE TABLE curso_cambios_estado (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    curso_id        BIGINT       NOT NULL REFERENCES cursos (id),
    estado_anterior VARCHAR(15)  NOT NULL,
    estado_nuevo    VARCHAR(15)  NOT NULL,
    motivo          VARCHAR(255),
    registrado_por  BIGINT       REFERENCES usuarios (id),
    fecha_registro  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_curso_cambios_estado_valores CHECK (
        estado_anterior IN ('PLANIFICADO', 'EN_CURSO', 'FINALIZADO', 'CANCELADO')
        AND estado_nuevo IN ('PLANIFICADO', 'EN_CURSO', 'FINALIZADO', 'CANCELADO')
        AND estado_anterior <> estado_nuevo
    ),
    CONSTRAINT ck_curso_cambios_estado_motivo CHECK (motivo IS NULL OR btrim(motivo) <> ''),
    CONSTRAINT ck_curso_cambios_estado_exige_motivo CHECK (motivo IS NOT NULL OR estado_nuevo <> 'CANCELADO')
);

CREATE INDEX ix_curso_cambios_estado_curso ON curso_cambios_estado (curso_id, fecha_registro, id);
CREATE INDEX ix_curso_cambios_estado_usuario ON curso_cambios_estado (registrado_por);

CREATE FUNCTION fn_contexto_cambio_estado(p_descripcion TEXT, p_exige_motivo BOOLEAN, OUT motivo TEXT,
                                          OUT usuario BIGINT) AS $$
DECLARE
    v_motivo TEXT := nullif(btrim(current_setting('tipi.motivo_cambio_estado', true)), '');
    v_usuario TEXT := nullif(btrim(current_setting('tipi.usuario_id', true)), '');
BEGIN
    IF v_motivo IS NULL AND p_exige_motivo THEN
        RAISE EXCEPTION '%: este cambio de estado necesita un motivo', p_descripcion
            USING ERRCODE = '23TP1';
    END IF;
    IF length(v_motivo) > 255 THEN
        RAISE EXCEPTION 'El motivo del cambio de estado admite como máximo 255 caracteres'
            USING ERRCODE = '23TP1';
    END IF;
    IF v_usuario IS NOT NULL AND v_usuario !~ '^[0-9]{1,18}$' THEN
        RAISE EXCEPTION '%: el usuario que registra el cambio no es válido', p_descripcion
            USING ERRCODE = '23TP1';
    END IF;
    motivo := v_motivo;
    usuario := v_usuario::BIGINT;
END;
$$ LANGUAGE plpgsql STABLE;

CREATE FUNCTION fn_registrar_cambio_estado_club() RETURNS trigger AS $$
DECLARE
    v_contexto RECORD;
BEGIN
    SELECT * INTO v_contexto FROM fn_contexto_cambio_estado(
        format('El club «%s» pasa de %s a %s', NEW.nombre, OLD.estado, NEW.estado),
        NEW.estado IN ('SUSPENDIDO', 'CERRADO') OR OLD.estado = 'CERRADO');
    INSERT INTO club_cambios_estado (club_id, estado_anterior, estado_nuevo, motivo, registrado_por)
    VALUES (NEW.id, OLD.estado, NEW.estado, v_contexto.motivo, v_contexto.usuario);
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_clubes_cambio_estado
    AFTER UPDATE OF estado ON clubes
    FOR EACH ROW
    WHEN (OLD.estado IS DISTINCT FROM NEW.estado)
    EXECUTE FUNCTION fn_registrar_cambio_estado_club();

CREATE FUNCTION fn_registrar_cambio_estado_curso() RETURNS trigger AS $$
DECLARE
    v_contexto RECORD;
BEGIN
    SELECT * INTO v_contexto FROM fn_contexto_cambio_estado(
        format('El curso «%s» pasa de %s a %s', NEW.nombre, OLD.estado, NEW.estado),
        NEW.estado = 'CANCELADO');
    INSERT INTO curso_cambios_estado (curso_id, estado_anterior, estado_nuevo, motivo, registrado_por)
    VALUES (NEW.id, OLD.estado, NEW.estado, v_contexto.motivo, v_contexto.usuario);
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_cursos_cambio_estado
    AFTER UPDATE OF estado ON cursos
    FOR EACH ROW
    WHEN (OLD.estado IS DISTINCT FROM NEW.estado)
    EXECUTE FUNCTION fn_registrar_cambio_estado_curso();

CREATE FUNCTION fn_proteger_cambio_estado() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF pg_trigger_depth() < 2 THEN
            RAISE EXCEPTION 'El historial de estado se registra solo al cambiar el estado; no se inserta a mano'
                USING ERRCODE = '23TP1';
        END IF;
        RETURN NEW;
    END IF;
    RAISE EXCEPTION 'El historial de estado forma parte del registro y no se %',
        CASE TG_OP WHEN 'UPDATE' THEN 'modifica' ELSE 'elimina' END
        USING ERRCODE = '23TP1';
END;
$$ LANGUAGE plpgsql;

CREATE FUNCTION fn_anonimizacion_alcanza_curso(p_curso_id BIGINT) RETURNS BOOLEAN AS $$
DECLARE
    v_club BIGINT;
BEGIN
    IF fn_estudiante_en_anonimizacion() IS NULL THEN
        RETURN FALSE;
    END IF;
    SELECT club_id INTO v_club FROM cursos WHERE id = p_curso_id;
    RETURN fn_anonimizacion_alcanza(v_club, NULL);
END;
$$ LANGUAGE plpgsql STABLE;

CREATE TRIGGER trg_club_cambios_estado_proteger
    BEFORE INSERT OR DELETE ON club_cambios_estado
    FOR EACH ROW EXECUTE FUNCTION fn_proteger_cambio_estado();
CREATE TRIGGER trg_club_cambios_estado_proteger_cambio
    BEFORE UPDATE ON club_cambios_estado
    FOR EACH ROW WHEN (NOT fn_anonimizacion_alcanza(OLD.club_id, NULL))
    EXECUTE FUNCTION fn_proteger_cambio_estado();
CREATE TRIGGER trg_club_cambios_estado_anonimizacion
    BEFORE UPDATE ON club_cambios_estado
    FOR EACH ROW WHEN (fn_anonimizacion_alcanza(OLD.club_id, NULL))
    EXECUTE FUNCTION fn_verificar_correccion_por_anonimizacion('motivo');

CREATE TRIGGER trg_curso_cambios_estado_proteger
    BEFORE INSERT OR DELETE ON curso_cambios_estado
    FOR EACH ROW EXECUTE FUNCTION fn_proteger_cambio_estado();
CREATE TRIGGER trg_curso_cambios_estado_proteger_cambio
    BEFORE UPDATE ON curso_cambios_estado
    FOR EACH ROW WHEN (NOT fn_anonimizacion_alcanza_curso(OLD.curso_id))
    EXECUTE FUNCTION fn_proteger_cambio_estado();
CREATE TRIGGER trg_curso_cambios_estado_anonimizacion
    BEFORE UPDATE ON curso_cambios_estado
    FOR EACH ROW WHEN (fn_anonimizacion_alcanza_curso(OLD.curso_id))
    EXECUTE FUNCTION fn_verificar_correccion_por_anonimizacion('motivo');
