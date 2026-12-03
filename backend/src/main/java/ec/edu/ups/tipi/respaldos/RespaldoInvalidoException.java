package ec.edu.ups.tipi.respaldos;

import java.io.IOException;

public class RespaldoInvalidoException extends IOException {

    public RespaldoInvalidoException(String mensaje) {
        super(mensaje);
    }

    public RespaldoInvalidoException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
