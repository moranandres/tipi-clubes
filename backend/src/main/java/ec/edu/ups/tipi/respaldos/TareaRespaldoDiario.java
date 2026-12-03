package ec.edu.ups.tipi.respaldos;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class TareaRespaldoDiario {

    private final RespaldoService service;

    @Scheduled(cron = "${tipi.respaldos.cron}", zone = RespaldoPropiedades.ZONA_HORARIA)
    public void ejecutar() {
        try {
            service.ejecutarProgramado();
        } catch (RuntimeException e) {
            log.error("No se pudo iniciar el respaldo programado: {}", e.getMessage());
        }
    }
}
