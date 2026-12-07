package ec.edu.ups.tipi.correo.dto;

import ec.edu.ups.tipi.correo.ModoSeguridad;

public record EstadoCorreoResponse(String servidor,
                                   int puerto,
                                   ModoSeguridad seguridad,
                                   String remitente,
                                   boolean autenticacion,
                                   int tiempoEsperaSegundos,
                                   int destinatarios,
                                   int administradores,
                                   int adicionales,
                                   int direccionesDeEjemplo,
                                   String correoDePrueba,
                                   int pruebasPermitidas,
                                   int minutosEntrePruebas,
                                   AvisoCorreoResponse ultimoAviso,
                                   AvisoCorreoResponse ultimaPrueba) {
}
