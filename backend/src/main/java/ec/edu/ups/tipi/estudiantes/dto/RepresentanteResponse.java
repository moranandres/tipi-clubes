package ec.edu.ups.tipi.estudiantes.dto;

import ec.edu.ups.tipi.estudiantes.Autorizacion;
import ec.edu.ups.tipi.estudiantes.Parentesco;

public record RepresentanteResponse(String nombres, String apellidos, String cedula,
                                    Parentesco parentesco, String telefono, String correo) {

    private static final int DIGITOS_VISIBLES = 4;

    public static RepresentanteResponse de(Autorizacion a, boolean cedulaCompleta) {
        if (a.getRepresentanteCedula() == null) {
            return null;
        }
        String cedula = cedulaCompleta ? a.getRepresentanteCedula() : enmascarar(a.getRepresentanteCedula());
        return new RepresentanteResponse(a.getRepresentanteNombres(), a.getRepresentanteApellidos(),
                cedula, a.getRepresentanteParentesco(), a.getRepresentanteTelefono(),
                a.getRepresentanteCorreo());
    }

    public static String enmascarar(String cedula) {
        String limpia = cedula.trim();
        if (limpia.length() <= DIGITOS_VISIBLES) {
            return "*".repeat(limpia.length());
        }
        return "*".repeat(limpia.length() - DIGITOS_VISIBLES) + limpia.substring(limpia.length() - DIGITOS_VISIBLES);
    }
}
