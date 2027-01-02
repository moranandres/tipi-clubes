CREATE TABLE institucion_documentos_adhesion (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    institucion_id  BIGINT       NOT NULL REFERENCES instituciones (id),
    tipo            VARCHAR(20)  NOT NULL,
    referencia      VARCHAR(150) NOT NULL,
    fecha_documento DATE         NOT NULL,
    archivo_ruta    VARCHAR(500),
    archivo_nombre  VARCHAR(150) NOT NULL,
    archivo_tipo    VARCHAR(50)  NOT NULL,
    archivo_tamano  BIGINT       NOT NULL,
    archivo_hash    VARCHAR(64)  NOT NULL,
    registrado_por  BIGINT       NOT NULL REFERENCES usuarios (id),
    fecha_registro  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    motivo_retiro   VARCHAR(500),
    retirado_por    BIGINT       REFERENCES usuarios (id),
    fecha_retiro    TIMESTAMPTZ,
    CONSTRAINT ck_documentos_adhesion_tipo CHECK (
        tipo IN ('CONVENIO', 'CARTA_COMPROMISO', 'ACTA', 'OFICIO', 'OTRO')
    ),
    CONSTRAINT ck_documentos_adhesion_textos CHECK (btrim(referencia) <> '' AND btrim(archivo_nombre) <> ''),
    CONSTRAINT ck_documentos_adhesion_archivo CHECK (
        archivo_hash ~ '^[0-9a-f]{64}$'
        AND archivo_tipo IN ('application/pdf', 'image/jpeg', 'image/png')
        AND archivo_tamano BETWEEN 1 AND 5242880
    ),
    CONSTRAINT ck_documentos_adhesion_retiro CHECK (
        (fecha_retiro IS NULL AND motivo_retiro IS NULL AND retirado_por IS NULL
            AND archivo_ruta IS NOT NULL AND btrim(archivo_ruta) <> '')
        OR (fecha_retiro IS NOT NULL AND motivo_retiro IS NOT NULL AND btrim(motivo_retiro) <> ''
            AND retirado_por IS NOT NULL AND archivo_ruta IS NULL)
    )
);

CREATE UNIQUE INDEX ux_documentos_adhesion_archivo_vigente
    ON institucion_documentos_adhesion (institucion_id, archivo_hash)
    WHERE fecha_retiro IS NULL;
CREATE INDEX ix_documentos_adhesion_institucion ON institucion_documentos_adhesion (institucion_id);

CREATE FUNCTION fn_validar_documento_adhesion() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.fecha_retiro IS NOT NULL THEN
            RAISE EXCEPTION 'Todo documento de respaldo se registra primero como vigente'
                USING ERRCODE = '23TP1';
        END IF;
        IF NEW.fecha_documento > fn_hoy_guayaquil() THEN
            RAISE EXCEPTION 'La fecha del documento no puede ser futura'
                USING ERRCODE = '23TP1';
        END IF;
        RETURN NEW;
    END IF;

    IF OLD.fecha_retiro IS NOT NULL THEN
        RAISE EXCEPTION 'El documento de respaldo ya fue retirado y no se modifica'
            USING ERRCODE = '23TP1';
    END IF;
    IF NEW.fecha_retiro IS NULL
       OR (NEW.id, NEW.institucion_id, NEW.tipo, NEW.referencia, NEW.fecha_documento, NEW.archivo_nombre,
           NEW.archivo_tipo, NEW.archivo_tamano, NEW.archivo_hash, NEW.registrado_por, NEW.fecha_registro)
          IS DISTINCT FROM
          (OLD.id, OLD.institucion_id, OLD.tipo, OLD.referencia, OLD.fecha_documento, OLD.archivo_nombre,
           OLD.archivo_tipo, OLD.archivo_tamano, OLD.archivo_hash, OLD.registrado_por, OLD.fecha_registro) THEN
        RAISE EXCEPTION 'Un documento de respaldo registrado no se edita; retírelo y cargue otro'
            USING ERRCODE = '23TP1';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_documentos_adhesion_validar
    BEFORE INSERT OR UPDATE ON institucion_documentos_adhesion
    FOR EACH ROW EXECUTE FUNCTION fn_validar_documento_adhesion();

CREATE TRIGGER trg_documentos_adhesion_sin_borrado
    BEFORE DELETE ON institucion_documentos_adhesion
    FOR EACH ROW EXECUTE FUNCTION fn_impedir_borrado_historial(
        'Los documentos de respaldo forman parte del historial de la institución y no se eliminan; retírelo en su lugar');
