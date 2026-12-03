package ec.edu.ups.tipi.respaldos;

public class ErrorRespaldo extends RuntimeException {

    public ErrorRespaldo(String mensaje) {
        super(mensaje);
    }

    public ErrorRespaldo(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
