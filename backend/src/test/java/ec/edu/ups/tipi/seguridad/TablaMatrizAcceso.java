package ec.edu.ups.tipi.seguridad;

import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.seguridad.EscenarioMatriz.Modulo;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;

public final class TablaMatrizAcceso {

    public static final String ADMIN = "ADMIN";
    public static final String COORDINADOR = "COORDINADOR";
    public static final String CONSULTA = "CONSULTA";
    public static final String RESPONSABLE = "RESP_INSTITUCIONAL";
    public static final String DOCENTE = "DOCENTE";

    static final Set<String> LECTURA = Set.of(ADMIN, COORDINADOR, CONSULTA, RESPONSABLE, DOCENTE);
    static final Set<String> GESTION = Set.of(ADMIN, RESPONSABLE, DOCENTE);
    static final Set<String> SIN_DOCENTE = Set.of(ADMIN, COORDINADOR, CONSULTA, RESPONSABLE);
    static final Set<String> INSTITUCIONAL = Set.of(ADMIN, RESPONSABLE);
    static final Set<String> SOLO_ADMIN = Set.of(ADMIN);
    static final Set<String> AUDITORIA = Set.of(ADMIN, CONSULTA);
    static final Set<String> INVENTARIO = Set.of(ADMIN, COORDINADOR, CONSULTA);

    public static final Map<String, String> EXCLUSIONES;
    public static final List<Operacion> OPERACIONES;
    public static final List<CasoCruzado> CRUZADOS;

    static {
        Map<String, String> exclusiones = new LinkedHashMap<>();
        exclusiones.put("/api/auth/**", "Autenticación y sesión propias del usuario; cubiertas por RevocacionDeSesionesTest");
        exclusiones.put("/api/publico/**", "Rutas públicas sin sesión que no exponen datos personales; cubiertas por CertificadoAlteradoTest y EstadisticasPublicasServiceTest");
        EXCLUSIONES = Collections.unmodifiableMap(exclusiones);
        OPERACIONES = List.copyOf(operaciones());
        CRUZADOS = List.copyOf(cruzados());
    }

    private TablaMatrizAcceso() {
    }

    public enum Tipo {
        LECTURA, LISTADO, RESUMEN, DESCARGA, REPORTE, ESCRITURA, CATALOGO, ADMINISTRATIVO
    }

    public enum Alcance {
        INSTITUCION, CLUB, GLOBAL
    }

    public record Peticion(String ruta, Object cuerpo, Map<String, String> campos, byte[] archivo, String sql,
                           Object[] argumentos) {

        boolean multipart() {
            return archivo != null;
        }
    }

    public record Operacion(String metodo, String plantilla, Tipo tipo, Set<String> roles, Alcance alcance,
                            BiFunction<EscenarioMatriz, Modulo, Peticion> peticion) {

        public String clave() {
            return metodo + " " + plantilla;
        }

        @Override
        public String toString() {
            return clave();
        }
    }

    public record CasoCruzado(String nombre, String metodo, String plantilla, Set<String> roles,
                              Function<EscenarioMatriz, Peticion> conIdAjeno,
                              Function<EscenarioMatriz, Peticion> control) {

        @Override
        public String toString() {
            return nombre;
        }
    }

    private static List<Operacion> operaciones() {
        List<Operacion> lista = new ArrayList<>();
        String hoy = LocalDate.now().toString();
        String futuro = LocalDate.now().plusDays(14).toString();
        String lejano = LocalDate.now().plusDays(40).toString();
        String pasado = LocalDate.now().minusDays(2).toString();

        lista.add(op("GET", "/api/actividades", Tipo.LISTADO, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/actividades?institucionId=" + m.institucion() + "&clubId=" + m.club() + "&tamano=100")));
        lista.add(op("GET", "/api/actividades/{id}", Tipo.LECTURA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/actividades/" + m.actividad())));
        lista.add(op("GET", "/api/actividades/{id}/reprogramaciones", Tipo.LECTURA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/actividades/" + m.actividad() + "/reprogramaciones")));
        lista.add(op("POST", "/api/actividades", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/actividades", mapa("clubId", m.club(), "fecha", futuro, "horaInicio", "15:00",
                        "horaFin", "16:00", "tema", "Tema intruso", "objetivo", "Objetivo intruso"),
                        "select count(*) from actividades where club_id = ?", m.club())));
        lista.add(op("PUT", "/api/actividades/{id}", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/actividades/" + m.actividadProgramada(), mapa("fecha", futuro,
                        "horaInicio", "15:00", "horaFin", "16:00", "tema", "Tema intruso", "objetivo", "Objetivo intruso",
                        "motivoReprogramacion", "Cambio de aula por mantenimiento del laboratorio"),
                        "select * from actividades where id = ?", m.actividadProgramada())));
        lista.add(op("PUT", "/api/actividades/{id}/ejecucion", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/actividades/" + m.actividadProgramada() + "/ejecucion",
                        mapa("resumen", "Resumen intruso", "contenidoIds", List.of(e.contenido())),
                        "select * from actividades where id = ?", m.actividadProgramada())));
        lista.add(op("PATCH", "/api/actividades/{id}/cancelacion", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/actividades/" + m.actividadProgramada() + "/cancelacion",
                        mapa("motivo", "Cancelación intrusa"),
                        "select * from actividades where id = ?", m.actividadProgramada())));
        lista.add(op("DELETE", "/api/actividades/{id}", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/actividades/" + m.actividadProgramada(), null,
                        "select * from actividades where id = ?", m.actividadProgramada())));

        lista.add(op("GET", "/api/contenidos", Tipo.CATALOGO, LECTURA, Alcance.GLOBAL,
                (e, m) -> leer("/api/contenidos")));
        lista.add(op("GET", "/api/contenidos/{id}", Tipo.CATALOGO, LECTURA, Alcance.GLOBAL,
                (e, m) -> leer("/api/contenidos/" + e.contenido())));
        lista.add(op("POST", "/api/contenidos", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/contenidos", mapa("tipo", "HERRAMIENTA", "nombre", "Contenido intruso " + m.marca()),
                        "select count(*) from catalogo_contenidos where nombre like 'Contenido intruso%'")));
        lista.add(op("PUT", "/api/contenidos/{id}", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/contenidos/" + e.contenido(), mapa("tipo", "HERRAMIENTA", "nombre", "Contenido intruso"),
                        "select * from catalogo_contenidos where id = ?", e.contenido())));
        lista.add(op("PATCH", "/api/contenidos/{id}/estado", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/contenidos/" + e.contenido() + "/estado", mapa("activo", false),
                        "select * from catalogo_contenidos where id = ?", e.contenido())));

        lista.add(op("GET", "/api/actividades/{id}/asistencia", Tipo.LECTURA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/actividades/" + m.actividad() + "/asistencia")));
        lista.add(op("PUT", "/api/actividades/{id}/asistencia", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/actividades/" + m.actividad() + "/asistencia",
                        mapa("registros", List.of(mapa("estudianteId", m.estudiante(), "estado", "AUSENTE")),
                                "motivoCorreccion", "Corrección intrusa"),
                        "select * from asistencias where actividad_id = ?", m.actividad())));
        lista.add(op("GET", "/api/actividades/{id}/asistencia/correcciones", Tipo.LECTURA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/actividades/" + m.actividad() + "/asistencia/correcciones")));
        lista.add(op("GET", "/api/asistencias", Tipo.LISTADO, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/asistencias?institucionId=" + m.institucion() + "&clubId=" + m.club() + "&tamano=100")));
        lista.add(op("GET", "/api/asistencias/resumen", Tipo.LECTURA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/asistencias/resumen?clubId=" + m.club())));

        lista.add(op("GET", "/api/auditoria", Tipo.ADMINISTRATIVO, AUDITORIA, Alcance.GLOBAL,
                (e, m) -> leer("/api/auditoria?accion=EVIDENCIA_RETIRADA&entidad=EVIDENCIA&entidadId="
                        + m.evidenciaRetirada())));

        lista.add(op("GET", "/api/avances", Tipo.LISTADO, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/avances?institucionId=" + m.institucion() + "&clubId=" + m.club() + "&tamano=100")));
        lista.add(op("GET", "/api/avances/{id}", Tipo.LECTURA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/avances/" + m.avance())));
        lista.add(op("POST", "/api/avances", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/avances", mapa("clubId", m.club(), "alcance", "CLUB", "fecha", pasado,
                        "resultados", "Resultados intrusos"),
                        "select count(*) from avances where club_id = ?", m.club())));
        lista.add(op("PUT", "/api/avances/{id}", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/avances/" + m.avance(), mapa("fecha", pasado, "resultados", "Resultados intrusos"),
                        "select * from avances where id = ?", m.avance())));
        lista.add(op("POST", "/api/avances/{id}/anulacion", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/avances/" + m.avance() + "/anulacion", mapa("motivo", "Anulación intrusa"),
                        "select * from avances where id = ?", m.avance())));
        lista.add(op("GET", "/api/estudiantes/{id}/progreso", Tipo.LECTURA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/estudiantes/" + m.estudiante() + "/progreso")));
        lista.add(op("GET", "/api/resultados/resumen", Tipo.RESUMEN, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/resultados/resumen?institucionId=" + m.institucion() + "&periodoId=" + m.periodo())));

        lista.add(op("GET", "/api/catalogo/instituciones", Tipo.CATALOGO, LECTURA, Alcance.GLOBAL,
                (e, m) -> leer("/api/catalogo/instituciones?periodoId=" + m.periodo())));
        lista.add(op("GET", "/api/catalogo/clubes", Tipo.CATALOGO, LECTURA, Alcance.GLOBAL,
                (e, m) -> leer("/api/catalogo/clubes?institucionId=" + m.institucion() + "&tamano=100")));
        lista.add(op("GET", "/api/catalogo/clubes/{id}", Tipo.CATALOGO, LECTURA, Alcance.GLOBAL,
                (e, m) -> leer("/api/catalogo/clubes/" + m.club())));

        lista.add(op("GET", "/api/certificados", Tipo.LISTADO, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/certificados?institucionId=" + m.institucion() + "&clubId=" + m.club() + "&tamano=100")));
        lista.add(op("GET", "/api/certificados/{id}", Tipo.LECTURA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/certificados/" + m.certificado())));
        lista.add(op("GET", "/api/certificados/{id}/pdf", Tipo.DESCARGA, GESTION, Alcance.CLUB,
                (e, m) -> leer("/api/certificados/" + m.certificado() + "/pdf")));
        lista.add(op("POST", "/api/certificados", Tipo.ESCRITURA, INSTITUCIONAL, Alcance.CLUB,
                (e, m) -> escribir("/api/certificados", mapa("tipo", "PARTICIPACION_CURSO",
                        "inscripcionCursoId", m.inscripcionCursoFinalizada()),
                        "select count(*) from certificados where inscripcion_curso_id = ?", m.inscripcionCursoFinalizada())));
        lista.add(op("PATCH", "/api/certificados/{id}/anulacion", Tipo.ESCRITURA, INSTITUCIONAL, Alcance.CLUB,
                (e, m) -> escribir("/api/certificados/" + m.certificado() + "/anulacion",
                        mapa("motivo", "Anulación intrusa del certificado"),
                        "select * from certificados where id = ?", m.certificado())));

        lista.add(op("GET", "/api/cursos/{cursoId}/participantes", Tipo.LECTURA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/cursos/" + m.cursoActivo() + "/participantes")));
        lista.add(op("PATCH", "/api/inscripciones-curso/{id}/resultado", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/inscripciones-curso/" + m.inscripcionCursoActiva() + "/resultado",
                        mapa("resultado", "APROBADO"),
                        "select * from inscripciones_curso where id = ?", m.inscripcionCursoActiva())));

        lista.add(op("GET", "/api/clubes", Tipo.LISTADO, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/clubes?institucionId=" + m.institucion() + "&tamano=100")));
        lista.add(op("GET", "/api/clubes/{id}", Tipo.LECTURA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/clubes/" + m.club())));
        lista.add(op("GET", "/api/clubes/{id}/historial-estado", Tipo.LECTURA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/clubes/" + m.club() + "/historial-estado")));
        lista.add(op("GET", "/api/clubes/{id}/cierre", Tipo.LECTURA, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> leer("/api/clubes/" + m.club() + "/cierre")));
        lista.add(op("POST", "/api/clubes", Tipo.ESCRITURA, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/clubes", mapa("institucionId", m.institucion(), "periodoId", m.periodo(),
                        "docenteId", m.docente(), "nombre", "Club intruso", "objetivo", "Objetivo intruso", "cupoMaximo", 10),
                        "select count(*) from clubes where institucion_id = ?", m.institucion())));
        lista.add(op("PUT", "/api/clubes/{id}", Tipo.ESCRITURA, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/clubes/" + m.club(), mapa("docenteId", m.docente(), "nombre", "Club intruso",
                        "objetivo", "Objetivo intruso", "cupoMaximo", 30),
                        "select * from clubes where id = ?", m.club())));
        lista.add(op("PATCH", "/api/clubes/{id}/estado", Tipo.ESCRITURA, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/clubes/" + m.club() + "/estado", mapa("estado", "SUSPENDIDO", "motivo", "Intruso"),
                        "select * from clubes where id = ?", m.club())));

        lista.add(op("GET", "/api/competencias", Tipo.CATALOGO, LECTURA, Alcance.GLOBAL,
                (e, m) -> leer("/api/competencias")));
        lista.add(op("GET", "/api/competencias/{id}", Tipo.CATALOGO, LECTURA, Alcance.GLOBAL,
                (e, m) -> leer("/api/competencias/" + e.competencia())));
        lista.add(op("POST", "/api/competencias", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/competencias", mapa("nombre", "Competencia intrusa " + m.marca()),
                        "select count(*) from competencias where nombre like 'Competencia intrusa%'")));
        lista.add(op("PUT", "/api/competencias/{id}", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/competencias/" + e.competencia(), mapa("nombre", "Competencia intrusa"),
                        "select * from competencias where id = ?", e.competencia())));
        lista.add(op("PATCH", "/api/competencias/{id}/estado", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/competencias/" + e.competencia() + "/estado", mapa("activa", false),
                        "select * from competencias where id = ?", e.competencia())));
        lista.add(op("GET", "/api/competencias/{competenciaId}/ediciones", Tipo.CATALOGO, LECTURA, Alcance.GLOBAL,
                (e, m) -> leer("/api/competencias/" + e.competencia() + "/ediciones")));
        lista.add(op("POST", "/api/competencias/{competenciaId}/ediciones", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/competencias/" + e.competencia() + "/ediciones",
                        mapa("nombre", "Edicion intrusa", "anio", LocalDate.now().getYear()),
                        "select count(*) from ediciones_competencia where competencia_id = ?", e.competencia())));
        lista.add(op("PUT", "/api/competencias/{competenciaId}/ediciones/{id}", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/competencias/" + e.competencia() + "/ediciones/" + e.edicion(),
                        mapa("nombre", "Edicion intrusa", "anio", LocalDate.now().getYear()),
                        "select * from ediciones_competencia where id = ?", e.edicion())));
        lista.add(op("PATCH", "/api/competencias/{competenciaId}/ediciones/{id}/estado", Tipo.ESCRITURA, SOLO_ADMIN,
                Alcance.GLOBAL,
                (e, m) -> escribir("/api/competencias/" + e.competencia() + "/ediciones/" + e.edicion() + "/estado",
                        mapa("activa", false), "select * from ediciones_competencia where id = ?", e.edicion())));
        lista.add(op("GET", "/api/competencias/{competenciaId}/categorias", Tipo.CATALOGO, LECTURA, Alcance.GLOBAL,
                (e, m) -> leer("/api/competencias/" + e.competencia() + "/categorias")));
        lista.add(op("POST", "/api/competencias/{competenciaId}/categorias", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/competencias/" + e.competencia() + "/categorias",
                        mapa("nivel", "BASICA", "nombre", "Categoria intrusa"),
                        "select count(*) from categorias_competencia where competencia_id = ?", e.competencia())));
        lista.add(op("PUT", "/api/competencias/{competenciaId}/categorias/{id}", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/competencias/" + e.competencia() + "/categorias/" + e.categoria(),
                        mapa("nivel", "BASICA", "nombre", "Categoria intrusa"),
                        "select * from categorias_competencia where id = ?", e.categoria())));
        lista.add(op("PATCH", "/api/competencias/{competenciaId}/categorias/{id}/estado", Tipo.ESCRITURA, SOLO_ADMIN,
                Alcance.GLOBAL,
                (e, m) -> escribir("/api/competencias/" + e.competencia() + "/categorias/" + e.categoria() + "/estado",
                        mapa("activa", false), "select * from categorias_competencia where id = ?", e.categoria())));

        lista.add(op("GET", "/api/participaciones-competencia", Tipo.LISTADO, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/participaciones-competencia?institucionId=" + m.institucion() + "&clubId=" + m.club()
                        + "&tamano=100")));
        lista.add(op("GET", "/api/participaciones-competencia/{id}", Tipo.LECTURA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/participaciones-competencia/" + m.participacion())));
        lista.add(op("POST", "/api/participaciones-competencia", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/participaciones-competencia", mapa("inscripcionId", m.inscripcionRetiro(),
                        "edicionId", e.edicion(), "categoriaId", e.categoria()),
                        "select count(*) from participaciones_competencia where inscripcion_id = ?", m.inscripcionRetiro())));
        lista.add(op("PUT", "/api/participaciones-competencia/{id}", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/participaciones-competencia/" + m.participacion(), mapa("equipoNombre", "Equipo intruso"),
                        "select * from participaciones_competencia where id = ?", m.participacion())));
        lista.add(op("DELETE", "/api/participaciones-competencia/{id}", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/participaciones-competencia/" + m.participacion(), null,
                        "select * from participaciones_competencia where id = ?", m.participacion())));

        lista.add(op("GET", "/api/correo/estado", Tipo.ADMINISTRATIVO, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> leer("/api/correo/estado")));
        lista.add(op("POST", "/api/correo/prueba", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/correo/prueba", null, "select count(*) from avisos_correo")));
        lista.add(op("GET", "/api/correo/avisos", Tipo.ADMINISTRATIVO, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> leer("/api/correo/avisos")));

        lista.add(op("GET", "/api/cursos", Tipo.LISTADO, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/cursos?institucionId=" + m.institucion() + "&clubId=" + m.club() + "&tamano=100")));
        lista.add(op("GET", "/api/cursos/{id}", Tipo.LECTURA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/cursos/" + m.cursoActivo())));
        lista.add(op("GET", "/api/cursos/{id}/historial-estado", Tipo.LECTURA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/cursos/" + m.cursoActivo() + "/historial-estado")));
        lista.add(op("POST", "/api/cursos", Tipo.ESCRITURA, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/cursos", curso(m.club(), futuro, lejano),
                        "select count(*) from cursos where club_id = ?", m.club())));
        lista.add(op("PUT", "/api/cursos/{id}", Tipo.ESCRITURA, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/cursos/" + m.cursoActivo(), curso(null, futuro, lejano),
                        "select * from cursos where id = ?", m.cursoActivo())));
        lista.add(op("PATCH", "/api/cursos/{id}/estado", Tipo.ESCRITURA, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/cursos/" + m.cursoActivo() + "/estado", mapa("estado", "CANCELADO", "motivo", "Intruso"),
                        "select * from cursos where id = ?", m.cursoActivo())));
        lista.add(op("DELETE", "/api/cursos/{id}", Tipo.ESCRITURA, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/cursos/" + m.cursoActivo(), null,
                        "select * from cursos where id = ?", m.cursoActivo())));

        lista.add(op("POST", "/api/cursos/{cursoId}/horarios", Tipo.ESCRITURA, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/cursos/" + m.cursoActivo() + "/horarios", horario(),
                        "select count(*) from horarios where curso_id = ?", m.cursoActivo())));
        lista.add(op("PUT", "/api/cursos/{cursoId}/horarios/{horarioId}", Tipo.ESCRITURA, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/cursos/" + m.cursoActivo() + "/horarios/" + m.horario(), horario(),
                        "select * from horarios where id = ?", m.horario())));
        lista.add(op("DELETE", "/api/cursos/{cursoId}/horarios/{horarioId}", Tipo.ESCRITURA, INSTITUCIONAL,
                Alcance.INSTITUCION,
                (e, m) -> escribir("/api/cursos/" + m.cursoActivo() + "/horarios/" + m.horario(), null,
                        "select * from horarios where id = ?", m.horario())));

        lista.add(op("GET", "/api/docentes", Tipo.LISTADO, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/docentes?institucionId=" + m.institucion() + "&tamano=100")));
        lista.add(op("GET", "/api/docentes/cuentas-disponibles", Tipo.LISTADO, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> leer("/api/docentes/cuentas-disponibles?institucionId=" + m.institucion())));
        lista.add(op("GET", "/api/docentes/{id}", Tipo.LECTURA, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/docentes/" + m.docente())));
        lista.add(op("POST", "/api/docentes", Tipo.ESCRITURA, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/docentes", mapa("institucionId", m.institucion(), "nombres", "Docente",
                        "apellidos", "Intruso"), "select count(*) from docentes where institucion_id = ?", m.institucion())));
        lista.add(op("PUT", "/api/docentes/{id}", Tipo.ESCRITURA, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/docentes/" + m.docente(), mapa("nombres", "Docente", "apellidos", "Intruso"),
                        "select * from docentes where id = ?", m.docente())));
        lista.add(op("PATCH", "/api/docentes/{id}/estado", Tipo.ESCRITURA, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/docentes/" + m.docente() + "/estado", mapa("activo", false),
                        "select * from docentes where id = ?", m.docente())));

        lista.add(op("GET", "/api/autorizaciones", Tipo.LISTADO, GESTION, Alcance.INSTITUCION,
                (e, m) -> leer("/api/autorizaciones?institucionId=" + m.institucion() + "&estudianteId=" + m.estudiante()
                        + "&tamano=100")));
        lista.add(op("GET", "/api/estudiantes/{estudianteId}/autorizaciones", Tipo.LECTURA, GESTION, Alcance.INSTITUCION,
                (e, m) -> leer("/api/estudiantes/" + m.estudiante() + "/autorizaciones")));
        lista.add(op("PUT", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}", Tipo.ESCRITURA, GESTION,
                Alcance.INSTITUCION,
                (e, m) -> escribir("/api/estudiantes/" + m.estudiante() + "/autorizaciones/USO_IMAGEN",
                        mapa("estado", "OTORGADA", "fechaRegistro", hoy, "representante", representante()),
                        "select * from autorizaciones_estudiante where estudiante_id = ? order by tipo", m.estudiante())));
        lista.add(op("POST", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}/documento", Tipo.ESCRITURA, GESTION,
                Alcance.INSTITUCION,
                (e, m) -> multipart("/api/estudiantes/" + m.estudiante() + "/autorizaciones/PARTICIPACION/documento",
                        Map.of(), "select * from autorizaciones_estudiante where estudiante_id = ? order by tipo",
                        m.estudiante())));
        lista.add(op("GET", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}/documento", Tipo.DESCARGA, GESTION,
                Alcance.INSTITUCION,
                (e, m) -> leer("/api/estudiantes/" + m.estudiante() + "/autorizaciones/PARTICIPACION/documento")));

        lista.add(op("GET", "/api/estudiantes/cursos", Tipo.CATALOGO, LECTURA, Alcance.GLOBAL,
                (e, m) -> leer("/api/estudiantes/cursos")));
        lista.add(op("GET", "/api/estudiantes", Tipo.LISTADO, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/estudiantes?institucionId=" + m.institucion() + "&tamano=100")));
        lista.add(op("GET", "/api/estudiantes/{id}", Tipo.LECTURA, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/estudiantes/" + m.estudiante())));
        lista.add(op("POST", "/api/estudiantes", Tipo.ESCRITURA, GESTION, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/estudiantes", mapa("institucionId", m.institucion(), "nombres", "Intruso",
                        "apellidos", "Externo", "curso", "EGB_8", "confirmarHomonimo", true),
                        "select count(*) from estudiantes where institucion_id = ?", m.institucion())));
        lista.add(op("PUT", "/api/estudiantes/{id}", Tipo.ESCRITURA, GESTION, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/estudiantes/" + m.estudiante(), mapa("nombres", "Intruso", "apellidos", "Externo",
                        "curso", "EGB_9", "confirmarHomonimo", true),
                        "select * from estudiantes where id = ?", m.estudiante())));
        lista.add(op("PATCH", "/api/estudiantes/{id}/estado", Tipo.ESCRITURA, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/estudiantes/" + m.estudiante() + "/estado", mapa("estado", "RETIRADO"),
                        "select * from estudiantes where id = ?", m.estudiante())));
        lista.add(op("POST", "/api/estudiantes/{id}/anonimizar", Tipo.ESCRITURA, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/estudiantes/" + m.estudiante() + "/anonimizar",
                        mapa("motivo", "Anonimización intrusa"), "select * from estudiantes where id = ?", m.estudiante())));
        lista.add(op("DELETE", "/api/estudiantes/{id}", Tipo.ESCRITURA, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/estudiantes/" + m.estudianteLibre(), null,
                        "select * from estudiantes where id = ?", m.estudianteLibre())));

        lista.add(op("GET", "/api/actividades/{id}/evidencias", Tipo.LECTURA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/actividades/" + m.actividad() + "/evidencias")));
        lista.add(op("POST", "/api/actividades/{id}/evidencias", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> multipart("/api/actividades/" + m.actividad() + "/evidencias",
                        Map.of("tipo", "DOCUMENTO", "titulo", "Evidencia intrusa", "descripcion", "Intrusa",
                                "fechaEvidencia", pasado),
                        "select count(*) from evidencias where actividad_id = ?", m.actividad())));
        lista.add(op("GET", "/api/evidencias", Tipo.LISTADO, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/evidencias?institucionId=" + m.institucion() + "&clubId=" + m.club() + "&tamano=100")));
        lista.add(op("GET", "/api/evidencias/resumen", Tipo.RESUMEN, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/evidencias/resumen?institucionId=" + m.institucion() + "&periodoId=" + m.periodo())));
        lista.add(op("GET", "/api/evidencias/{id}", Tipo.LECTURA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/evidencias/" + m.evidencia())));
        lista.add(op("PUT", "/api/evidencias/{id}", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/evidencias/" + m.evidencia(), mapa("titulo", "Evidencia intrusa",
                        "descripcion", "Intrusa", "fechaEvidencia", pasado),
                        "select * from evidencias where id = ?", m.evidencia())));
        lista.add(op("POST", "/api/evidencias/{id}/retiro", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/evidencias/" + m.evidencia() + "/retiro", mapa("motivo", "Retiro intruso"),
                        "select * from evidencias where id = ?", m.evidencia())));
        lista.add(op("GET", "/api/evidencias/{id}/archivo", Tipo.DESCARGA, GESTION, Alcance.CLUB,
                (e, m) -> leer("/api/evidencias/" + m.evidencia() + "/archivo")));

        lista.add(op("GET", "/api/estudiantes/{id}/historial", Tipo.LECTURA, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/estudiantes/" + m.estudiante() + "/historial")));
        lista.add(op("GET", "/api/inscripciones", Tipo.LISTADO, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/inscripciones?institucionId=" + m.institucion() + "&clubId=" + m.club() + "&tamano=100")));

        lista.add(op("GET", "/api/solicitudes-inscripcion", Tipo.LISTADO, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/solicitudes-inscripcion?institucionId=" + m.institucion() + "&clubId=" + m.club()
                        + "&tamano=100")));
        lista.add(op("GET", "/api/solicitudes-inscripcion/{id}", Tipo.LECTURA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/solicitudes-inscripcion/" + m.solicitudInscripcion())));
        lista.add(op("GET", "/api/solicitudes-inscripcion/{id}/verificacion", Tipo.LECTURA, INSTITUCIONAL,
                Alcance.INSTITUCION,
                (e, m) -> leer("/api/solicitudes-inscripcion/" + m.solicitudInscripcion() + "/verificacion")));
        lista.add(op("POST", "/api/solicitudes-inscripcion", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/solicitudes-inscripcion", mapa("estudianteId", m.estudianteLibre(),
                        "clubId", m.club(), "nivel", "PRINCIPIANTE", "motivacion", "Motivación intrusa del estudiante"),
                        "select count(*) from solicitudes_inscripcion where estudiante_id = ?", m.estudianteLibre())));
        lista.add(op("PATCH", "/api/solicitudes-inscripcion/{id}/revision", Tipo.ESCRITURA, INSTITUCIONAL,
                Alcance.INSTITUCION,
                (e, m) -> escribir("/api/solicitudes-inscripcion/" + m.solicitudInscripcion() + "/revision", null,
                        "select * from solicitudes_inscripcion where id = ?", m.solicitudInscripcion())));
        lista.add(op("PATCH", "/api/solicitudes-inscripcion/{id}/aprobacion", Tipo.ESCRITURA, INSTITUCIONAL,
                Alcance.INSTITUCION,
                (e, m) -> escribir("/api/solicitudes-inscripcion/" + m.solicitudInscripcion() + "/aprobacion",
                        mapa("nivelAsignado", "PRINCIPIANTE"),
                        "select * from solicitudes_inscripcion where id = ?", m.solicitudInscripcion())));
        lista.add(op("PATCH", "/api/solicitudes-inscripcion/{id}/rechazo", Tipo.ESCRITURA, INSTITUCIONAL,
                Alcance.INSTITUCION,
                (e, m) -> escribir("/api/solicitudes-inscripcion/" + m.solicitudInscripcion() + "/rechazo",
                        mapa("motivo", "Rechazo intruso"),
                        "select * from solicitudes_inscripcion where id = ?", m.solicitudInscripcion())));
        lista.add(op("PATCH", "/api/solicitudes-inscripcion/{id}/cancelacion", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/solicitudes-inscripcion/" + m.solicitudInscripcion() + "/cancelacion",
                        mapa("motivo", "Cancelación intrusa"),
                        "select * from solicitudes_inscripcion where id = ?", m.solicitudInscripcion())));

        lista.add(op("GET", "/api/instituciones", Tipo.LISTADO, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/instituciones?q=" + m.marca() + "&tamano=100")));
        lista.add(op("GET", "/api/instituciones/{id}", Tipo.LECTURA, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/instituciones/" + m.institucion())));
        lista.add(op("POST", "/api/instituciones", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/instituciones", mapa("codigoAmie", "09H90000", "nombre", "Institución intrusa",
                        "provincia", "Guayas", "canton", "Guayaquil", "estadoAdhesion", "PENDIENTE"),
                        "select count(*) from instituciones where nombre = 'Institución intrusa'")));
        lista.add(op("PUT", "/api/instituciones/{id}", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/instituciones/" + m.institucion(), mapa("codigoAmie", "09H90000",
                        "nombre", "Institución intrusa", "provincia", "Guayas", "canton", "Guayaquil",
                        "estadoAdhesion", "PENDIENTE"),
                        "select * from instituciones where id = ?", m.institucion())));
        lista.add(op("PUT", "/api/instituciones/{id}/contacto", Tipo.ESCRITURA, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/instituciones/" + m.institucion() + "/contacto",
                        mapa("direccion", "Dirección intrusa", "telefono", "042000000"),
                        "select * from instituciones where id = ?", m.institucion())));
        lista.add(op("PUT", "/api/instituciones/{id}/responsable", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/instituciones/" + m.institucion() + "/responsable",
                        mapa("usuarioId", e.cuentas().responsableB().id()),
                        "select * from instituciones where id = ?", m.institucion())));
        lista.add(op("GET", "/api/instituciones/{id}/documentos-adhesion", Tipo.LISTADO, SIN_DOCENTE,
                Alcance.INSTITUCION,
                (e, m) -> leer("/api/instituciones/" + m.institucion() + "/documentos-adhesion")));
        lista.add(op("POST", "/api/instituciones/{id}/documentos-adhesion", Tipo.ESCRITURA, SOLO_ADMIN,
                Alcance.INSTITUCION,
                (e, m) -> multipart("/api/instituciones/" + m.institucion() + "/documentos-adhesion",
                        Map.of("tipo", "CONVENIO", "referencia", "Convenio intruso", "fechaDocumento", pasado),
                        "select count(*) from institucion_documentos_adhesion where institucion_id = ?",
                        m.institucion())));
        lista.add(op("GET", "/api/instituciones/{id}/documentos-adhesion/{documentoId}/archivo", Tipo.DESCARGA,
                INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> leer("/api/instituciones/" + m.institucion() + "/documentos-adhesion/"
                        + m.documentoAdhesion() + "/archivo")));
        lista.add(op("POST", "/api/instituciones/{id}/documentos-adhesion/{documentoId}/retiro", Tipo.ESCRITURA,
                SOLO_ADMIN, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/instituciones/" + m.institucion() + "/documentos-adhesion/"
                                + m.documentoAdhesion() + "/retiro", mapa("motivo", "Retiro intruso"),
                        "select * from institucion_documentos_adhesion where id = ?", m.documentoAdhesion())));

        lista.add(op("GET", "/api/opciones/instituciones", Tipo.LISTADO, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/opciones/instituciones?q=" + m.marca() + "&limite=50")));
        lista.add(op("GET", "/api/opciones/clubes", Tipo.LISTADO, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/opciones/clubes?institucionId=" + m.institucion() + "&limite=50")));
        lista.add(op("GET", "/api/panel/resumen", Tipo.RESUMEN, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/panel/resumen")));

        lista.add(op("GET", "/api/periodos", Tipo.CATALOGO, LECTURA, Alcance.GLOBAL,
                (e, m) -> leer("/api/periodos")));
        lista.add(op("POST", "/api/periodos", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/periodos", mapa("nombre", "Periodo intruso", "fechaInicio", futuro,
                        "fechaFin", lejano), "select count(*) from periodos_academicos where nombre = 'Periodo intruso'")));
        lista.add(op("PUT", "/api/periodos/{id}", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/periodos/" + e.periodo(), mapa("nombre", "Periodo intruso", "fechaInicio", futuro,
                        "fechaFin", lejano), "select * from periodos_academicos where id = ?", e.periodo())));
        lista.add(op("PATCH", "/api/periodos/{id}/activar", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/periodos/" + e.periodo() + "/activar", null,
                        "select * from periodos_academicos order by id")));

        lista.add(op("GET", "/api/proyectos", Tipo.LISTADO, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/proyectos?institucionId=" + m.institucion() + "&clubId=" + m.club() + "&tamano=100")));
        lista.add(op("GET", "/api/proyectos/{id}", Tipo.LECTURA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/proyectos/" + m.proyecto())));
        lista.add(op("POST", "/api/proyectos", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/proyectos", mapa("clubId", m.club(), "tipo", "PROTOTIPO", "titulo", "Proyecto intruso",
                        "objetivo", "Objetivo intruso", "estudianteIds", List.of(m.estudiante())),
                        "select count(*) from proyectos where club_id = ?", m.club())));
        lista.add(op("PUT", "/api/proyectos/{id}", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/proyectos/" + m.proyecto(), mapa("tipo", "PROTOTIPO", "titulo", "Proyecto intruso",
                        "objetivo", "Objetivo intruso", "docenteId", m.docente(), "fechaInicio", pasado,
                        "estudianteIds", List.of(m.estudiante())),
                        "select * from proyectos where id = ?", m.proyecto())));
        lista.add(op("PUT", "/api/proyectos/{id}/evidencias", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/proyectos/" + m.proyecto() + "/evidencias", mapa("evidenciaIds", List.of(m.evidencia())),
                        "select count(*) from proyecto_evidencias where proyecto_id = ?", m.proyecto())));
        lista.add(op("POST", "/api/proyectos/{id}/finalizacion", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/proyectos/" + m.proyecto() + "/finalizacion", mapa("resultadoFinal", "Resultado intruso"),
                        "select * from proyectos where id = ?", m.proyecto())));
        lista.add(op("POST", "/api/proyectos/{id}/cancelacion", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/proyectos/" + m.proyecto() + "/cancelacion", mapa("motivo", "Cancelación intrusa"),
                        "select * from proyectos where id = ?", m.proyecto())));

        lista.add(op("GET", "/api/reportes/seguimiento", Tipo.REPORTE, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/reportes/seguimiento?formato=XLSX&institucionId=" + m.institucion()
                        + "&periodoId=" + m.periodo())));
        lista.add(op("GET", "/api/reportes/seguimiento/clubes/{clubId}", Tipo.DESCARGA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/reportes/seguimiento/clubes/" + m.club() + "?formato=XLSX")));
        lista.add(op("GET", "/api/reportes/asistencia", Tipo.REPORTE, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/reportes/asistencia?formato=XLSX&institucionId=" + m.institucion()
                        + "&periodoId=" + m.periodo())));
        lista.add(op("GET", "/api/reportes/asistencia/clubes/{clubId}", Tipo.DESCARGA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/reportes/asistencia/clubes/" + m.club() + "?formato=XLSX")));
        lista.add(op("GET", "/api/reportes/matricula", Tipo.REPORTE, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/reportes/matricula?formato=XLSX&institucionId=" + m.institucion()
                        + "&periodoId=" + m.periodo())));
        lista.add(op("GET", "/api/reportes/matricula/clubes/{clubId}", Tipo.DESCARGA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/reportes/matricula/clubes/" + m.club() + "?formato=XLSX")));
        lista.add(op("GET", "/api/reportes/certificados", Tipo.REPORTE, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/reportes/certificados?formato=XLSX&institucionId=" + m.institucion()
                        + "&periodoId=" + m.periodo())));
        lista.add(op("GET", "/api/reportes/consolidado", Tipo.REPORTE, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/reportes/consolidado?formato=XLSX&institucionId=" + m.institucion()
                        + "&periodoId=" + m.periodo())));
        lista.add(op("GET", "/api/reportes/evidencias", Tipo.REPORTE, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/reportes/evidencias?formato=XLSX&institucionId=" + m.institucion()
                        + "&periodoId=" + m.periodo())));
        lista.add(op("GET", "/api/reportes/instituciones", Tipo.REPORTE, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/reportes/instituciones?formato=XLSX&institucionId=" + m.institucion())));
        lista.add(op("GET", "/api/reportes/participantes", Tipo.REPORTE, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/reportes/participantes?formato=XLSX&institucionId=" + m.institucion()
                        + "&periodoId=" + m.periodo())));
        lista.add(op("GET", "/api/reportes/resultados", Tipo.REPORTE, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/reportes/resultados?formato=XLSX&institucionId=" + m.institucion()
                        + "&periodoId=" + m.periodo())));
        lista.add(op("GET", "/api/reportes/recursos", Tipo.REPORTE, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/reportes/recursos?formato=XLSX&institucionId=" + m.institucion())));

        lista.add(op("GET", "/api/recursos", Tipo.ADMINISTRATIVO, INVENTARIO, Alcance.GLOBAL,
                (e, m) -> leer("/api/recursos?q=" + m.marca())));
        lista.add(op("GET", "/api/recursos/{id}", Tipo.ADMINISTRATIVO, INVENTARIO, Alcance.GLOBAL,
                (e, m) -> leer("/api/recursos/" + m.recurso())));
        lista.add(op("POST", "/api/recursos", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/recursos", recurso("INTRUSO-" + m.marca()),
                        "select count(*) from recursos where codigo like 'INTRUSO-%'")));
        lista.add(op("PUT", "/api/recursos/{id}", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/recursos/" + m.recurso(), recurso("EDITADO-" + m.marca()),
                        "select * from recursos where id = ?", m.recurso())));
        lista.add(op("PATCH", "/api/recursos/{id}/estado", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/recursos/" + m.recurso() + "/estado",
                        mapa("estado", "EN_MANTENIMIENTO", "novedad", "Novedad intrusa"),
                        "select * from recursos where id = ?", m.recurso())));
        lista.add(op("GET", "/api/asignaciones-recursos", Tipo.LISTADO, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/asignaciones-recursos?institucionId=" + m.institucion() + "&clubId=" + m.club()
                        + "&tamano=100")));
        lista.add(op("POST", "/api/asignaciones-recursos", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.CLUB,
                (e, m) -> escribir("/api/asignaciones-recursos", mapa("recursoId", m.recurso(),
                        "institucionId", m.institucion(), "clubId", m.club(), "cantidad", 1),
                        "select count(*) from asignaciones_recursos where recurso_id = ?", m.recurso())));
        lista.add(op("PATCH", "/api/asignaciones-recursos/{id}/devolucion", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.CLUB,
                (e, m) -> escribir("/api/asignaciones-recursos/" + m.asignacionRecurso() + "/devolucion",
                        mapa("novedad", "Devolución intrusa"),
                        "select * from asignaciones_recursos where id = ?", m.asignacionRecurso())));

        lista.add(op("GET", "/api/respaldos/estado", Tipo.ADMINISTRATIVO, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> leer("/api/respaldos/estado")));
        lista.add(op("GET", "/api/respaldos", Tipo.ADMINISTRATIVO, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> leer("/api/respaldos")));
        lista.add(op("GET", "/api/respaldos/{id}", Tipo.ADMINISTRATIVO, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> leer("/api/respaldos/" + e.respaldo())));
        lista.add(op("POST", "/api/respaldos", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/respaldos", null, "select count(*) from respaldos")));
        lista.add(op("POST", "/api/respaldos/{id}/verificacion", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/respaldos/" + e.respaldo() + "/verificacion", null,
                        "select * from respaldos order by id")));

        lista.add(op("GET", "/api/solicitudes-retiro", Tipo.LISTADO, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/solicitudes-retiro?institucionId=" + m.institucion() + "&clubId=" + m.club()
                        + "&tamano=100")));
        lista.add(op("GET", "/api/solicitudes-retiro/{id}", Tipo.LECTURA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/solicitudes-retiro/" + m.solicitudRetiro())));
        lista.add(op("GET", "/api/solicitudes-retiro/{id}/efectos", Tipo.LECTURA, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> leer("/api/solicitudes-retiro/" + m.solicitudRetiro() + "/efectos")));
        lista.add(op("POST", "/api/solicitudes-retiro", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/solicitudes-retiro", mapa("inscripcionId", m.inscripcion(),
                        "motivo", "Retiro intruso del estudiante"),
                        "select count(*) from solicitudes_retiro where inscripcion_id = ?", m.inscripcion())));
        lista.add(op("PATCH", "/api/solicitudes-retiro/{id}/aprobacion", Tipo.ESCRITURA, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/solicitudes-retiro/" + m.solicitudRetiro() + "/aprobacion",
                        mapa("observacion", "Aprobación intrusa"),
                        "select * from solicitudes_retiro where id = ?", m.solicitudRetiro())));
        lista.add(op("PATCH", "/api/solicitudes-retiro/{id}/rechazo", Tipo.ESCRITURA, INSTITUCIONAL, Alcance.INSTITUCION,
                (e, m) -> escribir("/api/solicitudes-retiro/" + m.solicitudRetiro() + "/rechazo", mapa("motivo", "Rechazo intruso"),
                        "select * from solicitudes_retiro where id = ?", m.solicitudRetiro())));
        lista.add(op("PATCH", "/api/solicitudes-retiro/{id}/cancelacion", Tipo.ESCRITURA, GESTION, Alcance.CLUB,
                (e, m) -> escribir("/api/solicitudes-retiro/" + m.solicitudRetiro() + "/cancelacion",
                        mapa("motivo", "Cancelación intrusa"),
                        "select * from solicitudes_retiro where id = ?", m.solicitudRetiro())));

        lista.add(op("GET", "/api/seguimiento/resumen", Tipo.RESUMEN, LECTURA, Alcance.INSTITUCION,
                (e, m) -> leer("/api/seguimiento/resumen?institucionId=" + m.institucion() + "&periodoId=" + m.periodo())));
        lista.add(op("GET", "/api/seguimiento/clubes/{clubId}", Tipo.LECTURA, LECTURA, Alcance.CLUB,
                (e, m) -> leer("/api/seguimiento/clubes/" + m.club())));
        lista.add(op("GET", "/api/seguimiento/parametros", Tipo.CATALOGO, LECTURA, Alcance.GLOBAL,
                (e, m) -> leer("/api/seguimiento/parametros")));
        lista.add(op("PUT", "/api/seguimiento/parametros", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/seguimiento/parametros", mapa("diasGraciaRegistro", 1, "umbralAdecuado", 99.0,
                        "umbralMinimo", 98.0), "select * from parametros_seguimiento order by id")));

        lista.add(op("GET", "/api/roles", Tipo.ADMINISTRATIVO, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> leer("/api/roles")));
        lista.add(op("GET", "/api/usuarios", Tipo.ADMINISTRATIVO, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> leer("/api/usuarios?institucionId=" + m.institucion())));
        lista.add(op("POST", "/api/usuarios", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/usuarios", mapa("username", "b7intruso", "email", "intruso@prueba.tipi.test",
                        "nombres", "Intruso", "apellidos", "Externo", "rolCodigo", "ADMIN",
                        "passwordTemporal", "ClaveIntrusa2026"),
                        "select count(*) from usuarios where username = 'b7intruso'")));
        lista.add(op("GET", "/api/usuarios/{id}", Tipo.ADMINISTRATIVO, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> leer("/api/usuarios/" + e.cuentas().responsableB().id())));
        lista.add(op("PUT", "/api/usuarios/{id}", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/usuarios/" + m.cuentaDocente().id(), mapa("email", "intruso@prueba.tipi.test",
                        "nombres", "Intruso", "apellidos", "Externo", "rolCodigo", "ADMIN"),
                        "select * from usuarios where id = ?", m.cuentaDocente().id())));
        lista.add(op("PATCH", "/api/usuarios/{id}/estado", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/usuarios/" + m.cuentaDocente().id() + "/estado", mapa("activo", false),
                        "select * from usuarios where id = ?", m.cuentaDocente().id())));
        lista.add(op("POST", "/api/usuarios/{id}/restablecer-password", Tipo.ESCRITURA, SOLO_ADMIN, Alcance.GLOBAL,
                (e, m) -> escribir("/api/usuarios/" + m.cuentaDocente().id() + "/restablecer-password",
                        mapa("passwordTemporal", "ClaveIntrusa2026"),
                        "select * from usuarios where id = ?", m.cuentaDocente().id())));
        return lista;
    }

    private static Map<String, Object> recurso(String codigo) {
        return mapa("codigo", codigo, "tipo", "ROBOT", "nombre", "Recurso intruso", "cantidadTotal", 5,
                "ubicacion", "Bodega intrusa");
    }

    private static List<CasoCruzado> cruzados() {
        List<CasoCruzado> lista = new ArrayList<>();
        String futuro = LocalDate.now().plusDays(21).toString();
        String programada = LocalDate.now().plusDays(7).toString();
        String pasado = LocalDate.now().minusDays(2).toString();

        lista.add(new CasoCruzado("Actividad del club A1 con responsable docente de B", "POST", "/api/actividades", GESTION,
                e -> escribir("/api/actividades", actividad(e.a1().club(), e.b().docente(), futuro),
                        "select count(*) from actividades where responsable_id = ?", e.b().docente()),
                e -> escribir("/api/actividades", actividad(e.a1().club(), e.a1().docente(), futuro),
                        "select count(*) from actividades where responsable_id = ?", e.a1().docente())));
        lista.add(new CasoCruzado("Actividad programada de A1 reasignada al curso de B", "PUT", "/api/actividades/{id}",
                GESTION,
                e -> escribir("/api/actividades/" + e.a1().actividadProgramada(), mapa("cursoId", e.b().cursoActivo(),
                        "fecha", programada, "horaInicio", "10:00", "horaFin", "11:00", "tema", "Tema cruzado",
                        "objetivo", "Objetivo cruzado"),
                        "select * from actividades where id = ?", e.a1().actividadProgramada()),
                e -> escribir("/api/actividades/" + e.a1().actividadProgramada(), mapa("cursoId", e.a1().cursoActivo(),
                        "fecha", programada, "horaInicio", "10:00", "horaFin", "11:00", "tema", "Tema cruzado",
                        "objetivo", "Objetivo cruzado"),
                        "select * from actividades where id = ?", e.a1().actividadProgramada())));
        lista.add(new CasoCruzado("Asistencia de la actividad de A1 con un estudiante de B", "PUT",
                "/api/actividades/{id}/asistencia", GESTION,
                e -> escribir("/api/actividades/" + e.a1().actividad() + "/asistencia",
                        mapa("registros", List.of(mapa("estudianteId", e.b().estudiante(), "estado", "PRESENTE")),
                                "motivoCorreccion", "Registro cruzado"),
                        "select count(*) from asistencias where estudiante_id = ?", e.b().estudiante()),
                e -> escribir("/api/actividades/" + e.a1().actividad() + "/asistencia",
                        mapa("registros", List.of(mapa("estudianteId", e.a1().estudiante(), "estado", "ATRASADO")),
                                "motivoCorreccion", "Corrección del registro"),
                        "select * from asistencias where actividad_id = ?", e.a1().actividad())));
        lista.add(new CasoCruzado("Avance del club A1 sobre un estudiante de B", "POST", "/api/avances", GESTION,
                e -> escribir("/api/avances", mapa("clubId", e.a1().club(), "alcance", "ESTUDIANTE",
                        "estudianteId", e.b().estudiante(), "fecha", pasado, "resultados", "Resultados cruzados"),
                        "select count(*) from avances where estudiante_id = ?", e.b().estudiante()),
                e -> escribir("/api/avances", mapa("clubId", e.a1().club(), "alcance", "ESTUDIANTE",
                        "estudianteId", e.a1().estudiante(), "fecha", pasado, "resultados", "Resultados del estudiante"),
                        "select count(*) from avances where estudiante_id = ?", e.a1().estudiante())));
        lista.add(new CasoCruzado("Avance de A1 vinculado a una actividad de B", "PUT", "/api/avances/{id}", GESTION,
                e -> escribir("/api/avances/" + e.a1().avance(), mapa("actividadId", e.b().actividad(), "fecha", pasado,
                        "resultados", "Resultados cruzados"), "select * from avances where id = ?", e.a1().avance()),
                e -> escribir("/api/avances/" + e.a1().avance(), mapa("actividadId", e.a1().actividad(), "fecha", pasado,
                        "resultados", "Resultados vinculados"), "select * from avances where id = ?", e.a1().avance())));
        lista.add(new CasoCruzado("Proyecto del club A1 con un integrante de B", "POST", "/api/proyectos", GESTION,
                e -> escribir("/api/proyectos", mapa("clubId", e.a1().club(), "tipo", "PROTOTIPO", "titulo", "Proyecto cruzado",
                        "objetivo", "Objetivo cruzado", "estudianteIds", List.of(e.b().estudiante())),
                        "select count(*) from proyecto_integrantes where estudiante_id = ?", e.b().estudiante()),
                e -> escribir("/api/proyectos", mapa("clubId", e.a1().club(), "tipo", "PROTOTIPO", "titulo", "Proyecto propio",
                        "objetivo", "Objetivo propio", "estudianteIds", List.of(e.a1().estudiante())),
                        "select count(*) from proyecto_integrantes where estudiante_id = ?", e.a1().estudiante())));
        lista.add(new CasoCruzado("Proyecto de A1 con evidencias de B", "PUT", "/api/proyectos/{id}/evidencias", GESTION,
                e -> escribir("/api/proyectos/" + e.a1().proyecto() + "/evidencias", mapa("evidenciaIds", List.of(e.b().evidencia())),
                        "select count(*) from proyecto_evidencias where evidencia_id = ?", e.b().evidencia()),
                e -> escribir("/api/proyectos/" + e.a1().proyecto() + "/evidencias", mapa("evidenciaIds", List.of(e.a1().evidencia())),
                        "select count(*) from proyecto_evidencias where evidencia_id = ?", e.a1().evidencia())));
        lista.add(new CasoCruzado("Evidencia de A1 que identifica a un estudiante de B", "PUT", "/api/evidencias/{id}", GESTION,
                e -> escribir("/api/evidencias/" + e.a1().evidenciaProducto(), mapa("titulo", "Evidencia cruzada", "descripcion", "Cruzada",
                        "fechaEvidencia", pasado, "estudianteIds", List.of(e.b().estudiante())),
                        "select count(*) from evidencia_estudiantes where estudiante_id = ?", e.b().estudiante()),
                e -> escribir("/api/evidencias/" + e.a1().evidenciaProducto(), mapa("titulo", "Evidencia propia", "descripcion", "Propia",
                        "fechaEvidencia", pasado, "estudianteIds", List.of(e.a1().estudiante())),
                        "select count(*) from evidencia_estudiantes where estudiante_id = ?", e.a1().estudiante())));
        lista.add(new CasoCruzado("Solicitud en el club A1 para un estudiante de B", "POST", "/api/solicitudes-inscripcion",
                GESTION,
                e -> escribir("/api/solicitudes-inscripcion", mapa("estudianteId", e.b().estudianteLibre(), "clubId", e.a1().club(),
                        "nivel", "PRINCIPIANTE", "motivacion", "Motivación cruzada del estudiante"),
                        "select count(*) from solicitudes_inscripcion where estudiante_id = ?", e.b().estudianteLibre()),
                e -> escribir("/api/solicitudes-inscripcion", mapa("estudianteId", e.a1().estudianteLibre(), "clubId", e.a1().club(),
                        "nivel", "PRINCIPIANTE", "motivacion", "Motivación propia del estudiante"),
                        "select count(*) from solicitudes_inscripcion where estudiante_id = ?", e.a1().estudianteLibre())));
        lista.add(new CasoCruzado("Aprobación de una solicitud de A1 en el curso de B", "PATCH",
                "/api/solicitudes-inscripcion/{id}/aprobacion", INSTITUCIONAL,
                e -> escribir("/api/solicitudes-inscripcion/" + e.a1().solicitudInscripcion() + "/aprobacion",
                        mapa("nivelAsignado", "PRINCIPIANTE", "cursoId", e.b().cursoActivo()),
                        "select * from solicitudes_inscripcion where id = ?", e.a1().solicitudInscripcion()),
                e -> escribir("/api/solicitudes-inscripcion/" + e.a1().solicitudInscripcion() + "/aprobacion",
                        mapa("nivelAsignado", "PRINCIPIANTE", "cursoId", e.a1().cursoActivo()),
                        "select * from solicitudes_inscripcion where id = ?", e.a1().solicitudInscripcion())));
        lista.add(new CasoCruzado("Club A1 asignado a un docente de B", "PUT", "/api/clubes/{id}", INSTITUCIONAL,
                e -> escribir("/api/clubes/" + e.a1().club(), mapa("docenteId", e.b().docente(), "nombre", "Club " + e.a1().marca(),
                        "objetivo", "Construir y programar robots", "cupoMaximo", 20),
                        "select * from clubes where id = ?", e.a1().club()),
                e -> escribir("/api/clubes/" + e.a1().club(), mapa("docenteId", e.a1().docente(), "nombre", "Club " + e.a1().marca(),
                        "objetivo", "Construir y programar robots y drones", "cupoMaximo", 20),
                        "select * from clubes where id = ?", e.a1().club())));
        lista.add(new CasoCruzado("Docente de A vinculado a la cuenta de usuario del docente de B", "PUT",
                "/api/docentes/{id}", INSTITUCIONAL,
                e -> escribir("/api/docentes/" + e.a2().docente(), mapa("nombres", "Dario", "apellidos", "Docente " + e.a2().marca(),
                        "usuarioId", e.b().cuentaDocente().id()),
                        "select * from docentes where id = ?", e.a2().docente()),
                e -> escribir("/api/docentes/" + e.a2().docente(), mapa("nombres", "Dario", "apellidos", "Docente " + e.a2().marca(),
                        "usuarioId", e.a2().cuentaDocente().id(), "telefono", "0991112233"),
                        "select * from docentes where id = ?", e.a2().docente())));
        return lista;
    }

    private static Operacion op(String metodo, String plantilla, Tipo tipo, Set<String> roles, Alcance alcance,
                                BiFunction<EscenarioMatriz, Modulo, Peticion> peticion) {
        return new Operacion(metodo, plantilla, tipo, roles, alcance, peticion);
    }

    static Peticion leer(String ruta) {
        return new Peticion(ruta, null, null, null, null, null);
    }

    static Peticion escribir(String ruta, Object cuerpo, String sql, Object... argumentos) {
        return new Peticion(ruta, cuerpo, null, null, sql, argumentos);
    }

    static Peticion multipart(String ruta, Map<String, String> campos, String sql, Object... argumentos) {
        return new Peticion(ruta, null, campos, pdfValido(), sql, argumentos);
    }

    private static byte[] pdfValido() {
        try (PDDocument documento = new PDDocument(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            documento.addPage(new PDPage());
            documento.getDocumentInformation().setTitle("Archivo de prueba " + DatosDePrueba.sufijo());
            documento.save(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static Map<String, Object> mapa(Object... pares) {
        Map<String, Object> mapa = new LinkedHashMap<>();
        for (int i = 0; i < pares.length; i += 2) {
            mapa.put((String) pares[i], pares[i + 1]);
        }
        return mapa;
    }

    private static Map<String, Object> actividad(Long club, Long responsable, String fecha) {
        return mapa("clubId", club, "responsableId", responsable, "fecha", fecha, "horaInicio", "15:00",
                "horaFin", "16:00", "tema", "Tema cruzado", "objetivo", "Objetivo cruzado");
    }

    private static Map<String, Object> curso(Long club, String inicio, String fin) {
        Map<String, Object> cuerpo = mapa("nombre", "Curso intruso", "nivel", "PRINCIPIANTE", "modalidad", "PRESENCIAL",
                "lugar", "Aula", "fechaInicio", inicio, "fechaFin", fin, "cupoMaximo", 10);
        if (club != null) {
            cuerpo.put("clubId", club);
        }
        return cuerpo;
    }

    private static Map<String, Object> horario() {
        return mapa("diaSemana", 5, "horaInicio", "09:00", "horaFin", "10:00", "tipoSesion", "PRESENCIAL");
    }

    private static Map<String, Object> representante() {
        return mapa("nombres", "Rosa", "apellidos", "Intrusa", "cedula", DatosDePrueba.cedula(), "parentesco", "MADRE",
                "telefono", "0991234567");
    }

    public static Set<String> clavesDeLaTabla() {
        Set<String> claves = new LinkedHashSet<>();
        OPERACIONES.forEach(operacion -> claves.add(operacion.clave()));
        return claves;
    }
}
