package ec.edu.ups.tipi.respaldos;

import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.common.GlobalExceptionHandler;
import ec.edu.ups.tipi.common.PaginaResponse;
import ec.edu.ups.tipi.respaldos.dto.EstadoRespaldosResponse;
import ec.edu.ups.tipi.respaldos.dto.RespaldoResponse;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.usuarios.Rol;
import ec.edu.ups.tipi.usuarios.Usuario;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authorization.method.AuthorizationManagerBeforeMethodInterceptor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RespaldoControllerTest {

    private static final RespaldoResponse EN_CURSO = new RespaldoResponse(7L, "tipi-respaldo-20261203-093000.tipibak",
            OrigenRespaldo.MANUAL, EstadoRespaldo.EN_CURSO, 1L, "admin", Instant.parse("2026-12-03T14:30:00Z"), null,
            null, null, null, null, "0123456789abcdef", null, null, null, null);

    private static final RespaldoResponse COMPLETADO = new RespaldoResponse(8L, "tipi-respaldo-20261203-023000.tipibak",
            OrigenRespaldo.PROGRAMADO, EstadoRespaldo.COMPLETADO, null, null, Instant.parse("2026-12-03T07:30:00Z"),
            Instant.parse("2026-12-03T07:30:20Z"), 4096L, "ab".repeat(32), "23", 4, "0123456789abcdef", null,
            Instant.parse("2026-12-03T15:00:00Z"), ResultadoVerificacion.CORRECTA, null);

    private RespaldoService service;
    private MockMvc mockMvc;
    private MockMvc mockMvcConSeguridad;

    @BeforeEach
    void preparar() {
        service = mock(RespaldoService.class);
        RespaldoController controlador = new RespaldoController(service);
        mockMvc = construir(controlador);
        ProxyFactory fabrica = new ProxyFactory(controlador);
        fabrica.setProxyTargetClass(true);
        fabrica.addAdvisor(AuthorizationManagerBeforeMethodInterceptor.preAuthorize());
        mockMvcConSeguridad = construir(fabrica.getProxy());
    }

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void elControladorSoloAdmiteAlAdministrador() {
        PreAuthorize regla = RespaldoController.class.getAnnotation(PreAuthorize.class);

        assertThat(regla.value()).isEqualTo("hasRole('ADMIN')");
    }

    @Test
    void solicitarRespondeAceptadoConUbicacion() throws Exception {
        autenticar("ADMIN");
        when(service.solicitar(any())).thenReturn(EN_CURSO);

        mockMvcConSeguridad.perform(post("/api/respaldos"))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Location", "http://localhost/api/respaldos/7"))
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.estado").value("EN_CURSO"))
                .andExpect(jsonPath("$.origen").value("MANUAL"))
                .andExpect(jsonPath("$.solicitadoPor").value("admin"));
        verify(service).solicitar(any());
    }

    @Test
    void solicitarConUnRespaldoEnCursoRespondeConflicto() throws Exception {
        when(service.solicitar(any())).thenThrow(new ApiException(HttpStatus.CONFLICT,
                "Ya hay un respaldo en curso; espere a que termine antes de solicitar otro."));

        mockMvc.perform(post("/api/respaldos"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(containsString("en curso")));
    }

    @Test
    void solicitarConRespaldosDeshabilitadosRespondeServicioNoDisponible() throws Exception {
        when(service.solicitar(any())).thenThrow(new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                "Los respaldos están deshabilitados en este servidor (RESPALDO_HABILITADO=false)."));

        mockMvc.perform(post("/api/respaldos"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(containsString("deshabilitados")));
    }

    @Test
    void elEstadoNoExponeLaClaveNiRutasDelServidor() throws Exception {
        when(service.estado()).thenReturn(new EstadoRespaldosResponse(true, true, "0123456789abcdef",
                "0 30 2 * * *", "America/Guayaquil", OffsetDateTime.parse("2026-12-04T02:30:00-05:00"), 14, 3,
                true, EN_CURSO, false, null, null, null));

        String cuerpo = mockMvc.perform(get("/api/respaldos/estado"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.habilitado").value(true))
                .andExpect(jsonPath("$.cron").value("0 30 2 * * *"))
                .andExpect(jsonPath("$.hayEnCurso").value(true))
                .andExpect(jsonPath("$.enCurso.id").value(7))
                .andReturn().getResponse().getContentAsString();

        assertThat(cuerpo).doesNotContain("clave\"").doesNotContain("directorio").doesNotContain("respaldos/");
    }

    @Test
    void listaPaginadaYDetalle() throws Exception {
        when(service.listar(0, 20)).thenReturn(new PaginaResponse<>(List.of(EN_CURSO), 0, 20, 1, 1));
        when(service.obtener(99L)).thenThrow(new ApiException(HttpStatus.NOT_FOUND, "No existe el respaldo 99."));

        mockMvc.perform(get("/api/respaldos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contenido[0].nombreArchivo").value("tipi-respaldo-20261203-093000.tipibak"))
                .andExpect(jsonPath("$.totalElementos").value(1));
        mockMvc.perform(get("/api/respaldos/99"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("No existe el respaldo 99."));
    }

    @Test
    void verificarRespondeAceptadoConUbicacionDelRespaldo() throws Exception {
        autenticar("ADMIN");
        when(service.solicitarVerificacion(any(), any())).thenReturn(COMPLETADO);

        mockMvcConSeguridad.perform(post("/api/respaldos/8/verificacion"))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Location", "http://localhost/api/respaldos/8"))
                .andExpect(jsonPath("$.id").value(8))
                .andExpect(jsonPath("$.estado").value("COMPLETADO"))
                .andExpect(jsonPath("$.verificacion").value("CORRECTA"))
                .andExpect(jsonPath("$.verificadoEn").value("2026-12-03T15:00:00Z"));
        verify(service).solicitarVerificacion(org.mockito.ArgumentMatchers.eq(8L), any());
    }

    @Test
    void verificarUnRespaldoInexistenteRespondeNoEncontrado() throws Exception {
        when(service.solicitarVerificacion(any(), any()))
                .thenThrow(new ApiException(HttpStatus.NOT_FOUND, "No existe el respaldo 99."));

        mockMvc.perform(post("/api/respaldos/99/verificacion"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("No existe el respaldo 99."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Solo se verifican respaldos COMPLETADO; el respaldo 7 está ELIMINADO.",
            "Ya hay un respaldo o una verificación en curso; espere a que termine."})
    void verificarUnRespaldoEliminadoOConAlgoEnCursoRespondeConflicto(String mensaje) throws Exception {
        when(service.solicitarVerificacion(any(), any())).thenThrow(new ApiException(HttpStatus.CONFLICT, mensaje));

        mockMvc.perform(post("/api/respaldos/7/verificacion"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(mensaje));
    }

    @ParameterizedTest
    @ValueSource(strings = {"COORDINADOR", "RESP_INSTITUCIONAL", "DOCENTE", "CONSULTA"})
    void losDemasRolesRecibenProhibido(String rol) throws Exception {
        autenticar(rol);

        mockMvcConSeguridad.perform(post("/api/respaldos"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
        mockMvcConSeguridad.perform(get("/api/respaldos/estado")).andExpect(status().isForbidden());
        mockMvcConSeguridad.perform(get("/api/respaldos")).andExpect(status().isForbidden());
        mockMvcConSeguridad.perform(get("/api/respaldos/7")).andExpect(status().isForbidden());
        mockMvcConSeguridad.perform(post("/api/respaldos/7/verificacion")).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    private static MockMvc construir(Object controlador) {
        return MockMvcBuilders.standaloneSetup(controlador)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
    }

    private static void autenticar(String codigoRol) {
        Rol rol = new Rol();
        rol.setCodigo(codigoRol);
        Usuario usuario = new Usuario();
        usuario.setId(1L);
        usuario.setUsername(codigoRol.toLowerCase());
        usuario.setRol(rol);
        usuario.setActivo(true);
        UsuarioPrincipal principal = new UsuarioPrincipal(usuario);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }
}
