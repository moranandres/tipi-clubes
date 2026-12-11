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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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

    @Test
    void unCertificadoAlteradoSeAvisaConSuReferenciaYSeAuditaConLaEntidadCertificado() {
        AvisoCorreo aviso = avisos.avisarCertificado(TipoAviso.CERTIFICADO_ALTERADO, 77L, MENSAJE);

        assertThat(aviso.getTipo()).isEqualTo(TipoAviso.CERTIFICADO_ALTERADO);
        assertThat(aviso.getEstado()).isEqualTo(EstadoAviso.ENVIADO);
        assertThat(aviso.getCertificadoId()).isEqualTo(77L);
        assertThat(aviso.getRespaldoId()).isNull();
        assertThat(aviso.getSolicitadoPor()).isNull();
        verify(auditoria).registrarComo(isNull(), eq("sistema"), eq(AvisosCorreo.ACCION_AVISO_CERTIFICADO_ENVIADO),
                eq("CERTIFICADO"), eq(77L), eq("tipo=CERTIFICADO_ALTERADO, destinatarios=3, enviados=3"));
        verify(auditoria, never()).registrarComo(any(), any(), eq(AvisosCorreo.ACCION_AVISO_ENVIADO), any(), any(),
                any());
    }

    @Test
    void unCertificadoAlteradoSinDestinatariosQuedaRegistradoSinEnviar() {
        when(usuarios.correosActivosDeRol("ADMIN")).thenReturn(List.of());
        AvisosCorreo sinNadie = crear(List.of());

        AvisoCorreo aviso = sinNadie.avisarCertificado(TipoAviso.CERTIFICADO_ALTERADO, 77L, MENSAJE);

        assertThat(aviso.getEstado()).isEqualTo(EstadoAviso.SIN_DESTINATARIOS);
        assertThat(aviso.getCertificadoId()).isEqualTo(77L);
        assertThat(aviso.getMensajeError()).isEqualTo(AvisosCorreo.MOTIVO_SIN_DESTINATARIOS);
        verify(servicio, never()).enviar(anyCollection(), any());
        verify(auditoria, never()).registrarComo(any(), any(), any(), any(), any(), any());
    }

    @Test
    void elMismoCertificadoNoSeAvisaDosVecesYElSegundoIntentoQuedaOmitido() {
        AvisoCorreo primero = avisos.avisarCertificado(TipoAviso.CERTIFICADO_ALTERADO, 77L, MENSAJE);
        AvisoCorreo repetido = avisos.avisarCertificado(TipoAviso.CERTIFICADO_ALTERADO, 77L, MENSAJE);
        AvisoCorreo otroCertificado = avisos.avisarCertificado(TipoAviso.CERTIFICADO_ALTERADO, 78L, MENSAJE);

        assertThat(primero.getEstado()).isEqualTo(EstadoAviso.ENVIADO);
        assertThat(repetido.getEstado()).isEqualTo(EstadoAviso.OMITIDO);
        assertThat(repetido.getEnviados()).isZero();
        assertThat(repetido.getCertificadoId()).isEqualTo(77L);
        assertThat(repetido.getMensajeError()).isEqualTo(AvisosCorreo.MOTIVO_CERTIFICADO_YA_AVISADO)
                .isEqualTo("Este certificado ya se avisó por correo.");
        assertThat(otroCertificado.getEstado()).isEqualTo(EstadoAviso.ENVIADO);
        verify(servicio, times(2)).enviar(anyCollection(), any());
        verify(auditoria, times(2)).registrarComo(isNull(), eq("sistema"),
                eq(AvisosCorreo.ACCION_AVISO_CERTIFICADO_ENVIADO), eq("CERTIFICADO"), any(), any());
    }

    @Test
    void unAvisoFallidoDeUnCertificadoNoImpideReintentarlo() {
        historial.agregarDeCertificado(77L, EstadoAviso.FALLIDO, AHORA.minus(Duration.ofMinutes(5)));

        AvisoCorreo aviso = avisos.avisarCertificado(TipoAviso.CERTIFICADO_ALTERADO, 77L, MENSAJE);

        assertThat(aviso.getEstado()).isEqualTo(EstadoAviso.ENVIADO);
    }

    @Test
    void elSextoCertificadoAlteradoEnVeinticuatroHorasQuedaOmitidoPorElLimite() {
        for (long id = 1; id <= 5; id++) {
            assertThat(avisos.avisarCertificado(TipoAviso.CERTIFICADO_ALTERADO, id, MENSAJE).getEstado())
                    .isEqualTo(EstadoAviso.ENVIADO);
        }

        AvisoCorreo sexto = avisos.avisarCertificado(TipoAviso.CERTIFICADO_ALTERADO, 6L, MENSAJE);

        assertThat(sexto.getEstado()).isEqualTo(EstadoAviso.OMITIDO);
        assertThat(sexto.getMensajeError()).isEqualTo(AvisosCorreo.MOTIVO_LIMITE);
        assertThat(sexto.getCertificadoId()).isEqualTo(6L);
        verify(servicio, times(5)).enviar(anyCollection(), any());
    }

    @Test
    void losCertificadosAlteradosDeHaceMasDeVeinticuatroHorasNoCuentanParaElLimite() {
        for (long id = 1; id <= 5; id++) {
            historial.agregarDeCertificado(id, EstadoAviso.ENVIADO, AHORA.minus(Duration.ofHours(25)));
        }

        assertThat(avisos.avisarCertificado(TipoAviso.CERTIFICADO_ALTERADO, 6L, MENSAJE).getEstado())
                .isEqualTo(EstadoAviso.ENVIADO);
    }

    @Test
    void losAvisosDeRespaldoYDeCertificadoNoSeBloqueanEntreSi() {
        for (long id = 1; id <= 5; id++) {
            assertThat(avisos.avisar(TipoAviso.RESPALDO_FALLIDO, id, MENSAJE).getEstado())
                    .isEqualTo(EstadoAviso.ENVIADO);
        }
        AvisoCorreo certificado = avisos.avisarCertificado(TipoAviso.CERTIFICADO_ALTERADO, 41L, MENSAJE);
        for (long id = 100; id <= 104; id++) {
            avisos.avisarCertificado(TipoAviso.CERTIFICADO_ALTERADO, id, MENSAJE);
        }
        AvisoCorreo respaldoConElMismoId = avisos.avisar(TipoAviso.VERIFICACION_FALLIDA, 41L, MENSAJE);

        assertThat(certificado.getEstado()).isEqualTo(EstadoAviso.ENVIADO);
        assertThat(respaldoConElMismoId.getEstado()).isEqualTo(EstadoAviso.ENVIADO);
        assertThat(respaldoConElMismoId.getCertificadoId()).isNull();
        assertThat(historial.filas()).filteredOn(fila -> fila.getEstado() == EstadoAviso.OMITIDO)
                .singleElement()
                .satisfies(fila -> {
                    assertThat(fila.getTipo()).isEqualTo(TipoAviso.CERTIFICADO_ALTERADO);
                    assertThat(fila.getMensajeError()).isEqualTo(AvisosCorreo.MOTIVO_LIMITE);
                });
    }

    @Test
    void unCertificadoSinPdfSeAvisaConSuTipoYSeAuditaConLaEntidadCertificado() {
        AvisoCorreo aviso = avisos.avisarCertificado(TipoAviso.CERTIFICADO_SIN_ARCHIVO, 77L, MENSAJE);

        assertThat(aviso.getTipo()).isEqualTo(TipoAviso.CERTIFICADO_SIN_ARCHIVO);
        assertThat(aviso.getEstado()).isEqualTo(EstadoAviso.ENVIADO);
        assertThat(aviso.getCertificadoId()).isEqualTo(77L);
        assertThat(aviso.getRespaldoId()).isNull();
        verify(auditoria).registrarComo(isNull(), eq("sistema"), eq(AvisosCorreo.ACCION_AVISO_CERTIFICADO_ENVIADO),
                eq("CERTIFICADO"), eq(77L), eq("tipo=CERTIFICADO_SIN_ARCHIVO, destinatarios=3, enviados=3"));
    }

    @Test
    void elMismoCertificadoSinPdfNoSeAvisaDosVecesYElSegundoIntentoQuedaOmitido() {
        AvisoCorreo primero = avisos.avisarCertificado(TipoAviso.CERTIFICADO_SIN_ARCHIVO, 77L, MENSAJE);
        AvisoCorreo repetido = avisos.avisarCertificado(TipoAviso.CERTIFICADO_SIN_ARCHIVO, 77L, MENSAJE);

        assertThat(primero.getEstado()).isEqualTo(EstadoAviso.ENVIADO);
        assertThat(repetido.getEstado()).isEqualTo(EstadoAviso.OMITIDO);
        assertThat(repetido.getTipo()).isEqualTo(TipoAviso.CERTIFICADO_SIN_ARCHIVO);
        assertThat(repetido.getMensajeError()).isEqualTo("Este certificado ya se avisó por correo.");
        verify(servicio, times(1)).enviar(anyCollection(), any());
    }

    @Test
    void unCertificadoAlteradoYSinPdfDelMismoCertificadoNoSeBloqueanEntreSi() {
        AvisoCorreo alterado = avisos.avisarCertificado(TipoAviso.CERTIFICADO_ALTERADO, 77L, MENSAJE);
        AvisoCorreo sinPdf = avisos.avisarCertificado(TipoAviso.CERTIFICADO_SIN_ARCHIVO, 77L, MENSAJE);
        AvisoCorreo alteradoOtraVez = avisos.avisarCertificado(TipoAviso.CERTIFICADO_ALTERADO, 77L, MENSAJE);
        AvisoCorreo sinPdfOtraVez = avisos.avisarCertificado(TipoAviso.CERTIFICADO_SIN_ARCHIVO, 77L, MENSAJE);

        assertThat(alterado.getEstado()).isEqualTo(EstadoAviso.ENVIADO);
        assertThat(sinPdf.getEstado()).isEqualTo(EstadoAviso.ENVIADO);
        assertThat(alteradoOtraVez.getEstado()).isEqualTo(EstadoAviso.OMITIDO);
        assertThat(sinPdfOtraVez.getEstado()).isEqualTo(EstadoAviso.OMITIDO);
        verify(servicio, times(2)).enviar(anyCollection(), any());
    }

    @Test
    void elSextoCertificadoSinPdfEnVeinticuatroHorasQuedaOmitidoYElLimiteNoCuentaLosAlterados() {
        for (long id = 1; id <= 5; id++) {
            assertThat(avisos.avisarCertificado(TipoAviso.CERTIFICADO_ALTERADO, id, MENSAJE).getEstado())
                    .isEqualTo(EstadoAviso.ENVIADO);
        }
        for (long id = 11; id <= 15; id++) {
            assertThat(avisos.avisarCertificado(TipoAviso.CERTIFICADO_SIN_ARCHIVO, id, MENSAJE).getEstado())
                    .isEqualTo(EstadoAviso.ENVIADO);
        }

        AvisoCorreo sexto = avisos.avisarCertificado(TipoAviso.CERTIFICADO_SIN_ARCHIVO, 16L, MENSAJE);

        assertThat(sexto.getEstado()).isEqualTo(EstadoAviso.OMITIDO);
        assertThat(sexto.getMensajeError()).isEqualTo(AvisosCorreo.MOTIVO_LIMITE);
        assertThat(sexto.getCertificadoId()).isEqualTo(16L);
        verify(servicio, times(10)).enviar(anyCollection(), any());
    }

    @Test
    void losCertificadosSinPdfDeHaceMasDeVeinticuatroHorasNoCuentanParaElLimite() {
        for (long id = 1; id <= 5; id++) {
            historial.agregarDeCertificado(TipoAviso.CERTIFICADO_SIN_ARCHIVO, id, EstadoAviso.ENVIADO,
                    AHORA.minus(Duration.ofHours(25)));
        }

        assertThat(avisos.avisarCertificado(TipoAviso.CERTIFICADO_SIN_ARCHIVO, 6L, MENSAJE).getEstado())
                .isEqualTo(EstadoAviso.ENVIADO);
    }

    @Test
    void unAvisoDeRespaldoNoAceptaNingunoDeLosTiposDeCertificado() {
        assertThatThrownBy(() -> avisos.avisar(TipoAviso.CERTIFICADO_ALTERADO, 41L, MENSAJE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> avisos.avisar(TipoAviso.CERTIFICADO_SIN_ARCHIVO, 41L, MENSAJE))
                .isInstanceOf(IllegalArgumentException.class);
        verify(servicio, never()).enviar(anyCollection(), any());
        assertThat(historial.filas()).isEmpty();
    }

    @Test
    void unAvisoDeCertificadoNoAceptaLosTiposDeRespaldoNiElDePrueba() {
        for (TipoAviso tipo : List.of(TipoAviso.RESPALDO_FALLIDO, TipoAviso.VERIFICACION_FALLIDA,
                TipoAviso.SIN_RESPALDO_RECIENTE, TipoAviso.PRUEBA)) {
            assertThatThrownBy(() -> avisos.avisarCertificado(tipo, 77L, MENSAJE))
                    .as(tipo.name())
                    .isInstanceOf(IllegalArgumentException.class);
        }
        verify(servicio, never()).enviar(anyCollection(), any());
        assertThat(historial.filas()).isEmpty();
    }
}
