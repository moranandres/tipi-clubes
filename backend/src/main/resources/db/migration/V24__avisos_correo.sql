CREATE TABLE avisos_correo (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tipo           VARCHAR(25)  NOT NULL,
    respaldo_id    BIGINT       REFERENCES respaldos (id),
    estado         VARCHAR(20)  NOT NULL,
    destinatarios  INTEGER      NOT NULL,
    enviados       INTEGER      NOT NULL DEFAULT 0,
    mensaje_error  VARCHAR(300),
    solicitado_por BIGINT       REFERENCES usuarios (id),
    fecha          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_avisos_correo_tipo CHECK (
        tipo IN ('RESPALDO_FALLIDO', 'VERIFICACION_FALLIDA', 'SIN_RESPALDO_RECIENTE', 'PRUEBA')
    ),
    CONSTRAINT ck_avisos_correo_estado CHECK (estado IN ('ENVIADO', 'FALLIDO', 'OMITIDO', 'SIN_DESTINATARIOS')),
    CONSTRAINT ck_avisos_correo_respaldo CHECK (
        (tipo IN ('RESPALDO_FALLIDO', 'VERIFICACION_FALLIDA')) = (respaldo_id IS NOT NULL)
    ),
    CONSTRAINT ck_avisos_correo_solicitante CHECK ((tipo = 'PRUEBA') = (solicitado_por IS NOT NULL)),
    CONSTRAINT ck_avisos_correo_cantidades CHECK (
        destinatarios >= 0 AND enviados >= 0 AND enviados <= destinatarios
    ),
    CONSTRAINT ck_avisos_correo_resultado CHECK (
        (estado = 'ENVIADO' AND enviados > 0)
        OR (estado = 'FALLIDO' AND enviados = 0 AND destinatarios > 0
            AND mensaje_error IS NOT NULL AND btrim(mensaje_error) <> '')
        OR (estado = 'OMITIDO' AND enviados = 0)
        OR (estado = 'SIN_DESTINATARIOS' AND destinatarios = 0 AND enviados = 0)
    )
);

CREATE INDEX ix_avisos_correo_fecha ON avisos_correo (fecha DESC, id DESC);
CREATE INDEX ix_avisos_correo_tipo_respaldo ON avisos_correo (tipo, respaldo_id);
CREATE INDEX ix_avisos_correo_solicitante ON avisos_correo (solicitado_por, fecha DESC) WHERE solicitado_por IS NOT NULL;
CREATE UNIQUE INDEX ux_avisos_correo_enviado_por_respaldo ON avisos_correo (tipo, respaldo_id)
    WHERE estado = 'ENVIADO' AND respaldo_id IS NOT NULL;

CREATE TRIGGER trg_avisos_correo_solo_insercion
    BEFORE UPDATE OR DELETE ON avisos_correo
    FOR EACH ROW EXECUTE FUNCTION fn_impedir_borrado_historial(
        'El historial de avisos por correo solo admite registros nuevos; no se modifica ni se elimina');
