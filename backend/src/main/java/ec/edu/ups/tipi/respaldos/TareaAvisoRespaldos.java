package ec.edu.ups.tipi.respaldos;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class TareaAvisoRespaldos {

    private final AvisosRespaldos avisos;

    @Scheduled(cron = "${tipi.correo.avisos-cron}", zone = RespaldoPropiedades.ZONA_HORARIA)
    public void ejecutar() {
        try {
            avisos.revisarAtrasados();
        } catch (RuntimeException e) {
            log.error("No se pudo revisar si los respaldos están al día: {}", e.getMessage(), e);
        }
    }
}
