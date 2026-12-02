package ec.edu.ups.tipi.reportes;

public record Porcentaje(double valor) {

    public static Porcentaje de(Double valor) {
        return valor == null ? null : new Porcentaje(valor);
    }

    public double fraccion() {
        return valor / 100d;
    }
}
