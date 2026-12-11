package ec.edu.ups.tipi.correo.dto;

import ec.edu.ups.tipi.correo.AvisoCorreo;
import ec.edu.ups.tipi.correo.EstadoAviso;
import ec.edu.ups.tipi.correo.TipoAviso;

import java.time.Instant;

public record AvisoCorreoResponse(Long id,
                                  TipoAviso tipo,
                                  EstadoAviso estado,
                                  Long respaldoId,
                                  Long certificadoId,
                                  int destinatarios,
                                  int enviados,
                                  String mensajeError,
                                  String solicitadoPor,
                                  Instant fecha) {

    public static AvisoCorreoResponse de(AvisoCorreo aviso, String solicitadoPor) {
        return new AvisoCorreoResponse(aviso.getId(), aviso.getTipo(), aviso.getEstado(), aviso.getRespaldoId(),
                aviso.getCertificadoId(), aviso.getDestinatarios(), aviso.getEnviados(), aviso.getMensajeError(),
                solicitadoPor, aviso.getFecha());
    }
}
