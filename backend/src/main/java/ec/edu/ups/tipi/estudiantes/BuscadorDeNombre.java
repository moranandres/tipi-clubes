package ec.edu.ups.tipi.estudiantes;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

final class BuscadorDeNombre {

    static final Set<String> PARTICULAS = Set.of("de", "del", "la", "las", "los", "y", "e", "da", "das", "do",
            "dos", "di", "van", "von", "der");
    private static final int MINIMO_EN_MOTIVO = 3;
    private static final String PUNTOS_SUSPENSIVOS = "…";

    private final Set<String> nombres;
    private final Set<String> apellidos;
    private final String codigo;
    private final List<Persona> otras;

    private BuscadorDeNombre(Set<String> nombres, Set<String> apellidos, String codigo, List<Persona> otras) {
        this.nombres = nombres;
        this.apellidos = apellidos;
        this.codigo = codigo;
        this.otras = otras;
    }

    static BuscadorDeNombre de(String nombres, String apellidos, String codigo, List<String[]> otrasPersonas) {
        Set<String> propiosNombres = tokens(nombres);
        Set<String> propiosApellidos = tokens(apellidos);
        Set<String> todos = new LinkedHashSet<>(propiosNombres);
        todos.addAll(propiosApellidos);
        List<Persona> otras = new ArrayList<>();
        for (String[] persona : otrasPersonas) {
            Set<String> n = tokens(persona[0]);
            Set<String> a = tokens(persona[1]);
            if (n.stream().anyMatch(todos::contains) && a.stream().anyMatch(todos::contains)) {
                otras.add(new Persona(n, a));
            }
        }
        return new BuscadorDeNombre(propiosNombres, propiosApellidos, codigo, otras);
    }

    Set<String> apellidosPlegados() {
        return apellidos;
    }

    boolean mencionaAlgunaPalabra(String texto) {
        if (texto == null) {
            return false;
        }
        for (Palabra palabra : palabras(texto)) {
            if (palabra.plegada().length() >= MINIMO_EN_MOTIVO
                    && (nombres.contains(palabra.plegada()) || apellidos.contains(palabra.plegada()))) {
                return true;
            }
        }
        return false;
    }

    Correccion corregir(String texto, int longitudMaxima) {
        if (texto == null || texto.isBlank()) {
            return new Correccion(texto, false, false);
        }
        List<Palabra> palabras = palabras(texto);
        StringBuilder resultado = new StringBuilder();
        int copiadoHasta = 0;
        boolean cambio = false;
        boolean ambiguo = false;
        int i = 0;
        while (i < palabras.size()) {
            if (!esPropia(palabras.get(i).plegada())) {
                i++;
                continue;
            }
            List<Integer> miembros = new ArrayList<>();
            miembros.add(i);
            int ultimo = i;
            int siguiente = i + 1;
            while (siguiente < palabras.size()) {
                int k = siguiente;
                while (k < palabras.size() && PARTICULAS.contains(palabras.get(k).plegada())
                        && unidas(texto, palabras.get(k - 1), palabras.get(k))) {
                    k++;
                }
                if (k < palabras.size() && esPropia(palabras.get(k).plegada())
                        && unidas(texto, palabras.get(k - 1), palabras.get(k))) {
                    miembros.add(k);
                    ultimo = k;
                    siguiente = k + 1;
                } else {
                    break;
                }
            }
            List<String> tramo = miembros.stream().map(indice -> palabras.get(indice).plegada()).toList();
            if (cumpleLaRegla(tramo, nombres, apellidos)) {
                if (otras.stream().anyMatch(p -> p.cubre(tramo))) {
                    ambiguo = true;
                } else {
                    resultado.append(texto, copiadoHasta, palabras.get(i).inicio()).append(codigo);
                    copiadoHasta = palabras.get(ultimo).fin();
                    cambio = true;
                }
            }
            i = ultimo + 1;
        }
        if (!cambio) {
            return new Correccion(texto, false, ambiguo);
        }
        resultado.append(texto, copiadoHasta, texto.length());
        return new Correccion(ajustar(resultado.toString(), longitudMaxima), true, ambiguo);
    }

    private String ajustar(String texto, int longitudMaxima) {
        if (texto.length() <= longitudMaxima) {
            return texto;
        }
        String alFinal = texto.substring(0, longitudMaxima - 1) + PUNTOS_SUSPENSIVOS;
        if (alFinal.contains(codigo)) {
            return alFinal;
        }
        String alInicio = PUNTOS_SUSPENSIVOS + texto.substring(texto.length() - (longitudMaxima - 1));
        if (alInicio.contains(codigo)) {
            return alInicio;
        }
        int ancho = longitudMaxima - 2;
        int desde = Math.max(0, Math.min(texto.indexOf(codigo), texto.length() - ancho));
        return PUNTOS_SUSPENSIVOS + texto.substring(desde, desde + ancho) + PUNTOS_SUSPENSIVOS;
    }

    private boolean esPropia(String palabra) {
        return nombres.contains(palabra) || apellidos.contains(palabra);
    }

    private static boolean cumpleLaRegla(List<String> tramo, Set<String> nombres, Set<String> apellidos) {
        if (tramo.size() < 2) {
            return false;
        }
        for (int a = 0; a < tramo.size(); a++) {
            for (int b = 0; b < tramo.size(); b++) {
                if (a != b && nombres.contains(tramo.get(a)) && apellidos.contains(tramo.get(b))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean unidas(String texto, Palabra anterior, Palabra siguiente) {
        if (siguiente.inicio() <= anterior.fin()) {
            return false;
        }
        for (int p = anterior.fin(); p < siguiente.inicio(); p++) {
            char c = texto.charAt(p);
            if (!Character.isWhitespace(c) && c != '-' && c != '‐' && c != '‑') {
                return false;
            }
        }
        return true;
    }

    static Set<String> tokens(String texto) {
        Set<String> resultado = new LinkedHashSet<>();
        if (texto == null) {
            return resultado;
        }
        for (Palabra palabra : palabras(texto)) {
            if (palabra.plegada().length() >= 2 && !PARTICULAS.contains(palabra.plegada())) {
                resultado.add(palabra.plegada());
            }
        }
        return resultado;
    }

    static String plegar(String texto) {
        StringBuilder plegado = new StringBuilder();
        String descompuesto = Normalizer.normalize(texto, Normalizer.Form.NFD);
        for (int p = 0; p < descompuesto.length(); p++) {
            char c = descompuesto.charAt(p);
            if (Character.getType(c) != Character.NON_SPACING_MARK) {
                plegado.append(Character.toLowerCase(c));
            }
        }
        return plegado.toString();
    }

    private static List<Palabra> palabras(String texto) {
        List<Palabra> resultado = new ArrayList<>();
        int p = 0;
        while (p < texto.length()) {
            if (!esLetra(texto.charAt(p))) {
                p++;
                continue;
            }
            int inicio = p;
            while (p < texto.length() && (esLetra(texto.charAt(p))
                    || Character.getType(texto.charAt(p)) == Character.NON_SPACING_MARK)) {
                p++;
            }
            resultado.add(new Palabra(inicio, p, plegar(texto.substring(inicio, p))));
        }
        return resultado;
    }

    private static boolean esLetra(char c) {
        return Character.isLetter(c);
    }

    record Correccion(String texto, boolean cambio, boolean ambiguo) {
    }

    private record Palabra(int inicio, int fin, String plegada) {
    }

    private record Persona(Set<String> nombres, Set<String> apellidos) {

        boolean cubre(List<String> tramo) {
            for (String palabra : tramo) {
                if (!nombres.contains(palabra) && !apellidos.contains(palabra)) {
                    return false;
                }
            }
            return cumpleLaRegla(tramo, nombres, apellidos);
        }
    }
}
