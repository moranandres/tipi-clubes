package ec.edu.ups.tipi.docentes.dto;

import ec.edu.ups.tipi.docentes.Docente;

public record DocenteMinimaResponse(Long id, Long institucionId, Long usuarioId, String nombres,
                                    String apellidos, String correo, boolean activo) implements DocenteVista {

    public static DocenteMinimaResponse de(Docente d) {
        return new DocenteMinimaResponse(d.getId(), d.getInstitucionId(), d.getUsuarioId(), d.getNombres(),
                d.getApellidos(), d.getCorreo(), d.isActivo());
    }
}
