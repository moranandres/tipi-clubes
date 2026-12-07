package ec.edu.ups.tipi.correo;

import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.correo.dto.EstadoCorreoResponse;
import ec.edu.ups.tipi.correo.dto.PruebaCorreoResponse;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.usuarios.Rol;
import ec.edu.ups.tipi.usuarios.Usuario;
import ec.edu.ups.tipi.usuarios.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CorreoServiceTest {

    private static final Instant INICIO = Instant.parse("2026-12-07T13:00:00Z");

    private HistorialDeAvisosEnMemoria historial;
    private ServicioCorreo servicio;
    private UsuarioRepository usuarios;
    private AuditoriaService auditoria;
    private AtomicReference<Instant> ahora;
    private CorreoService correo;
    private Usuario admin;

    @BeforeEach
    void preparar() {
        historial = new HistorialDeAvisosEnMemoria();
        servicio = mock(ServicioCorreo.class);
        usuarios = mock(UsuarioRepository.class);
        auditoria = mock(AuditoriaService.class);
        ahora = new AtomicReference<>(INICIO);
        admin = usuario(7L, "admin.tipi", "admin.tipi@uni.edu.ec");
        when(usuarios.findById(7L)).thenReturn(Optional.of(admin));
        when(usuarios.correosActivosDeRol("ADMIN")).thenReturn(List.of("admin.tipi@uni.edu.ec", "otra@tipi.local"));
        when(servicio.enviar(anyString(), any())).thenReturn(new ResultadoEnvio(1, 1, null));
        DestinatariosAvisos destinatarios = new DestinatariosAvisos(usuarios,
                new CorreoPropiedades(CorreoDePrueba.REMITENTE, List.of("soporte@uni.edu.ec"), "0 0 8 * * *"));
        Clock reloj = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zona) {
                return this;
            }

            @Override
            public Instant instant() {
                return ahora.get();
            }
        };
        correo = new CorreoService(CorreoDePrueba.configuracion(), destinatarios, historial.repositorio(), usuarios,
                servicio, auditoria, "https://clubes.uni.edu.ec", reloj);
    }

    @Test
    void laPruebaVaALaDireccionDelAdministradorAutenticado() {
        PruebaCorreoResponse respuesta = correo.enviarPrueba(new UsuarioPrincipal(admin));

        ArgumentCaptor<MensajeCorreo> mensaje = ArgumentCaptor.forClass(MensajeCorreo.class);
        verify(servicio).enviar(eq("admin.tipi@uni.edu.ec"), mensaje.capture());
        assertThat(respuesta.destinatario()).isEqualTo("admin.tipi@uni.edu.ec");
        assertThat(respuesta.estado()).isEqualTo(EstadoAviso.ENVIADO);
        assertThat(respuesta.seguridad()).isEqualTo(ModoSeguridad.STARTTLS);
        assertThat(mensaje.getValue().asunto()).isEqualTo("TIPI 3.0: correo de prueba");
        assertThat(mensaje.getValue().valores()).containsEntry("enlace", "https://clubes.uni.edu.ec/portal/respaldos")
                .containsEntry("servidor", "smtp.uni.edu.ec:587");
        assertThat(historial.filas()).singleElement().satisfies(fila -> {
            assertThat(fila.getTipo()).isEqualTo(TipoAviso.PRUEBA);
            assertThat(fila.getSolicitadoPor()).isEqualTo(7L);
            assertThat(fila.getDestinatarios()).isEqualTo(1);
        });
        verify(auditoria).registrarComo(eq(7L), eq("admin.tipi"), eq(CorreoService.ACCION_PRUEBA_ENVIADA), isNull(),
                isNull(), contains("dominioDestino=uni.edu.ec"));
    }

    @Test
    void unRechazoSmtpRespondeBadGatewayConUnMensajeClaro() {
        when(servicio.enviar(anyString(), any())).thenReturn(new ResultadoEnvio(1, 0,
                "El servidor SMTP rechazó el usuario o la contraseña; revise MAIL_USERNAME y MAIL_PASSWORD (código SMTP 535)."));

        assertThatThrownBy(() -> correo.enviarPrueba(new UsuarioPrincipal(admin)))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(e.getMessage()).isEqualTo("No se pudo enviar el correo de prueba. El servidor SMTP "
                            + "rechazó el usuario o la contraseña; revise MAIL_USERNAME y MAIL_PASSWORD (código SMTP 535).");
                });
        assertThat(historial.filas()).singleElement().extracting(AvisoCorreo::getEstado).isEqualTo(EstadoAviso.FALLIDO);
        verify(auditoria).registrarComo(eq(7L), eq("admin.tipi"), eq(CorreoService.ACCION_PRUEBA_FALLIDA), isNull(),
                isNull(), contains("motivo="));
    }

    @Test
    void laCuartaPruebaEnDiezMinutosRespondeDemasiadasSolicitudes() {
        for (int intento = 0; intento < 3; intento++) {
            correo.enviarPrueba(new UsuarioPrincipal(admin));
            ahora.set(ahora.get().plusSeconds(60));
        }

        assertThatThrownBy(() -> correo.enviarPrueba(new UsuarioPrincipal(admin)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));
        verify(servicio, times(3)).enviar(anyString(), any());

        Usuario otro = usuario(8L, "otro.admin", "otro.admin@uni.edu.ec");
        when(usuarios.findById(8L)).thenReturn(Optional.of(otro));
        assertThat(correo.enviarPrueba(new UsuarioPrincipal(otro)).estado()).isEqualTo(EstadoAviso.ENVIADO);

        ahora.set(INICIO.plusSeconds(10 * 60 + 1));
        assertThat(correo.enviarPrueba(new UsuarioPrincipal(admin)).estado()).isEqualTo(EstadoAviso.ENVIADO);
    }

    @Test
    void elEstadoNoExponeCredencialesYCuentaLosDestinatarios() {
        historial.agregar(TipoAviso.RESPALDO_FALLIDO, 3L, EstadoAviso.ENVIADO, INICIO.minusSeconds(60));

        EstadoCorreoResponse estado = correo.estado(new UsuarioPrincipal(admin));

        assertThat(estado.servidor()).isEqualTo("smtp.uni.edu.ec");
        assertThat(estado.puerto()).isEqualTo(587);
        assertThat(estado.seguridad()).isEqualTo(ModoSeguridad.STARTTLS);
        assertThat(estado.remitente()).isEqualTo(CorreoDePrueba.REMITENTE);
        assertThat(estado.destinatarios()).isEqualTo(3);
        assertThat(estado.administradores()).isEqualTo(2);
        assertThat(estado.adicionales()).isEqualTo(1);
        assertThat(estado.direccionesDeEjemplo()).isEqualTo(1);
        assertThat(estado.correoDePrueba()).isEqualTo("admin.tipi@uni.edu.ec");
        assertThat(estado.ultimoAviso().tipo()).isEqualTo(TipoAviso.RESPALDO_FALLIDO);
        assertThat(estado.ultimaPrueba()).isNull();
        assertThat(estado.toString()).doesNotContainIgnoringCase("password").doesNotContainIgnoringCase("contrasena");
    }

    @Test
    void unaCuentaInactivaNoEnviaPruebas() {
        admin.setActivo(false);

        assertThatThrownBy(() -> correo.enviarPrueba(new UsuarioPrincipal(admin)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    private static Usuario usuario(Long id, String nombre, String correo) {
        Rol rol = new Rol();
        rol.setCodigo("ADMIN");
        Usuario usuario = new Usuario();
        usuario.setId(id);
        usuario.setUsername(nombre);
        usuario.setEmail(correo);
        usuario.setRol(rol);
        usuario.setActivo(true);
        return usuario;
    }
}
