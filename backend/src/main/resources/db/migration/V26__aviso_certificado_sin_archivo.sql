ALTER TABLE avisos_correo
    DROP CONSTRAINT ck_avisos_correo_tipo;

ALTER TABLE avisos_correo
    ADD CONSTRAINT ck_avisos_correo_tipo CHECK (
        tipo IN ('RESPALDO_FALLIDO', 'VERIFICACION_FALLIDA', 'SIN_RESPALDO_RECIENTE', 'PRUEBA', 'CERTIFICADO_ALTERADO',
                 'CERTIFICADO_SIN_ARCHIVO')
    );

ALTER TABLE avisos_correo
    DROP CONSTRAINT ck_avisos_correo_certificado;

ALTER TABLE avisos_correo
    ADD CONSTRAINT ck_avisos_correo_certificado CHECK (
        (tipo IN ('CERTIFICADO_ALTERADO', 'CERTIFICADO_SIN_ARCHIVO')) = (certificado_id IS NOT NULL)
    );
