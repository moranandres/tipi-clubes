package ec.edu.ups.tipi.respaldos.restauracion;

import java.io.Console;

public interface Entorno {

    String variable(String nombre);

    char[] leerOculto(String indicacion);

    static Entorno delSistema() {
        return new Entorno() {
            @Override
            public String variable(String nombre) {
                return System.getenv(nombre);
            }

            @Override
            public char[] leerOculto(String indicacion) {
                Console consola = System.console();
                return consola == null ? null : consola.readPassword("%s", indicacion);
            }
        };
    }
}
