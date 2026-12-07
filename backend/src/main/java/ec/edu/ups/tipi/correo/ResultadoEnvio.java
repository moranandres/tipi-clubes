package ec.edu.ups.tipi.correo;

public record ResultadoEnvio(int destinatarios, int enviados, String error) {

    public boolean todosEnviados() {
        return destinatarios > 0 && enviados == destinatarios;
    }

    public boolean algunoEnviado() {
        return enviados > 0;
    }
}
