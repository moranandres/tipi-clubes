ALTER TABLE respaldos
    ADD COLUMN verificado_en        TIMESTAMPTZ,
    ADD COLUMN verificacion         VARCHAR(10),
    ADD COLUMN verificacion_mensaje VARCHAR(300),
    ADD CONSTRAINT ck_respaldos_verificacion CHECK (verificacion IS NULL OR verificacion IN ('CORRECTA', 'FALLIDA')),
    ADD CONSTRAINT ck_respaldos_verificacion_coherente CHECK (
        num_nulls(verificado_en, verificacion) IN (0, 2)
        AND (verificacion_mensaje IS NULL OR verificacion = 'FALLIDA')
        AND (verificacion IS DISTINCT FROM 'FALLIDA'
            OR (verificacion_mensaje IS NOT NULL AND btrim(verificacion_mensaje) <> ''))
    ),
    ADD CONSTRAINT ck_respaldos_verificacion_estado CHECK (
        verificacion IS NULL OR (estado IN ('COMPLETADO', 'ELIMINADO') AND verificado_en >= fin)
    );

CREATE FUNCTION fn_validar_verificacion_respaldo() RETURNS trigger AS $$
BEGIN
    IF (NEW.verificado_en, NEW.verificacion, NEW.verificacion_mensaje)
            IS DISTINCT FROM (OLD.verificado_en, OLD.verificacion, OLD.verificacion_mensaje) THEN
        IF OLD.estado <> 'COMPLETADO' OR NEW.estado <> 'COMPLETADO' THEN
            RAISE EXCEPTION 'La verificación solo se registra en un respaldo COMPLETADO'
                USING ERRCODE = '23TP1';
        END IF;
        IF OLD.verificado_en IS NOT NULL AND (NEW.verificado_en IS NULL OR NEW.verificado_en < OLD.verificado_en) THEN
            RAISE EXCEPTION 'La verificación de un respaldo no se borra ni retrocede en el tiempo'
                USING ERRCODE = '23TP1';
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_respaldos_verificacion
    BEFORE UPDATE ON respaldos
    FOR EACH ROW EXECUTE FUNCTION fn_validar_verificacion_respaldo();
