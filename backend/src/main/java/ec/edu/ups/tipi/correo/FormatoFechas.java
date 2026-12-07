package ec.edu.ups.tipi.correo;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class FormatoFechas {

    public static final ZoneId ZONA = ZoneId.of("America/Guayaquil");
    private static final Locale ESPANOL = Locale.forLanguageTag("es-EC");
    private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("d MMM", ESPANOL).withZone(ZONA);
    private static final DateTimeFormatter MOMENTO =
            DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy, HH:mm", ESPANOL).withZone(ZONA);

    private FormatoFechas() {
    }

    public static String dia(Instant instante) {
        return DIA.format(instante).replace(".", "");
    }

    public static String momento(Instant instante) {
        return MOMENTO.format(instante) + " (hora de Guayaquil)";
    }
}
