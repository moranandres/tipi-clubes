package ec.edu.ups.tipi.common;

import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

public final class Respuestas {

    private Respuestas() {
    }

    public static <T> ResponseEntity<T> creado(Object id, T cuerpo) {
        return ResponseEntity.created(ubicacion(id)).body(cuerpo);
    }

    public static <T> ResponseEntity<T> creadoEn(String ruta, Object id, T cuerpo) {
        URI ubicacion = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path(ruta)
                .path("/{id}")
                .buildAndExpand(id)
                .toUri();
        return ResponseEntity.created(ubicacion).body(cuerpo);
    }

    public static ResponseEntity<Void> sinContenido() {
        return ResponseEntity.noContent().build();
    }

    public static ResponseEntity<Void> aceptado() {
        return ResponseEntity.accepted().build();
    }

    public static <T> ResponseEntity<T> aceptado(Object id, T cuerpo) {
        return ResponseEntity.accepted().location(ubicacion(id)).body(cuerpo);
    }

    private static URI ubicacion(Object id) {
        return ServletUriComponentsBuilder.fromCurrentRequestUri()
                .path("/{id}")
                .buildAndExpand(id)
                .toUri();
    }
}
