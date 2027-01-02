package ec.edu.ups.tipi.almacenamiento;

import org.springframework.core.io.Resource;

public record DocumentoDescarga(Resource recurso, String tipoMime, String nombre, long tamano) {
}