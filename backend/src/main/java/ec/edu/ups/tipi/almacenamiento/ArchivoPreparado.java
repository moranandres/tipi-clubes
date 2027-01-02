package ec.edu.ups.tipi.almacenamiento;

public record ArchivoPreparado(byte[] contenido, TipoArchivo tipo, String nombreOriginal) {
}
