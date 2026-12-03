package ec.edu.ups.tipi.respaldos.restauracion;

public class FalloRestauracion extends Exception {

    private final int codigo;

    public FalloRestauracion(int codigo, String mensaje) {
        super(mensaje);
        this.codigo = codigo;
    }

    public FalloRestauracion(int codigo, String mensaje, Throwable causa) {
        super(mensaje, causa);
        this.codigo = codigo;
    }

    public int codigo() {
        return codigo;
    }
}
