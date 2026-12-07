package ec.edu.ups.tipi.respaldos;

import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.correo.AvisoCorreo;
import ec.edu.ups.tipi.correo.AvisosCorreo;
import ec.edu.ups.tipi.correo.CorreoPropiedades;
import ec.edu.ups.tipi.correo.DestinatariosAvisos;
import ec.edu.ups.tipi.correo.EstadoAviso;
import ec.edu.ups.tipi.correo.HistorialDeAvisosEnMemoria;
import ec.edu.ups.tipi.correo.MensajeCorreo;
import ec.edu.ups.tipi.correo.ResultadoEnvio;
import ec.edu.ups.tipi.correo.ServicioCorreo;
import ec.edu.ups.tipi.correo.TipoAviso;
import ec.edu.ups.tipi.usuarios.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AvisosRespaldosTest {

    private static final Instant AHORA = Instant.parse("2026-12-07T13:00:00Z");
    private static final String HUELLA = "0123456789abcdef";
    private static final String WEB = "https://clubes.uni.edu.ec/";

    private HistorialDeAvisosEnMemoria historial;
    private ServicioCorreo servicio;
    private RespaldoRepository repository;
    private AvisosRespaldos avisos;

    @BeforeEach
    void preparar() {
        historial = new HistorialDeAvisosEnMemoria();
        servicio = mock(ServicioCorreo.class);
        repository = mock(RespaldoRepository.class);
        when(servicio.enviar(anyCollection(), any())).thenReturn(new ResultadoEnvio(1, 1, null));
        avisos = crear(true, AHORA);
    }

    private AvisosRespaldos crear(boolean habilitados, Instant ahora) {
        UsuarioRepository usuarios = mock(UsuarioRepository.class);
        when(usuarios.correosActivosDeRol("ADMIN")).thenReturn(List.of("admin@uni.edu.ec"));
        DestinatariosAvisos destinatarios = new DestinatariosAvisos(usuarios,
                new CorreoPropiedades("TIPI 3.0 <no-responder@uni.edu.ec>", List.of(), "0 0 8 * * *"));
        Clock reloj = Clock.fixed(ahora, ZoneOffset.UTC);
        AvisosCorreo avisosCorreo = new AvisosCorreo(historial.repositorio(), servicio, destinatarios,
                mock(AuditoriaService.class), reloj);
        RespaldoPropiedades propiedades = new RespaldoPropiedades(habilitados, "", "target/respaldos-avisos",
                "0 30 2 * * *", 14, "pg_dump", "pg_restore", 30);
        return new AvisosRespaldos(avisosCorreo, historial.repositorio(), repository, propiedades, WEB, reloj);
    }

    @Test
    void conElUltimoCompletadoDeHace27HorasAvisa() {
        when(repository.findFirstByEstadoOrderByInicioDescIdDesc(EstadoRespaldo.COMPLETADO))
                .thenReturn(Optional.of(completado(30L, AHORA.minus(Duration.ofHours(27)))));

        Optional<AvisoCorreo> aviso = avisos.revisarAtrasados();

        assertThat(aviso).get().extracting(AvisoCorreo::getTipo, AvisoCorreo::getEstado, AvisoCorreo::getRespaldoId)
                .containsExactly(TipoAviso.SIN_RESPALDO_RECIENTE, EstadoAviso.ENVIADO, null);
        MensajeCorreo mensaje = mensajeEnviado();
        assertThat(mensaje.asunto()).isEqualTo("TIPI 3.0: no hay un respaldo completado en las últimas 26 horas");
        assertThat(mensaje.valores().get("ultimo")).isEqualTo("6 de diciembre de 2026, 05:00 (hora de Guayaquil), N.º 30");
        assertThat(mensaje.valores().get("enlace")).isEqualTo("https://clubes.uni.edu.ec/portal/respaldos");
    }

    @Test
    void conElUltimoCompletadoDeHaceDosHorasNoAvisa() {
        when(repository.findFirstByEstadoOrderByInicioDescIdDesc(EstadoRespaldo.COMPLETADO))
                .thenReturn(Optional.of(completado(31L, AHORA.minus(Duration.ofHours(2)))));

        assertThat(avisos.revisarAtrasados()).isEmpty();
        verify(servicio, never()).enviar(anyCollection(), any());
    }

    @Test
    void sinNingunRespaldoCompletadoAvisa() {
        when(repository.findFirstByEstadoOrderByInicioDescIdDesc(EstadoRespaldo.COMPLETADO)).thenReturn(Optional.empty());

        assertThat(avisos.revisarAtrasados()).isPresent();
        assertThat(mensajeEnviado().valores().get("ultimo")).isEqualTo("Ninguno todavía");
    }

    @Test
    void conLosRespaldosDeshabilitadosNoAvisa() {
        AvisosRespaldos deshabilitados = crear(false, AHORA);

        assertThat(deshabilitados.revisarAtrasados()).isEmpty();
        verify(repository, never()).findFirstByEstadoOrderByInicioDescIdDesc(any());
        verify(servicio, never()).enviar(anyCollection(), any());
    }

    @Test
    void soloAvisaUnaVezPorDiaEnGuayaquil() {
        when(repository.findFirstByEstadoOrderByInicioDescIdDesc(EstadoRespaldo.COMPLETADO)).thenReturn(Optional.empty());

        assertThat(avisos.revisarAtrasados()).isPresent();
        assertThat(avisos.revisarAtrasados()).isEmpty();
        assertThat(crear(true, Instant.parse("2026-12-08T04:59:00Z")).revisarAtrasados()).isEmpty();
        assertThat(crear(true, Instant.parse("2026-12-08T05:00:00Z")).revisarAtrasados()).isPresent();

        verify(servicio, times(2)).enviar(anyCollection(), any());
    }

    @Test
    void siElAvisoDelDiaFallaSeReintentaEnLaSiguienteRevision() {
        when(repository.findFirstByEstadoOrderByInicioDescIdDesc(EstadoRespaldo.COMPLETADO)).thenReturn(Optional.empty());
        when(servicio.enviar(anyCollection(), any())).thenReturn(new ResultadoEnvio(1, 0, "Sin conexión."))
                .thenReturn(new ResultadoEnvio(1, 1, null));

        assertThat(avisos.revisarAtrasados()).get().extracting(AvisoCorreo::getEstado).isEqualTo(EstadoAviso.FALLIDO);
        assertThat(avisos.revisarAtrasados()).get().extracting(AvisoCorreo::getEstado).isEqualTo(EstadoAviso.ENVIADO);
    }

    @Test
    void elAvisoDeFalloNoLlevaRutasNiLaHuellaYEnlazaAlDetalle() {
        Respaldo fallido = fallido(42L, "No se pudo ejecutar pg_dump («/opt/tipi/bin/pg_dump»); revise "
                + "C:\\tipi\\respaldos\\parcial.tmp y RESPALDO_DIR.");
        when(repository.findById(42L)).thenReturn(Optional.of(fallido));

        Optional<AvisoCorreo> aviso = avisos.avisarFallo(new AvisoDeRespaldo(TipoAviso.RESPALDO_FALLIDO, 42L));

        assertThat(aviso).get().extracting(AvisoCorreo::getEstado).isEqualTo(EstadoAviso.ENVIADO);
        MensajeCorreo mensaje = mensajeEnviado();
        String todo = mensaje.asunto() + mensaje.textoPlano() + mensaje.html() + mensaje.valores();
        assertThat(mensaje.asunto()).isEqualTo("TIPI 3.0: el respaldo del {{dia}} falló");
        assertThat(mensaje.valores().get("dia")).isEqualTo("7 dic");
        assertThat(mensaje.valores().get("momento")).isEqualTo("7 de diciembre de 2026, 07:30 (hora de Guayaquil)");
        assertThat(mensaje.valores().get("enlace")).isEqualTo("https://clubes.uni.edu.ec/portal/respaldos/42");
        assertThat(mensaje.valores().get("origen")).isEqualTo("Programado");
        assertThat(mensaje.valores().get("error")).isEqualTo("No se pudo ejecutar pg_dump («[ruta del servidor]»); "
                + "revise [ruta del servidor] y RESPALDO_DIR.");
        assertThat(todo).doesNotContain("/opt/tipi").doesNotContain("C:\\tipi").doesNotContain(HUELLA)
                .doesNotContain("tipi-respaldo-");
        assertThat(mensaje.textoPlano()).contains("Qué hacer:").contains("{{enlace}}");
    }

    @Test
    void elAvisoDeVerificacionDescribeElMotivo() {
        Respaldo respaldo = completado(43L, Instant.parse("2026-12-07T07:30:00Z"));
        respaldo.setVerificadoEn(Instant.parse("2026-12-07T07:31:00Z"));
        respaldo.setVerificacion(ResultadoVerificacion.FALLIDA);
        respaldo.setVerificacionMensaje("El archivo no coincide con el tamaño o el SHA-256 registrados al generar el respaldo.");
        when(repository.findById(43L)).thenReturn(Optional.of(respaldo));

        avisos.avisarFallo(new AvisoDeRespaldo(TipoAviso.VERIFICACION_FALLIDA, 43L));

        MensajeCorreo mensaje = mensajeEnviado();
        assertThat(mensaje.asunto()).isEqualTo("TIPI 3.0: la verificación del respaldo del {{dia}} falló");
        assertThat(mensaje.valores().get("error")).startsWith("El archivo no coincide");
        assertThat(mensaje.valores().get("verificado")).isEqualTo("7 de diciembre de 2026, 02:31 (hora de Guayaquil)");
    }

    @Test
    void unFalloSmtpNoCambiaElRespaldo() {
        Respaldo fallido = fallido(44L, "pg_dump terminó con código 1: error de conexión");
        when(repository.findById(44L)).thenReturn(Optional.of(fallido));
        when(servicio.enviar(anyCollection(), any())).thenReturn(new ResultadoEnvio(1, 0,
                "No se pudo conectar con el servidor SMTP smtp.uni.edu.ec:587."));

        avisos.alFallar(new AvisoDeRespaldo(TipoAviso.RESPALDO_FALLIDO, 44L));

        assertThat(historial.filas()).singleElement().extracting(AvisoCorreo::getEstado).isEqualTo(EstadoAviso.FALLIDO);
        assertThat(fallido.getEstado()).isEqualTo(EstadoRespaldo.FALLIDO);
        assertThat(fallido.getMensajeError()).isEqualTo("pg_dump terminó con código 1: error de conexión");
        verify(repository, never()).save(any());
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void unErrorInesperadoAlAvisarNoSePropaga() {
        when(repository.findById(45L)).thenThrow(new IllegalStateException("base no disponible"));

        avisos.alFallar(new AvisoDeRespaldo(TipoAviso.RESPALDO_FALLIDO, 45L));

        assertThat(historial.filas()).isEmpty();
    }

    private MensajeCorreo mensajeEnviado() {
        ArgumentCaptor<MensajeCorreo> mensaje = ArgumentCaptor.forClass(MensajeCorreo.class);
        verify(servicio).enviar(anyCollection(), mensaje.capture());
        return mensaje.getValue();
    }

    private static Respaldo completado(Long id, Instant inicio) {
        Respaldo respaldo = base(id, inicio);
        respaldo.setEstado(EstadoRespaldo.COMPLETADO);
        respaldo.setFin(inicio.plusSeconds(20));
        return respaldo;
    }

    private static Respaldo fallido(Long id, String error) {
        Respaldo respaldo = base(id, Instant.parse("2026-12-07T12:29:50Z"));
        respaldo.setEstado(EstadoRespaldo.FALLIDO);
        respaldo.setFin(Instant.parse("2026-12-07T12:30:00Z"));
        respaldo.setMensajeError(error);
        return respaldo;
    }

    private static Respaldo base(Long id, Instant inicio) {
        Respaldo respaldo = new Respaldo();
        respaldo.setId(id);
        respaldo.setNombreArchivo(GeneradorRespaldo.nombrePara(inicio));
        respaldo.setOrigen(OrigenRespaldo.PROGRAMADO);
        respaldo.setInicio(inicio);
        respaldo.setHuellaClave(HUELLA);
        return respaldo;
    }
}
