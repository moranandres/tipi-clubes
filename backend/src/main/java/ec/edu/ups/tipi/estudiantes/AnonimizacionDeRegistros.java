package ec.edu.ups.tipi.estudiantes;

import ec.edu.ups.tipi.almacenamiento.AlmacenamientoArchivos;
import ec.edu.ups.tipi.estudiantes.dto.TextoPorRevisarResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
class AnonimizacionDeRegistros {

    static final String TEXTO_RETIRADO = "Texto retirado al anonimizar al estudiante.";
    static final String VARIABLE_DE_CONTEXTO = "tipi.anonimizacion_estudiante";

    private static final int SIN_LIMITE = Integer.MAX_VALUE;
    private static final String PLEGADO_ORIGEN = "áàâäéèêëíìîïóòôöúùûüñç";
    private static final String PLEGADO_DESTINO = "aaaaeeeeiiiioooouuuunc";
    private static final String CLUBES = "club_id in (select club_id from inscripciones where estudiante_id = ?)";
    private static final String PARTICIPACIONES = "(estudiante_id = ? or " + CLUBES + ")";

    private static final List<Propios> PROPIOS = List.of(
            new Propios("asistencias", "estudiante_id = ?", "observacion", "motivo_correccion"),
            new Propios("asistencia_correcciones",
                    "asistencia_id in (select id from asistencias where estudiante_id = ?)",
                    "observacion_anterior", "observacion_nueva", "motivo"),
            new Propios("avances", "alcance = 'ESTUDIANTE' and estudiante_id = ?",
                    "resultados", "logros", "dificultades", "proximos_pasos", "motivo_anulacion"),
            new Propios("solicitudes_inscripcion", "estudiante_id = ?",
                    "motivacion", "conocimientos", "experiencia_previa", "observacion_resolucion"),
            new Propios("solicitudes_retiro",
                    "inscripcion_id in (select id from inscripciones where estudiante_id = ?)",
                    "motivo", "observacion_resolucion"),
            new Propios("participaciones_competencia", "estudiante_id = ?", "observaciones"),
            new Propios("certificados", "estudiante_id = ?", "motivo_anulacion"));

    private static final List<Compartido> COMPARTIDOS = List.of(
            new Compartido("asistencias", CLUBES, "observacion", 500),
            new Compartido("asistencias", CLUBES, "motivo_correccion", 500),
            new Compartido("asistencia_correcciones", "asistencia_id in (select id from asistencias where " + CLUBES + ")",
                    "observacion_anterior", 500),
            new Compartido("asistencia_correcciones", "asistencia_id in (select id from asistencias where " + CLUBES + ")",
                    "observacion_nueva", 500),
            new Compartido("asistencia_correcciones", "asistencia_id in (select id from asistencias where " + CLUBES + ")",
                    "motivo", 500),
            new Compartido("evidencias", CLUBES, "titulo", 150),
            new Compartido("evidencias", CLUBES, "descripcion", 1000),
            new Compartido("evidencias", CLUBES, "archivo_nombre", 150),
            new Compartido("evidencias", CLUBES, "motivo_retiro", 500),
            new Compartido("proyectos", CLUBES, "titulo", 150),
            new Compartido("proyectos", CLUBES, "objetivo", 1000),
            new Compartido("proyectos", CLUBES, "descripcion", 4000),
            new Compartido("proyectos", CLUBES, "resultado_final", 2000),
            new Compartido("proyectos", CLUBES, "motivo_cancelacion", 500),
            new Compartido("avances", CLUBES, "resultados", 2000),
            new Compartido("avances", CLUBES, "logros", 2000),
            new Compartido("avances", CLUBES, "dificultades", 2000),
            new Compartido("avances", CLUBES, "proximos_pasos", 1000),
            new Compartido("avances", CLUBES, "motivo_anulacion", 500),
            new Compartido("actividades", CLUBES, "tema", 200),
            new Compartido("actividades", CLUBES, "objetivo", SIN_LIMITE),
            new Compartido("actividades", CLUBES, "descripcion", SIN_LIMITE),
            new Compartido("actividades", CLUBES, "lugar", 150),
            new Compartido("actividades", CLUBES, "resumen_ejecucion", SIN_LIMITE),
            new Compartido("actividades", CLUBES, "observaciones", SIN_LIMITE),
            new Compartido("actividades", CLUBES, "motivo_cancelacion", 500),
            new Compartido("club_cambios_estado", CLUBES, "motivo", 255),
            new Compartido("curso_cambios_estado", "curso_id in (select id from cursos where " + CLUBES + ")",
                    "motivo", 255),
            new Compartido("actividad_reprogramaciones",
                    "actividad_id in (select id from actividades where " + CLUBES + ")", "motivo", 500),
            new Compartido("solicitudes_inscripcion", CLUBES, "motivacion", SIN_LIMITE),
            new Compartido("solicitudes_inscripcion", CLUBES, "conocimientos", SIN_LIMITE),
            new Compartido("solicitudes_inscripcion", CLUBES, "experiencia_previa", SIN_LIMITE),
            new Compartido("solicitudes_inscripcion", CLUBES, "observacion_resolucion", 500),
            new Compartido("solicitudes_retiro", "inscripcion_id in (select id from inscripciones where " + CLUBES + ")",
                    "motivo", 500),
            new Compartido("solicitudes_retiro", "inscripcion_id in (select id from inscripciones where " + CLUBES + ")",
                    "observacion_resolucion", 500),
            new Compartido("participaciones_competencia", PARTICIPACIONES, "observaciones", SIN_LIMITE),
            new Compartido("participaciones_competencia", PARTICIPACIONES, "equipo_nombre", 150),
            new Compartido("participaciones_competencia", PARTICIPACIONES, "reconocimiento", 100),
            new Compartido("certificados", CLUBES, "motivo_anulacion", 500));

    private final JdbcTemplate jdbc;
    private final AlmacenamientoArchivos almacenamiento;

    BuscadorDeNombre buscador(Estudiante estudiante) {
        List<String[]> otras = new ArrayList<>();
        jdbc.query("""
                select nombres, apellidos from estudiantes
                where institucion_id = ? and id <> ? and not anonimizado
                """, fila -> {
            otras.add(new String[] {fila.getString(1), fila.getString(2)});
        }, estudiante.getInstitucionId(), estudiante.getId());
        jdbc.query("select nombres, apellidos from docentes where institucion_id = ?", fila -> {
            otras.add(new String[] {fila.getString(1), fila.getString(2)});
        }, estudiante.getInstitucionId());
        jdbc.query("select nombres, apellidos from usuarios", fila -> {
            otras.add(new String[] {fila.getString(1), fila.getString(2)});
        });
        return BuscadorDeNombre.de(estudiante.getNombres(), estudiante.getApellidos(),
                estudiante.getCodigoInterno(), otras);
    }

    Resultado depurar(Long estudianteId, BuscadorDeNombre buscador, Instant ahora) {
        jdbc.queryForObject("select set_config('" + VARIABLE_DE_CONTEXTO + "', ?, true)", String.class,
                String.valueOf(estudianteId));
        int fotografias = eliminarFotografias(estudianteId, ahora);
        int propios = retirarTextosPropios(estudianteId);
        List<TextoPorRevisarResponse> porRevisar = new ArrayList<>();
        int compartidos = corregirTextosCompartidos(estudianteId, buscador, porRevisar);
        jdbc.queryForObject("select set_config('" + VARIABLE_DE_CONTEXTO + "', '', true)", String.class);
        return new Resultado(fotografias, propios, compartidos, Collections.unmodifiableList(porRevisar));
    }

    private int eliminarFotografias(Long estudianteId, Instant ahora) {
        List<Map<String, Object>> fotografias = jdbc.queryForList("""
                select e.id, e.archivo_ruta, e.archivo_tipo
                from evidencias e
                join evidencia_estudiantes ee on ee.evidencia_id = e.id
                where ee.estudiante_id = ? and e.tipo = 'FOTOGRAFIA' and e.estado = 'ACTIVA'
                  and e.archivo_ruta is not null and e.archivo_eliminado_en is null
                order by e.id
                for update of e
                """, estudianteId);
        for (Map<String, Object> fotografia : fotografias) {
            String nombre = "image/png".equals(fotografia.get("archivo_tipo"))
                    ? "fotografia-eliminada.png" : "fotografia-eliminada.jpg";
            jdbc.update("""
                    update evidencias set archivo_ruta = null, archivo_nombre = ?, archivo_eliminado_en = ?
                    where id = ?
                    """, nombre, Timestamp.from(ahora), ((Number) fotografia.get("id")).longValue());
            almacenamiento.eliminarAlConfirmar((String) fotografia.get("archivo_ruta"));
        }
        return fotografias.size();
    }

    private int retirarTextosPropios(Long estudianteId) {
        int total = 0;
        for (Propios propios : PROPIOS) {
            StringBuilder asignaciones = new StringBuilder();
            StringBuilder condicion = new StringBuilder();
            for (String columna : propios.columnas()) {
                if (!asignaciones.isEmpty()) {
                    asignaciones.append(", ");
                    condicion.append(" or ");
                }
                asignaciones.append(columna).append(" = case when ").append(columna)
                        .append(" is null then null else '").append(TEXTO_RETIRADO).append("' end");
                condicion.append("(").append(columna).append(" is not null and ").append(columna)
                        .append(" <> '").append(TEXTO_RETIRADO).append("')");
            }
            total += jdbc.update("update " + propios.tabla() + " set " + asignaciones
                    + " where " + propios.alcance() + " and (" + condicion + ")", estudianteId);
        }
        return total;
    }

    private int corregirTextosCompartidos(Long estudianteId, BuscadorDeNombre buscador,
                                          List<TextoPorRevisarResponse> porRevisar) {
        List<String> apellidos = new ArrayList<>(buscador.apellidosPlegados());
        if (apellidos.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (Compartido compartido : COMPARTIDOS) {
            String plegado = "translate(lower(" + compartido.columna() + "), '" + PLEGADO_ORIGEN + "', '"
                    + PLEGADO_DESTINO + "')";
            StringBuilder filtro = new StringBuilder();
            List<Object> argumentos = new ArrayList<>();
            for (int marca = compartido.alcance().indexOf('?'); marca >= 0;
                 marca = compartido.alcance().indexOf('?', marca + 1)) {
                argumentos.add(estudianteId);
            }
            for (String apellido : apellidos) {
                if (!filtro.isEmpty()) {
                    filtro.append(" or ");
                }
                filtro.append(plegado).append(" like ?");
                argumentos.add("%" + apellido + "%");
            }
            List<Map<String, Object>> candidatos = jdbc.queryForList("select id, " + compartido.columna()
                    + " as texto from " + compartido.tabla() + " where " + compartido.alcance() + " and "
                    + compartido.columna() + " is not null and (" + filtro + ") order by id", argumentos.toArray());
            for (Map<String, Object> candidato : candidatos) {
                Long id = ((Number) candidato.get("id")).longValue();
                BuscadorDeNombre.Correccion correccion = buscador.corregir((String) candidato.get("texto"),
                        compartido.maximo());
                if (correccion.ambiguo()) {
                    porRevisar.add(new TextoPorRevisarResponse(compartido.tabla(), id, compartido.columna()));
                }
                if (correccion.cambio()) {
                    jdbc.update("update " + compartido.tabla() + " set " + compartido.columna() + " = ? where id = ?",
                            correccion.texto(), id);
                    total++;
                }
            }
        }
        return total;
    }

    record Resultado(int fotografiasEliminadas, int textosPropiosRetirados, int textosCompartidosCorregidos,
                     List<TextoPorRevisarResponse> textosPorRevisar) {
    }

    private record Propios(String tabla, String alcance, String... columnas) {
    }

    private record Compartido(String tabla, String alcance, String columna, int maximo) {
    }
}
