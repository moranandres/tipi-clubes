package ec.edu.ups.tipi.respaldos.dto;

import java.time.OffsetDateTime;

public record EstadoRespaldosResponse(boolean habilitado,
                                      boolean claveConfigurada,
                                      String huellaClave,
                                      String cron,
                                      String zonaHoraria,
                                      OffsetDateTime proximaEjecucion,
                                      int retencionDias,
                                      int completadosProtegidos,
                                      boolean hayEnCurso,
                                      RespaldoResponse enCurso,
                                      boolean hayVerificacionEnCurso,
                                      RespaldoResponse enVerificacion,
                                      RespaldoResponse ultimoCompletado,
                                      RespaldoResponse ultimoFallido) {
}
