package ec.edu.ups.tipi.instituciones.dto;

import ec.edu.ups.tipi.instituciones.DocumentoAdhesion;
import ec.edu.ups.tipi.instituciones.TipoDocumentoAdhesion;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;

public record DocumentoAdhesionResponse(
        Long id,
        TipoDocumentoAdhesion tipo,
        String referencia,
        LocalDate fechaDocumento,
        Instant fechaRegistro,
        boolean retirado,
        String archivoNombre,
        String archivoTipo,
        Long archivoTamano,
        String archivoHash,
        String registradoPor,
        String motivoRetiro,
        String retiradoPor,
        Instant fechaRetiro) {

    public static DocumentoAdhesionResponse completa(DocumentoAdhesion d, Map<Long, String> usuarios) {
        return new DocumentoAdhesionResponse(d.getId(), d.getTipo(), d.getReferencia(), d.getFechaDocumento(),
                d.getFechaRegistro(), d.getFechaRetiro() != null, d.getArchivoNombre(), d.getArchivoTipo(),
                d.getArchivoTamano(), d.getArchivoHash(), usuarios.get(d.getRegistradoPor()), d.getMotivoRetiro(),
                d.getRetiradoPor() == null ? null : usuarios.get(d.getRetiradoPor()), d.getFechaRetiro());
    }

    public static DocumentoAdhesionResponse minima(DocumentoAdhesion d) {
        return new DocumentoAdhesionResponse(d.getId(), d.getTipo(), d.getReferencia(), d.getFechaDocumento(),
                d.getFechaRegistro(), d.getFechaRetiro() != null, null, null, null, null, null, null, null, null);
    }
}
