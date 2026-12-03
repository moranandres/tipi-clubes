package ec.edu.ups.tipi.respaldos;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

public record ManifiestoRespaldo(int formato,
                                 String inicio,
                                 String fin,
                                 String zonaHoraria,
                                 String versionAplicacion,
                                 String versionEsquema,
                                 String versionPgDump,
                                 String versionServidor,
                                 int cantidadArchivos,
                                 EntradaManifiesto base,
                                 List<EntradaManifiesto> archivos) {

    public static final int FORMATO = 1;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    public byte[] aJson() {
        return JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(this);
    }

    public static ManifiestoRespaldo desdeJson(byte[] json) throws RespaldoInvalidoException {
        try {
            ManifiestoRespaldo manifiesto = JSON.readValue(json, ManifiestoRespaldo.class);
            if (manifiesto == null || manifiesto.base() == null || manifiesto.archivos() == null) {
                throw new RespaldoInvalidoException("El manifiesto del respaldo está incompleto.");
            }
            return manifiesto;
        } catch (JacksonException e) {
            throw new RespaldoInvalidoException("El manifiesto del respaldo no es un JSON válido.", e);
        }
    }
}
