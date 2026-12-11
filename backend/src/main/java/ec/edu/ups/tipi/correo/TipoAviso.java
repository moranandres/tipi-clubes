package ec.edu.ups.tipi.correo;

public enum TipoAviso {
    RESPALDO_FALLIDO,
    VERIFICACION_FALLIDA,
    SIN_RESPALDO_RECIENTE,
    PRUEBA,
    CERTIFICADO_ALTERADO,
    CERTIFICADO_SIN_ARCHIVO;

    public boolean deCertificado() {
        return this == CERTIFICADO_ALTERADO || this == CERTIFICADO_SIN_ARCHIVO;
    }
}
