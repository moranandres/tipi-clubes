package ec.edu.ups.tipi.certificados;

import ec.edu.ups.tipi.almacenamiento.AlmacenamientoArchivos;
import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.estudiantes.Estudiante;
import ec.edu.ups.tipi.estudiantes.EstudianteRepository;
import ec.edu.ups.tipi.security.AlcanceInstitucional;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class LecturaDelPdfDelCertificadoTest {

    private static final Long ID = 501L;
    private static final String RUTA = "certificados/2026/12/3f1c2b9e-ruta-interna.pdf";
    private static final String VERIFICACION = "TIPI-7K2M-9QXR-4HTB";
    private static final String CODIGO_ESTUDIANTE = "EST-000321";
    private static final String MENSAJE_PDF_FALTANTE = "El PDF del certificado " + VERIFICACION
            + " no está disponible en el servidor. El certificado sigue registrado y su código puede verificarse "
            + "públicamente. Informe al Administrador del sistema.";
    private static final String DETALLE = "codigo=" + CODIGO_ESTUDIANTE + ", verificacion=" + VERIFICACION + ", motivo=";

    @Mock
    private CertificadoRepository certificadoRepository;

    @Mock
    private EstudianteRepository estudianteRepository;

    @Mock
    private AlmacenamientoArchivos almacenamiento;

    @Mock
    private AlcanceInstitucional alcance;

    @Mock
    private AuditoriaService auditoria;

    @Mock
    private ApplicationEventPublisher eventos;

    @Mock
    private UsuarioPrincipal usuario;

    @InjectMocks
    private CertificadoService service;

    @BeforeEach
    void preparar() {
        Certificado certificado = new Certificado();
        certificado.setId(ID);
        certificado.setCodigoVerificacion(VERIFICACION);
        certificado.setEstudianteId(9L);
        certificado.setInstitucionId(3L);
        certificado.setClubId(4L);
        certificado.setEstado(EstadoCertificado.EMITIDO);
        certificado.setArchivoRuta(RUTA);
        certificado.setArchivoHash("a".repeat(64));
        certificado.setArchivoTamano(2048L);
        Estudiante estudiante = new Estudiante();
        estudiante.setCodigoInterno(CODIGO_ESTUDIANTE);
        when(certificadoRepository.findById(ID)).thenReturn(Optional.of(certificado));
        when(alcance.esGlobal(usuario)).thenReturn(true);
        when(estudianteRepository.findById(9L)).thenReturn(Optional.of(estudiante));
    }

    @Test
    void unaRutaFueraDelAlmacenamientoDevuelveElMismo400YQuedaEnElLogYEnLaAuditoria(CapturedOutput salida) {
        ApiException original = new ApiException(HttpStatus.BAD_REQUEST, "Ruta de archivo no válida.");
        when(almacenamiento.abrir(RUTA)).thenThrow(original);

        ApiException lanzada = catchThrowableOfType(ApiException.class, () -> service.descargar(ID, usuario));

        assertThat(lanzada).isSameAs(original);
        assertThat(lanzada.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(lanzada.getMessage()).isEqualTo("Ruta de archivo no válida.");
        verify(auditoria).registrarAunqueFalle("CERTIFICADO_ARCHIVO_NO_DISPONIBLE", "CERTIFICADO", ID,
                DETALLE + "RUTA_FUERA_DEL_ALMACENAMIENTO");
        assertThat(salida.getAll()).contains("El PDF del certificado " + ID
                + " no se pudo abrir: RUTA_FUERA_DEL_ALMACENAMIENTO");
        sinDescargaNiAviso();
    }

    @Test
    void unPdfInexistenteDevuelveUn404QueLoExplicaQuedaEnElLogYEnLaAuditoriaYPublicaElAviso(CapturedOutput salida) {
        when(almacenamiento.abrir(RUTA)).thenThrow(new ApiException(HttpStatus.NOT_FOUND,
                "El archivo no se encuentra en el repositorio."));
        when(usuario.getUsername()).thenReturn("resp.pruebas");
        Instant antes = Instant.now();

        ApiException lanzada = catchThrowableOfType(ApiException.class, () -> service.descargar(ID, usuario));

        assertThat(lanzada.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(lanzada.getMessage()).isEqualTo(MENSAJE_PDF_FALTANTE);
        verify(auditoria).registrarAunqueFalle("CERTIFICADO_ARCHIVO_NO_DISPONIBLE", "CERTIFICADO", ID,
                DETALLE + "ARCHIVO_INEXISTENTE");
        assertThat(salida.getAll()).contains("El PDF del certificado " + ID + " no se pudo abrir: ARCHIVO_INEXISTENTE");
        ArgumentCaptor<CertificadoSinArchivo> evento = ArgumentCaptor.forClass(CertificadoSinArchivo.class);
        verify(eventos).publishEvent(evento.capture());
        assertThat(evento.getValue().certificadoId()).isEqualTo(ID);
        assertThat(evento.getValue().identificadorUsuario()).isEqualTo("resp.pruebas");
        assertThat(evento.getValue().momento()).isBetween(antes, Instant.now());
        verify(auditoria, never()).registrar(eq("CERTIFICADO_DESCARGADO"), any(), any(), any());
        verify(auditoria, never()).registrarAunqueFalle(eq("CERTIFICADO_HUELLA_ALTERADA"), any(), any(), any());
    }

    @Test
    void unFalloDelPublicadorNoCambiaEl404QueRecibeElUsuarioYSoloQuedaEnElLog(CapturedOutput salida) {
        when(almacenamiento.abrir(RUTA)).thenThrow(new ApiException(HttpStatus.NOT_FOUND,
                "El archivo no se encuentra en el repositorio."));
        when(usuario.getUsername()).thenReturn("resp.pruebas");
        doThrow(new IllegalStateException("Ejecutor de tareas detenido")).when(eventos).publishEvent(any(Object.class));

        ApiException lanzada = catchThrowableOfType(ApiException.class, () -> service.descargar(ID, usuario));

        assertThat(lanzada.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(lanzada.getMessage()).isEqualTo(MENSAJE_PDF_FALTANTE);
        assertThat(salida.getAll()).contains("del PDF que falta del certificado " + ID, "Ejecutor de tareas detenido");
        verify(auditoria).registrarAunqueFalle("CERTIFICADO_ARCHIVO_NO_DISPONIBLE", "CERTIFICADO", ID,
                DETALLE + "ARCHIVO_INEXISTENTE");
        verify(auditoria, never()).registrar(eq("CERTIFICADO_DESCARGADO"), any(), any(), any());
    }

    @Test
    void unErrorDeLecturaDevuelveElMismo500YDejaLaCausaEnElLogSinLaRutaEnLaAuditoria(CapturedOutput salida)
            throws IOException {
        Resource recurso = mock(Resource.class);
        when(recurso.getInputStream()).thenThrow(new AccessDeniedException(RUTA));
        when(almacenamiento.abrir(RUTA)).thenReturn(recurso);

        ApiException lanzada = catchThrowableOfType(ApiException.class, () -> service.descargar(ID, usuario));

        assertThat(lanzada.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(lanzada.getMessage()).isEqualTo("No se pudo leer el archivo del certificado.");
        ArgumentCaptor<String> detalle = ArgumentCaptor.forClass(String.class);
        verify(auditoria).registrarAunqueFalle(eq("CERTIFICADO_ARCHIVO_NO_DISPONIBLE"), eq("CERTIFICADO"), eq(ID),
                detalle.capture());
        assertThat(detalle.getValue()).isEqualTo(DETALLE + "ERROR_DE_LECTURA, error=AccessDeniedException")
                .doesNotContain(RUTA);
        assertThat(salida.getAll()).contains("El PDF del certificado " + ID + " no se pudo leer: ERROR_DE_LECTURA",
                "java.nio.file.AccessDeniedException: " + RUTA);
        sinDescargaNiAviso();
    }

    @Test
    void siLaAuditoriaFallaElUsuarioRecibeElMismoErrorYSoloQuedaEnElLog(CapturedOutput salida) {
        ApiException original = new ApiException(HttpStatus.BAD_REQUEST, "Ruta de archivo no válida.");
        when(almacenamiento.abrir(RUTA)).thenThrow(original);
        doThrow(new IllegalStateException("Base de datos no disponible")).when(auditoria)
                .registrarAunqueFalle(anyString(), anyString(), any(), anyString());

        ApiException lanzada = catchThrowableOfType(ApiException.class, () -> service.descargar(ID, usuario));

        assertThat(lanzada).isSameAs(original);
        assertThat(salida.getAll()).contains("que el PDF del certificado " + ID,
                "Base de datos no disponible");
        sinDescargaNiAviso();
    }

    @Test
    void siLaAuditoriaFallaConElPdfInexistenteElUsuarioRecibeIgualEl404QueLoExplicaYSePublicaElAviso(
            CapturedOutput salida) {
        when(almacenamiento.abrir(RUTA)).thenThrow(new ApiException(HttpStatus.NOT_FOUND,
                "El archivo no se encuentra en el repositorio."));
        when(usuario.getUsername()).thenReturn("resp.pruebas");
        doThrow(new IllegalStateException("Base de datos no disponible")).when(auditoria)
                .registrarAunqueFalle(anyString(), anyString(), any(), anyString());

        ApiException lanzada = catchThrowableOfType(ApiException.class, () -> service.descargar(ID, usuario));

        assertThat(lanzada.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(lanzada.getMessage()).isEqualTo(MENSAJE_PDF_FALTANTE);
        assertThat(salida.getAll()).contains("que el PDF del certificado " + ID, "Base de datos no disponible");
        verify(eventos).publishEvent(any(CertificadoSinArchivo.class));
    }

    @Test
    void unPdfConOtraHuellaPublicaElEventoDelAvisoConLosDatosDelIntento() {
        when(almacenamiento.abrir(RUTA)).thenReturn(new ByteArrayResource(new byte[] {37, 80, 68, 70, 45}));
        when(usuario.getUsername()).thenReturn("admin.pruebas");

        ApiException lanzada = catchThrowableOfType(ApiException.class, () -> service.descargar(ID, usuario));

        assertThat(lanzada.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        ArgumentCaptor<CertificadoAlterado> evento = ArgumentCaptor.forClass(CertificadoAlterado.class);
        verify(eventos).publishEvent(evento.capture());
        assertThat(evento.getValue().certificadoId()).isEqualTo(ID);
        assertThat(evento.getValue().identificadorUsuario()).isEqualTo("admin.pruebas");
        assertThat(evento.getValue().tamanoRegistrado()).isEqualTo(2048L);
        assertThat(evento.getValue().tamanoLeido()).isEqualTo(5L);
        assertThat(evento.getValue().momento()).isNotNull();
        verify(auditoria).registrarAunqueFalle(eq("CERTIFICADO_HUELLA_ALTERADA"), eq("CERTIFICADO"), eq(ID),
                anyString());
        verify(auditoria, never()).registrarAunqueFalle(eq("CERTIFICADO_ARCHIVO_NO_DISPONIBLE"), any(), any(), any());
        verify(auditoria, never()).registrar(eq("CERTIFICADO_DESCARGADO"), any(), any(), any());
    }

    private void sinDescargaNiAviso() {
        verify(auditoria, never()).registrar(eq("CERTIFICADO_DESCARGADO"), any(), any(), any());
        verify(auditoria, never()).registrarAunqueFalle(eq("CERTIFICADO_HUELLA_ALTERADA"), any(), any(), any());
        verifyNoInteractions(eventos);
    }
}
