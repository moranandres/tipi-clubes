CREATE TABLE recursos (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo          VARCHAR(30)  NOT NULL,
    tipo            VARCHAR(20)  NOT NULL,
    nombre          VARCHAR(150) NOT NULL,
    descripcion     VARCHAR(255),
    cantidad_total  INT          NOT NULL,
    ubicacion       VARCHAR(150) NOT NULL,
    estado          VARCHAR(20)  NOT NULL DEFAULT 'OPERATIVO',
    novedad         VARCHAR(255),
    registrado_por  BIGINT       NOT NULL REFERENCES usuarios (id),
    fecha_registro  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_recursos_tipo CHECK (tipo IN ('KIT_ROBOTICA', 'ROBOT', 'SENSOR', 'COMPUTADORA', 'OTRO')),
    CONSTRAINT ck_recursos_estado CHECK (estado IN ('OPERATIVO', 'EN_MANTENIMIENTO', 'DE_BAJA')),
    CONSTRAINT ck_recursos_cantidad CHECK (cantidad_total BETWEEN 1 AND 9999),
    CONSTRAINT ck_recursos_codigo CHECK (btrim(codigo) <> '' AND codigo = upper(codigo)),
    CONSTRAINT ck_recursos_textos CHECK (
        btrim(nombre) <> ''
        AND btrim(ubicacion) <> ''
        AND (descripcion IS NULL OR btrim(descripcion) <> '')
        AND (novedad IS NULL OR btrim(novedad) <> '')
    ),
    CONSTRAINT ck_recursos_novedad CHECK (estado = 'OPERATIVO' OR novedad IS NOT NULL)
);

CREATE UNIQUE INDEX ux_recursos_codigo ON recursos (upper(codigo));

CREATE TABLE asignaciones_recursos (
    id                         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    recurso_id                 BIGINT      NOT NULL REFERENCES recursos (id),
    institucion_id             BIGINT      NOT NULL REFERENCES instituciones (id),
    club_id                    BIGINT,
    cantidad                   INT         NOT NULL,
    fecha_entrega              DATE        NOT NULL,
    registrado_por             BIGINT      NOT NULL REFERENCES usuarios (id),
    fecha_registro             TIMESTAMPTZ NOT NULL DEFAULT now(),
    fecha_devolucion           DATE,
    novedad_devolucion         VARCHAR(255),
    devolucion_registrada_por  BIGINT      REFERENCES usuarios (id),
    CONSTRAINT fk_asignaciones_recursos_club_institucion
        FOREIGN KEY (club_id, institucion_id) REFERENCES clubes (id, institucion_id),
    CONSTRAINT ck_asignaciones_recursos_cantidad CHECK (cantidad >= 1),
    CONSTRAINT ck_asignaciones_recursos_devolucion CHECK (
        (fecha_devolucion IS NULL AND novedad_devolucion IS NULL AND devolucion_registrada_por IS NULL)
        OR (fecha_devolucion IS NOT NULL AND fecha_devolucion >= fecha_entrega
            AND devolucion_registrada_por IS NOT NULL
            AND (novedad_devolucion IS NULL OR btrim(novedad_devolucion) <> ''))
    )
);

CREATE INDEX ix_asignaciones_recursos_recurso ON asignaciones_recursos (recurso_id);
CREATE INDEX ix_asignaciones_recursos_institucion ON asignaciones_recursos (institucion_id);
CREATE INDEX ix_asignaciones_recursos_club ON asignaciones_recursos (club_id);

CREATE FUNCTION fn_validar_asignacion_recurso() RETURNS trigger AS $$
DECLARE
    v_total INT;
    v_estado VARCHAR(20);
    v_asignadas BIGINT;
BEGIN
    IF NEW.fecha_devolucion IS NOT NULL THEN
        RAISE EXCEPTION 'Toda asignación se registra primero como vigente'
            USING ERRCODE = '23TP1';
    END IF;
    IF NEW.fecha_entrega > fn_hoy_guayaquil() THEN
        RAISE EXCEPTION 'La fecha de entrega no puede ser futura'
            USING ERRCODE = '23TP1';
    END IF;
    SELECT cantidad_total, estado INTO v_total, v_estado FROM recursos WHERE id = NEW.recurso_id FOR UPDATE;
    IF v_estado <> 'OPERATIVO' THEN
        RAISE EXCEPTION 'Solo se asignan recursos en estado operativo'
            USING ERRCODE = '23TP1';
    END IF;
    SELECT coalesce(sum(cantidad), 0) INTO v_asignadas
    FROM asignaciones_recursos
    WHERE recurso_id = NEW.recurso_id AND fecha_devolucion IS NULL;
    IF v_asignadas + NEW.cantidad > v_total THEN
        RAISE EXCEPTION 'La cantidad supera las unidades disponibles del recurso (%)', v_total - v_asignadas
            USING ERRCODE = '23TP1';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE FUNCTION fn_validar_cambio_recurso() RETURNS trigger AS $$
DECLARE
    v_asignadas BIGINT;
    v_vigentes BIGINT;
BEGIN
    SELECT coalesce(sum(cantidad), 0), count(*) INTO v_asignadas, v_vigentes
    FROM asignaciones_recursos
    WHERE recurso_id = NEW.id AND fecha_devolucion IS NULL;
    IF NEW.cantidad_total < v_asignadas THEN
        RAISE EXCEPTION 'La cantidad total no puede ser menor que las unidades asignadas (%)', v_asignadas
            USING ERRCODE = '23TP1';
    END IF;
    IF NEW.estado = 'DE_BAJA' AND v_vigentes > 0 THEN
        RAISE EXCEPTION 'No se puede dar de baja un recurso con asignaciones vigentes (%)', v_vigentes
            USING ERRCODE = '23TP1';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE FUNCTION fn_validar_devolucion_recurso() RETURNS trigger AS $$
BEGIN
    IF OLD.fecha_devolucion IS NOT NULL THEN
        RAISE EXCEPTION 'La asignación ya fue devuelta y no se modifica'
            USING ERRCODE = '23TP1';
    END IF;
    IF NEW.fecha_devolucion IS NULL
       OR (NEW.id, NEW.recurso_id, NEW.institucion_id, NEW.club_id, NEW.cantidad, NEW.fecha_entrega,
           NEW.registrado_por, NEW.fecha_registro)
          IS DISTINCT FROM
          (OLD.id, OLD.recurso_id, OLD.institucion_id, OLD.club_id, OLD.cantidad, OLD.fecha_entrega,
           OLD.registrado_por, OLD.fecha_registro) THEN
        RAISE EXCEPTION 'Una asignación registrada no se edita; registre su devolución y cree otra'
            USING ERRCODE = '23TP1';
    END IF;
    IF NEW.fecha_devolucion > fn_hoy_guayaquil() THEN
        RAISE EXCEPTION 'La fecha de devolución no puede ser futura'
            USING ERRCODE = '23TP1';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_asignaciones_recursos_validar
    BEFORE INSERT ON asignaciones_recursos
    FOR EACH ROW EXECUTE FUNCTION fn_validar_asignacion_recurso();

CREATE TRIGGER trg_recursos_validar_cambio
    BEFORE UPDATE ON recursos
    FOR EACH ROW EXECUTE FUNCTION fn_validar_cambio_recurso();

CREATE TRIGGER trg_asignaciones_recursos_validar_devolucion
    BEFORE UPDATE ON asignaciones_recursos
    FOR EACH ROW EXECUTE FUNCTION fn_validar_devolucion_recurso();

CREATE TRIGGER trg_recursos_sin_borrado
    BEFORE DELETE ON recursos
    FOR EACH ROW EXECUTE FUNCTION fn_impedir_borrado_historial(
        'Los recursos forman parte del inventario y no se eliminan; délos de baja en su lugar');

CREATE TRIGGER trg_asignaciones_recursos_sin_borrado
    BEFORE DELETE ON asignaciones_recursos
    FOR EACH ROW EXECUTE FUNCTION fn_impedir_borrado_historial(
        'Las asignaciones forman parte del historial del recurso y no se eliminan; registre su devolución');
