package ec.edu.ups.tipi.correo;

import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.common.GlobalExceptionHandler;
import ec.edu.ups.tipi.common.PaginaResponse;
import ec.edu.ups.tipi.correo.dto.AvisoCorreoResponse;
import ec.edu.ups.tipi.correo.dto.EstadoCorreoResponse;
import ec.edu.ups.tipi.correo.dto.PruebaCorreoResponse;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.usuarios.Rol;
import ec.edu.ups.tipi.usuarios.Usuario;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authorization.method.AuthorizationManagerBeforeMethodInterceptor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CorreoControllerTest {

    private static final AvisoCorreoResponse AVISO = new AvisoCorreoResponse(5L, TipoAviso.RESPALDO_FALLIDO,
            EstadoAviso.ENVIADO, 41L, null, 2, 2, null, null, Instant.parse("2026-12-07T13:00:00Z"));

    private CorreoService service;
    private MockMvc mockMvc;

    @BeforeEach
    void preparar() {
        service = mock(CorreoService.class);
        ProxyFactory fabrica = new ProxyFactory(new CorreoController(service));
        fabrica.setProxyTargetClass(true);
        fabrica.addAdvisor(AuthorizationManagerBeforeMethodInterceptor.preAuthorize());
        mockMvc = MockMvcBuilders.standaloneSetup(fabrica.getProxy())
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
    }

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void elControladorSoloAdmiteAlAdministrador() {
        assertThat(CorreoController.class.getAnnotation(PreAuthorize.class).value()).isEqualTo("hasRole('ADMIN')");
    }

    @Test
    void elEstadoNoExponeUsuarioNiContrasena() throws Exception {
        autenticar("ADMIN");
        when(service.estado(any())).thenReturn(new EstadoCorreoResponse("smtp.uni.edu.ec", 587,
                ModoSeguridad.STARTTLS, "TIPI 3.0 <no-responder@uni.edu.ec>", true, 10, 3, 2, 1, 0,
                "admin@uni.edu.ec", 3, 10, AVISO, null));

        String cuerpo = mockMvc.perform(get("/api/correo/estado"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.servidor").value("smtp.uni.edu.ec"))
                .andExpect(jsonPath("$.seguridad").value("STARTTLS"))
                .andExpect(jsonPath("$.destinatarios").value(3))
                .andExpect(jsonPath("$.ultimoAviso.estado").value("ENVIADO"))
                .andReturn().getResponse().getContentAsString();

        assertThat(cuerpo).doesNotContainIgnoringCase("password").doesNotContainIgnoringCase("username");
    }

    @Test
    void laPruebaIgnoraCualquierDireccionDelCuerpoYUsaLaDelAdministrador() throws Exception {
        UsuarioPrincipal admin = autenticar("ADMIN");
        when(service.enviarPrueba(any())).thenReturn(new PruebaCorreoResponse(9L, "admin@uni.edu.ec",
                EstadoAviso.ENVIADO, "smtp.uni.edu.ec:587", ModoSeguridad.STARTTLS, Instant.parse("2026-12-07T13:00:00Z")));

        mockMvc.perform(post("/api/correo/prueba").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destinatario\":\"atacante@otro.ec\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.destinatario").value("admin@uni.edu.ec"))
                .andExpect(jsonPath("$.estado").value("ENVIADO"));

        ArgumentCaptor<UsuarioPrincipal> quien = ArgumentCaptor.forClass(UsuarioPrincipal.class);
        verify(service).enviarPrueba(quien.capture());
        assertThat(quien.getValue().getId()).isEqualTo(admin.getId());
    }

    @Test
    void unFalloSmtpRespondeBadGatewayConProblemDetail() throws Exception {
        autenticar("ADMIN");
        when(service.enviarPrueba(any())).thenThrow(new ApiException(HttpStatus.BAD_GATEWAY,
                "No se pudo enviar el correo de prueba. El servidor SMTP smtp.uni.edu.ec:587 no respondió en 10 segundos."));

        mockMvc.perform(post("/api/correo/prueba"))
                .andExpect(status().isBadGateway())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(containsString("no respondió en 10 segundos")))
                .andExpect(jsonPath("$.detail").value(not(containsString("Exception"))));
    }

    @Test
    void laCuartaPruebaRespondeDemasiadasSolicitudes() throws Exception {
        autenticar("ADMIN");
        when(service.enviarPrueba(any())).thenThrow(new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                CorreoService.MENSAJE_LIMITE));

        mockMvc.perform(post("/api/correo/prueba"))
                .andExpect(status().isTooManyRequests())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(CorreoService.MENSAJE_LIMITE));
    }

    @Test
    void elHistorialEsPaginado() throws Exception {
        autenticar("ADMIN");
        when(service.listar(0, 10)).thenReturn(new PaginaResponse<>(List.of(AVISO), 0, 10, 1, 1));

        mockMvc.perform(get("/api/correo/avisos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contenido[0].tipo").value("RESPALDO_FALLIDO"))
                .andExpect(jsonPath("$.contenido[0].respaldoId").value(41))
                .andExpect(jsonPath("$.totalElementos").value(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"COORDINADOR", "RESP_INSTITUCIONAL", "DOCENTE", "CONSULTA"})
    void losDemasRolesRecibenProhibido(String rol) throws Exception {
        autenticar(rol);

        mockMvc.perform(get("/api/correo/estado"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
        mockMvc.perform(post("/api/correo/prueba")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/correo/avisos")).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    private static UsuarioPrincipal autenticar(String codigoRol) {
        Rol rol = new Rol();
        rol.setCodigo(codigoRol);
        Usuario usuario = new Usuario();
        usuario.setId(1L);
        usuario.setUsername(codigoRol.toLowerCase());
        usuario.setEmail(codigoRol.toLowerCase() + "@uni.edu.ec");
        usuario.setRol(rol);
        usuario.setActivo(true);
        UsuarioPrincipal principal = new UsuarioPrincipal(usuario);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
        return principal;
    }
}
