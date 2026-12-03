package ec.edu.ups.tipi.respaldos.dto;

import ec.edu.ups.tipi.respaldos.EstadoRespaldo;
import ec.edu.ups.tipi.respaldos.OrigenRespaldo;
import ec.edu.ups.tipi.respaldos.Respaldo;
import ec.edu.ups.tipi.respaldos.ResultadoVerificacion;

import java.time.Instant;

public record RespaldoResponse(Long id,
                               String nombreArchivo,
                               OrigenRespaldo origen,
                               EstadoRespaldo estado,
                               Long usuarioId,
                               String solicitadoPor,
                               Instant inicio,
                               Instant fin,
                               Long tamanoBytes,
                               String sha256,
                               String versionEsquema,
                               Integer cantidadArchivos,
                               String huellaClave,
                               String mensajeError,
                               Instant verificadoEn,
                               ResultadoVerificacion verificacion,
                               String verificacionMensaje) {

    public static RespaldoResponse de(Respaldo r, String solicitadoPor) {
        return new RespaldoResponse(r.getId(), r.getNombreArchivo(), r.getOrigen(), r.getEstado(), r.getUsuarioId(),
                solicitadoPor, r.getInicio(), r.getFin(), r.getTamanoBytes(), r.getSha256(), r.getVersionEsquema(),
                r.getCantidadArchivos(), r.getHuellaClave(), r.getMensajeError(), r.getVerificadoEn(),
                r.getVerificacion(), r.getVerificacionMensaje());
    }
}
