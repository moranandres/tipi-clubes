ALTER TABLE avisos_correo
    ADD COLUMN certificado_id BIGINT REFERENCES certificados (id);

ALTER TABLE avisos_correo
    DROP CONSTRAINT ck_avisos_correo_tipo;

ALTER TABLE avisos_correo
    ADD CONSTRAINT ck_avisos_correo_tipo CHECK (
        tipo IN ('RESPALDO_FALLIDO', 'VERIFICACION_FALLIDA', 'SIN_RESPALDO_RECIENTE', 'PRUEBA', 'CERTIFICADO_ALTERADO')
    );

ALTER TABLE avisos_correo
    ADD CONSTRAINT ck_avisos_correo_certificado CHECK (
        (tipo = 'CERTIFICADO_ALTERADO') = (certificado_id IS NOT NULL)
    );

CREATE UNIQUE INDEX ux_avisos_correo_enviado_por_certificado ON avisos_correo (tipo, certificado_id)
    WHERE estado = 'ENVIADO' AND certificado_id IS NOT NULL;
