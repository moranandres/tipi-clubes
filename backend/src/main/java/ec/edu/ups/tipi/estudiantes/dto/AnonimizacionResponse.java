package ec.edu.ups.tipi.estudiantes.dto;

import java.util.List;

public record AnonimizacionResponse(
        EstudianteResponse estudiante,
        int autorizacionesDepuradas,
        int documentosDeAutorizacionEliminados,
        int pdfDeCertificadosEliminados,
        int fotografiasEliminadas,
        int textosPropiosRetirados,
        int textosCompartidosCorregidos,
        List<TextoPorRevisarResponse> textosPorRevisar) {
}
