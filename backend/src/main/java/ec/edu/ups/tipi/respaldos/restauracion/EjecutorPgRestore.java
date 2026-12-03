package ec.edu.ups.tipi.respaldos.restauracion;

import java.io.IOException;
import java.io.OutputStream;

public interface EjecutorPgRestore {

    String version() throws IOException;

    void restaurar(EscritorVolcado escritor) throws IOException;

    @FunctionalInterface
    interface EscritorVolcado {
        void escribir(OutputStream entradaEstandar) throws IOException;
    }
}
