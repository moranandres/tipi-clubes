package ec.edu.ups.tipi.estudiantes;

import ec.edu.ups.tipi.apoyo.DatosDePrueba;
import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.estudiantes.EscenarioDeAnonimizacion.Datos;
import ec.edu.ups.tipi.estudiantes.dto.AnonimizacionRequest;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.usuarios.UsuarioRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;

import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;

@ActiveProfiles("test")
@SpringBootTest
class FalloDeAnonimizacionTest {

    @Autowired
    private EstudianteService estudianteService;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder codificador;

    @Autowired
    private PlatformTransactionManager transacciones;

    @MockitoSpyBean
    private AuditoriaService auditoria;

    @Value("${tipi.storage.directorio}")
    private String directorio;

    @AfterEach
    void limpiarSesion() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void unFalloAlFinalDeLaAnonimizacionNoEliminaArchivosNiCambiaTextosNiDejaElContextoActivo() {
        DatosDePrueba datos = new DatosDePrueba(jdbc, codificador, directorio);
        Datos e = new EscenarioDeAnonimizacion(datos, transacciones).crear(false, false);
        UsuarioPrincipal admin = new UsuarioPrincipal(usuarioRepository.findById(1L).orElseThrow());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, admin.getAuthorities()));
        doThrow(new IllegalStateException("Fallo simulado al registrar la auditoría"))
                .when(auditoria).registrar(eq("ESTUDIANTE_ANONIMIZADO"), anyString(), anyLong(), anyString());

        assertThrows(IllegalStateException.class, () -> estudianteService.anonimizar(e.estudiante(),
                new AnonimizacionRequest("Solicitud del representante legal"), admin));

        assertTrue(Files.exists(e.fotoPropia().archivo()));
        assertTrue(Files.exists(e.fotoCompartida().archivo()));
        assertTrue(Files.exists(e.autorizacion()));
        assertTrue(Files.exists(e.usoDeImagen()));
        assertFalse(jdbc.queryForObject("select anonimizado from estudiantes where id = ?", Boolean.class,
                e.estudiante()));
        assertEquals(EscenarioDeAnonimizacion.NOMBRES,
                jdbc.queryForObject("select nombres from estudiantes where id = ?", String.class, e.estudiante()));
        assertEquals(e.fotoPropia().ruta(), jdbc.queryForObject("select archivo_ruta from evidencias where id = ?",
                String.class, e.fotoPropia().id()));
        assertNull(jdbc.queryForObject("select archivo_eliminado_en from evidencias where id = ?", Object.class,
                e.fotoPropia().id()));
        assertEquals("Llegó a tiempo", jdbc.queryForObject("select observacion from asistencias where id = ?",
                String.class, e.asistencia()));
        assertEquals("Valentina Quiñónez lideró el equipo junto a Mateo Cedeño.", jdbc.queryForObject(
                "select observaciones from actividades where id = ?", String.class, e.actividad()));
        assertNotNull(jdbc.queryForObject("select representante_nombres from autorizaciones_estudiante "
                + "where estudiante_id = ? and tipo = 'PARTICIPACION'", String.class, e.estudiante()));
    }

    @Test
    void fueraDeUnaAnonimizacionLosDisparadoresSiguenBloqueandoYDentroSoloAceptanElTextoFijoOElCodigo() {
        DatosDePrueba datos = new DatosDePrueba(jdbc, codificador, directorio);
        Datos e = new EscenarioDeAnonimizacion(datos, transacciones).crear(false, false);

        assertThrows(Exception.class, () -> jdbc.update(
                "update actividades set tema = 'Cambio fuera de la anonimización' where id = ?",
                e.actividad()));
        assertThrows(Exception.class, () -> jdbc.update(
                "update evidencias set archivo_ruta = null, archivo_eliminado_en = now(), "
                        + "archivo_nombre = 'fotografia-eliminada.png' where id = ?", e.fotoPropia().id()));
        assertThrows(Exception.class, () -> jdbc.update(
                "update asistencia_correcciones set motivo = 'Texto retirado al anonimizar al estudiante.' "
                        + "where asistencia_id = ?", e.asistencia()));
        assertThrows(Exception.class, () -> jdbc.execute("""
                do $$
                begin
                    perform set_config('tipi.anonimizacion_estudiante', '%d', true);
                    update actividades set tema = 'Cambio fuera de la anonimización' where id = %d;
                end
                $$
                """.formatted(e.estudiante(), e.actividad())));

        UsuarioPrincipal admin = new UsuarioPrincipal(usuarioRepository.findById(1L).orElseThrow());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, admin.getAuthorities()));
        estudianteService.anonimizar(e.estudiante(), new AnonimizacionRequest("Solicitud del representante legal"),
                admin);
        assertThrows(Exception.class, () -> jdbc.execute("""
                do $$
                begin
                    perform set_config('tipi.anonimizacion_estudiante', '%d', true);
                    update actividades set observaciones = 'Un texto libre cualquiera' where id = %d;
                end
                $$
                """.formatted(e.estudiante(), e.actividad())));
        assertThrows(Exception.class, () -> jdbc.execute("""
                do $$
                begin
                    perform set_config('tipi.anonimizacion_estudiante', '%d', true);
                    update actividades set estado = 'CANCELADA', motivo_cancelacion = '%s' where id = %d;
                end
                $$
                """.formatted(e.estudiante(), e.codigo(), e.actividad())));
        assertThrows(Exception.class, () -> jdbc.execute("""
                do $$
                begin
                    perform set_config('tipi.anonimizacion_estudiante', '%d', true);
                    update evidencias set archivo_ruta = 'evidencias/otra.png' where id = %d;
                end
                $$
                """.formatted(e.estudiante(), e.fotoPropia().id())));
        assertEquals(e.codigo() + " lideró el equipo junto a Mateo Cedeño.", jdbc.queryForObject(
                "select observaciones from actividades where id = ?", String.class, e.actividad()));
    }
}
