CREATE TABLE respaldos (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nombre_archivo    VARCHAR(60)  NOT NULL,
    origen            VARCHAR(12)  NOT NULL,
    estado            VARCHAR(12)  NOT NULL DEFAULT 'EN_CURSO',
    usuario_id        BIGINT       REFERENCES usuarios (id),
    inicio            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    fin               TIMESTAMPTZ,
    tamano_bytes      BIGINT,
    sha256            VARCHAR(64),
    version_esquema   VARCHAR(50),
    cantidad_archivos INTEGER,
    huella_clave      VARCHAR(16)  NOT NULL,
    mensaje_error     VARCHAR(300),
    CONSTRAINT uq_respaldos_nombre_archivo UNIQUE (nombre_archivo),
    CONSTRAINT ck_respaldos_nombre_archivo CHECK (nombre_archivo ~ '^tipi-respaldo-[0-9]{8}-[0-9]{6}\.tipibak$'),
    CONSTRAINT ck_respaldos_origen CHECK (origen IN ('PROGRAMADO', 'MANUAL')),
    CONSTRAINT ck_respaldos_estado CHECK (estado IN ('EN_CURSO', 'COMPLETADO', 'FALLIDO', 'ELIMINADO')),
    CONSTRAINT ck_respaldos_usuario CHECK ((origen = 'MANUAL') = (usuario_id IS NOT NULL)),
    CONSTRAINT ck_respaldos_fin CHECK ((estado = 'EN_CURSO') = (fin IS NULL) AND (fin IS NULL OR fin >= inicio)),
    CONSTRAINT ck_respaldos_resultado CHECK (
        estado NOT IN ('COMPLETADO', 'ELIMINADO')
        OR (tamano_bytes IS NOT NULL AND sha256 IS NOT NULL AND version_esquema IS NOT NULL
            AND cantidad_archivos IS NOT NULL)
    ),
    CONSTRAINT ck_respaldos_tamano CHECK (tamano_bytes IS NULL OR tamano_bytes > 0),
    CONSTRAINT ck_respaldos_sha256 CHECK (sha256 IS NULL OR sha256 ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_respaldos_cantidad CHECK (cantidad_archivos IS NULL OR cantidad_archivos >= 0),
    CONSTRAINT ck_respaldos_huella CHECK (huella_clave ~ '^[0-9a-f]{16}$'),
    CONSTRAINT ck_respaldos_mensaje CHECK ((estado = 'FALLIDO') = (mensaje_error IS NOT NULL AND btrim(mensaje_error) <> ''))
);

CREATE INDEX ix_respaldos_inicio ON respaldos (inicio DESC, id DESC);
CREATE INDEX ix_respaldos_usuario ON respaldos (usuario_id);
CREATE UNIQUE INDEX ux_respaldos_un_solo_en_curso ON respaldos (estado) WHERE estado = 'EN_CURSO';

CREATE FUNCTION fn_validar_cambio_respaldo() RETURNS trigger AS $$
BEGIN
    IF NEW.estado IS DISTINCT FROM OLD.estado AND NOT (
        (OLD.estado = 'EN_CURSO' AND NEW.estado IN ('COMPLETADO', 'FALLIDO'))
        OR (OLD.estado = 'COMPLETADO' AND NEW.estado = 'ELIMINADO')
    ) THEN
        RAISE EXCEPTION 'Un respaldo no puede pasar del estado % al estado %', OLD.estado, NEW.estado
            USING ERRCODE = '23TP1';
    END IF;
    IF OLD.estado <> 'EN_CURSO' AND (NEW.fin, NEW.tamano_bytes, NEW.sha256, NEW.version_esquema,
            NEW.cantidad_archivos, NEW.mensaje_error)
            IS DISTINCT FROM (OLD.fin, OLD.tamano_bytes, OLD.sha256, OLD.version_esquema,
            OLD.cantidad_archivos, OLD.mensaje_error) THEN
        RAISE EXCEPTION 'Los datos de un respaldo terminado no se modifican'
            USING ERRCODE = '23TP1';
    END IF;
    IF (NEW.nombre_archivo, NEW.origen, NEW.usuario_id, NEW.inicio, NEW.huella_clave)
            IS DISTINCT FROM (OLD.nombre_archivo, OLD.origen, OLD.usuario_id, OLD.inicio, OLD.huella_clave) THEN
        RAISE EXCEPTION 'El nombre, el origen, el solicitante, el inicio y la huella de un respaldo no se modifican'
            USING ERRCODE = '23TP1';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_respaldos_cambio
    BEFORE UPDATE ON respaldos
    FOR EACH ROW EXECUTE FUNCTION fn_validar_cambio_respaldo();

CREATE TRIGGER trg_respaldos_sin_borrado
    BEFORE DELETE ON respaldos
    FOR EACH ROW EXECUTE FUNCTION fn_impedir_borrado_historial(
        'Los registros de respaldos no se eliminan; un respaldo borrado por retención queda en estado ELIMINADO');
