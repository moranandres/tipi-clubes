package ec.edu.ups.tipi.correo;

import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.usuarios.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AvisosCorreoTest {

    private static final Instant AHORA = Instant.parse("2026-12-07T13:00:00Z");
    private static final MensajeCorreo MENSAJE = new MensajeCorreo("Aviso", "Texto", "<p>Texto</p>", Map.of());

    private HistorialDeAvisosEnMemoria historial;
    private ServicioCorreo servicio;
    private UsuarioRepository usuarios;
    private AuditoriaService auditoria;
    private AvisosCorreo avisos;

    @BeforeEach
    void preparar() {
        historial = new HistorialDeAvisosEnMemoria();
        servicio = mock(ServicioCorreo.class);
        usuarios = mock(UsuarioRepository.class);
        auditoria = mock(AuditoriaService.class);
        when(usuarios.correosActivosDeRol("ADMIN")).thenReturn(List.of("Ana.Admin@uni.edu.ec", "luis@uni.edu.ec"));
        when(servicio.enviar(anyCollection(), any())).thenAnswer(invocacion -> {
            int cantidad = invocacion.<java.util.Collection<String>>getArgument(0).size();
            return new ResultadoEnvio(cantidad, cantidad, null);
        });
        avisos = crear(List.of("ana.admin@uni.edu.ec", "soporte@ti.uni.edu.ec"));
    }

    private AvisosCorreo crear(List<String> adicionales) {
        DestinatariosAvisos destinatarios = new DestinatariosAvisos(usuarios,
                new CorreoPropiedades("TIPI 3.0 <no-responder@uni.edu.ec>", adicionales, "0 0 8 * * *"));
        return new AvisosCorreo(historial.repositorio(), servicio, destinatarios, auditoria,
                Clock.fixed(AHORA, ZoneOffset.UTC));
    }

    @Test
    void unRespaldoFallidoSeAvisaALosAdministradoresYALasDireccionesAdicionalesSinDuplicados() {
        AvisoCorreo aviso = avisos.avisar(TipoAviso.RESPALDO_FALLIDO, 41L, MENSAJE);

        verify(servicio).enviar(eq(List.of("Ana.Admin@uni.edu.ec", "luis@uni.edu.ec", "soporte@ti.uni.edu.ec")),
                eq(MENSAJE));
        assertThat(aviso.getEstado()).isEqualTo(EstadoAviso.ENVIADO);
        assertThat(aviso.getDestinatarios()).isEqualTo(3);
        assertThat(aviso.getEnviados()).isEqualTo(3);
        assertThat(aviso.getRespaldoId()).isEqualTo(41L);
        assertThat(aviso.getFecha()).isEqualTo(AHORA);
        verify(auditoria).registrarComo(isNull(), eq("sistema"), eq(AvisosCorreo.ACCION_AVISO_ENVIADO),
                eq("RESPALDO"), eq(41L), eq("tipo=RESPALDO_FALLIDO, destinatarios=3, enviados=3"));
    }

    @Test
    void elMismoRespaldoNoSeAvisaDosVeces() {
        avisos.avisar(TipoAviso.RESPALDO_FALLIDO, 41L, MENSAJE);
        AvisoCorreo repetido = avisos.avisar(TipoAviso.RESPALDO_FALLIDO, 41L, MENSAJE);
        AvisoCorreo verificacion = avisos.avisar(TipoAviso.VERIFICACION_FALLIDA, 41L, MENSAJE);

        assertThat(repetido.getEstado()).isEqualTo(EstadoAviso.OMITIDO);
        assertThat(repetido.getMensajeError()).isEqualTo(AvisosCorreo.MOTIVO_YA_AVISADO);
        assertThat(verificacion.getEstado()).isEqualTo(EstadoAviso.ENVIADO);
        verify(servicio, times(2)).enviar(anyCollection(), any());
    }

    @Test
    void elSextoAvisoDelMismoTipoEnVeinticuatroHorasQuedaOmitido() {
        for (long id = 1; id <= 5; id++) {
            assertThat(avisos.avisar(TipoAviso.RESPALDO_FALLIDO, id, MENSAJE).getEstado())
                    .isEqualTo(EstadoAviso.ENVIADO);
        }

        AvisoCorreo sexto = avisos.avisar(TipoAviso.RESPALDO_FALLIDO, 6L, MENSAJE);
        AvisoCorreo otroTipo = avisos.avisar(TipoAviso.VERIFICACION_FALLIDA, 6L, MENSAJE);

        assertThat(sexto.getEstado()).isEqualTo(EstadoAviso.OMITIDO);
        assertThat(sexto.getEnviados()).isZero();
        assertThat(sexto.getMensajeError()).isEqualTo(AvisosCorreo.MOTIVO_LIMITE);
        assertThat(otroTipo.getEstado()).isEqualTo(EstadoAviso.ENVIADO);
        verify(servicio, times(6)).enviar(anyCollection(), any());
    }

    @Test
    void losAvisosDeHaceMasDeVeinticuatroHorasNoCuentanParaElLimite() {
        for (long id = 1; id <= 5; id++) {
            historial.agregar(TipoAviso.RESPALDO_FALLIDO, id, EstadoAviso.ENVIADO,
                    AHORA.minus(Duration.ofHours(25)));
        }

        assertThat(avisos.avisar(TipoAviso.RESPALDO_FALLIDO, 6L, MENSAJE).getEstado()).isEqualTo(EstadoAviso.ENVIADO);
    }

    @Test
    void sinDestinatariosQuedaRegistradoSinFallar() {
        when(usuarios.correosActivosDeRol("ADMIN")).thenReturn(List.of());
        AvisosCorreo sinNadie = crear(List.of());

        AvisoCorreo aviso = sinNadie.avisar(TipoAviso.SIN_RESPALDO_RECIENTE, null, MENSAJE);

        assertThat(aviso.getEstado()).isEqualTo(EstadoAviso.SIN_DESTINATARIOS);
        assertThat(aviso.getDestinatarios()).isZero();
        assertThat(historial.filas()).hasSize(1);
        verify(servicio, never()).enviar(anyCollection(), any());
        verify(servicio, never()).enviar(anyString(), any());
    }

    @Test
    void unFalloSmtpQuedaFallidoYSeAudita() {
        when(servicio.enviar(anyCollection(), any())).thenReturn(new ResultadoEnvio(3, 0,
                "No se pudo conectar con el servidor SMTP smtp.uni.edu.ec:587."));

        AvisoCorreo aviso = avisos.avisar(TipoAviso.VERIFICACION_FALLIDA, 9L, MENSAJE);
        AvisoCorreo reintento = avisos.avisar(TipoAviso.VERIFICACION_FALLIDA, 9L, MENSAJE);

        assertThat(aviso.getEstado()).isEqualTo(EstadoAviso.FALLIDO);
        assertThat(aviso.getMensajeError()).isEqualTo("No se pudo conectar con el servidor SMTP smtp.uni.edu.ec:587.");
        assertThat(reintento.getEstado()).isEqualTo(EstadoAviso.FALLIDO);
        verify(auditoria, times(2)).registrarComo(isNull(), eq("sistema"), eq(AvisosCorreo.ACCION_AVISO_FALLIDO),
                eq("RESPALDO"), eq(9L), any());
    }

    @Test
    void unEnvioParcialQuedaEnviadoConElMotivoDeLosFaltantes() {
        when(servicio.enviar(anyCollection(), any())).thenReturn(new ResultadoEnvio(3, 2,
                "El servidor SMTP rechazó la dirección del remitente o del destinatario (código SMTP 550)."));

        AvisoCorreo aviso = avisos.avisar(TipoAviso.RESPALDO_FALLIDO, 12L, MENSAJE);

        assertThat(aviso.getEstado()).isEqualTo(EstadoAviso.ENVIADO);
        assertThat(aviso.getMensajeError()).startsWith("1 envío falló: El servidor SMTP rechazó la dirección");
    }
}
