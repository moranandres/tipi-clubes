package ec.edu.ups.tipi.respaldos.restauracion;

import java.io.IOException;

public class FalloPgRestore extends IOException {

    public FalloPgRestore(String mensaje) {
        super(mensaje);
    }

    public FalloPgRestore(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
