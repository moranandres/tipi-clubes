package ec.edu.ups.tipi.auth;

import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.auth.dto.CambiarPasswordRequest;
import ec.edu.ups.tipi.auth.dto.LoginRequest;
import ec.edu.ups.tipi.auth.dto.LoginResponse;
import ec.edu.ups.tipi.auth.dto.UsuarioResumen;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.common.CredencialesInvalidasException;
import ec.edu.ups.tipi.common.DemasiadasSolicitudesException;
import ec.edu.ups.tipi.common.ReglasValidacion;
import ec.edu.ups.tipi.security.BloqueoPorCuentaEIp;
import ec.edu.ups.tipi.security.JwtService;
import ec.edu.ups.tipi.security.LimitePorIp;
import ec.edu.ups.tipi.security.LimitesPorIpConfig;
import ec.edu.ups.tipi.security.TokenRevocado;
import ec.edu.ups.tipi.security.TokenRevocadoRepository;
import ec.edu.ups.tipi.security.TokenValidado;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.usuarios.Usuario;
import ec.edu.ups.tipi.usuarios.UsuarioRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class AuthService {

    public static final String ACCION_CUENTA_BLOQUEADA = "CUENTA_BLOQUEADA";
    public static final String ACCION_CUENTA_ATACADA = "CUENTA_ATACADA";
    public static final String ACCION_CAMBIO_FALLIDO = "CAMBIO_PASSWORD_FALLIDO";

    private static final String CLAVE_DE_RELLENO = "clave-de-relleno-para-igualar-tiempos";

    private final UsuarioRepository usuarioRepository;
    private final TokenRevocadoRepository tokenRevocadoRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditoriaService auditoria;
    private final LimitePorIp limiteDeFallidosPorIp;
    private final BloqueoPorCuentaEIp bloqueoPorCuenta;
    private final String hashFalso;

    public AuthService(UsuarioRepository usuarioRepository,
                       TokenRevocadoRepository tokenRevocadoRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       AuditoriaService auditoria,
                       @Qualifier(LimitesPorIpConfig.LOGIN_FALLIDO) LimitePorIp limiteDeFallidosPorIp,
                       BloqueoPorCuentaEIp bloqueoPorCuenta) {
        this.usuarioRepository = usuarioRepository;
        this.tokenRevocadoRepository = tokenRevocadoRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditoria = auditoria;
        this.limiteDeFallidosPorIp = limiteDeFallidosPorIp;
        this.bloqueoPorCuenta = bloqueoPorCuenta;
        this.hashFalso = passwordEncoder.encode("contrasena-falsa-para-igualar-tiempos");
    }

    @Transactional(noRollbackFor = {CredencialesInvalidasException.class, DemasiadasSolicitudesException.class})
    public LoginResponse login(LoginRequest request, String ip) {
        limiteDeFallidosPorIp.comprobar(ip);
        String identificador = request.identificador().trim();
        Usuario usuario = usuarioRepository.buscarPorIdentificador(identificador).orElse(null);
        String cuenta = BloqueoPorCuentaEIp.cuentaDe(usuario == null ? null : usuario.getId(), identificador);
        bloqueoPorCuenta.comprobar(cuenta, ip);
        try {
            LoginResponse respuesta = autenticar(request, identificador, usuario);
            bloqueoPorCuenta.limpiar(cuenta, ip);
            return respuesta;
        } catch (CredencialesInvalidasException e) {
            limiteDeFallidosPorIp.registrar(ip);
            registrarFalloDeCuenta(usuario, cuenta, ip);
            throw e;
        }
    }

    private LoginResponse autenticar(LoginRequest request, String identificador, Usuario usuario) {
        Instant ahora = Instant.now();

        if (usuario == null) {
            coincide(request.password(), hashFalso);
            auditoria.registrarComo(null, identificador, "LOGIN_FALLIDO", null, null,
                    "Identificador no registrado");
            throw new CredencialesInvalidasException();
        }

        boolean passwordCorrecta = coincide(request.password(), usuario.getPasswordHash());
        boolean bloqueado = usuario.getBloqueadoHasta() != null
                && usuario.getBloqueadoHasta().isAfter(ahora);

        if (bloqueado || !usuario.isActivo()) {
            auditoria.registrarComo(usuario.getId(), usuario.getUsername(), "LOGIN_FALLIDO",
                    "USUARIO", usuario.getId(),
                    bloqueado ? "Cuenta bloqueada temporalmente" : "Cuenta inactiva");
            throw new CredencialesInvalidasException();
        }
        if (!passwordCorrecta) {
            auditoria.registrarComo(usuario.getId(), usuario.getUsername(), "LOGIN_FALLIDO",
                    "USUARIO", usuario.getId(), "Contraseña incorrecta");
            throw new CredencialesInvalidasException();
        }

        usuario.setIntentosFallidos(0);
        usuario.setBloqueadoHasta(null);
        usuario.setUltimoAcceso(ahora);
        auditoria.registrarComo(usuario.getId(), usuario.getUsername(), "LOGIN_EXITOSO",
                "USUARIO", usuario.getId(), null);

        return emitir(usuario);
    }

    @Transactional(noRollbackFor = {ApiException.class, DemasiadasSolicitudesException.class})
    public LoginResponse cambiarPassword(UsuarioPrincipal principal, CambiarPasswordRequest request, String ip) {
        Usuario usuario = buscar(principal.getId());
        String cuenta = BloqueoPorCuentaEIp.cuentaDe(usuario.getId(), null);
        bloqueoPorCuenta.comprobar(cuenta, ip);

        if (!coincide(request.passwordActual(), usuario.getPasswordHash())) {
            auditoria.registrarComo(usuario.getId(), usuario.getUsername(), ACCION_CAMBIO_FALLIDO,
                    "USUARIO", usuario.getId(), "Contraseña actual incorrecta al cambiar la contraseña");
            registrarFalloDeCuenta(usuario, cuenta, ip);
            throw new ApiException(HttpStatus.BAD_REQUEST, "La contraseña actual es incorrecta.");
        }
        bloqueoPorCuenta.limpiar(cuenta, ip);
        if (passwordEncoder.matches(request.passwordNueva(), usuario.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "La contraseña nueva debe ser distinta de la actual.");
        }
        usuario.setPasswordHash(passwordEncoder.encode(request.passwordNueva()));
        usuario.setDebeCambiarPassword(false);
        usuario.invalidarSesiones();
        auditoria.registrar("PASSWORD_CAMBIADA", "USUARIO", usuario.getId(),
                "username=" + usuario.getUsername() + "; se cerraron las demás sesiones abiertas");
        return emitir(usuario);
    }

    @Transactional
    public void logout(UsuarioPrincipal principal, TokenValidado token) {
        if (!tokenRevocadoRepository.existsById(token.jti())) {
            TokenRevocado revocado = new TokenRevocado();
            revocado.setJti(token.jti());
            revocado.setUsuarioId(principal.getId());
            revocado.setExpiraEn(token.expiraEn());
            tokenRevocadoRepository.save(revocado);
        }
        auditoria.registrar("LOGOUT", "USUARIO", principal.getId(), "username=" + principal.getUsername());
    }

    @Transactional
    public void cerrarSesiones(UsuarioPrincipal principal) {
        Usuario usuario = buscar(principal.getId());
        usuario.invalidarSesiones();
        auditoria.registrar("SESIONES_CERRADAS", "USUARIO", usuario.getId(),
                "Motivo: solicitud del propio usuario");
    }

    private boolean coincide(String clave, String hash) {
        if (!ReglasValidacion.cabeEnBcrypt(clave)) {
            passwordEncoder.matches(CLAVE_DE_RELLENO, hash);
            return false;
        }
        return passwordEncoder.matches(clave, hash);
    }

    private void registrarFalloDeCuenta(Usuario usuario, String cuenta, String ip) {
        BloqueoPorCuentaEIp.Fallo fallo = bloqueoPorCuenta.registrarFallo(cuenta, ip, usuario != null);
        if (usuario != null && fallo.alertaNueva()) {
            auditoria.registrarComo(usuario.getId(), usuario.getUsername(), ACCION_CUENTA_ATACADA,
                    "USUARIO", usuario.getId(), "Se alcanzaron " + bloqueoPorCuenta.umbralDeAlerta()
                            + " intentos fallidos en " + bloqueoPorCuenta.ventanaDeAlerta().toMinutes()
                            + " minutos desde una o varias conexiones; la cuenta no se bloqueó");
        }
        if (fallo.bloqueoNuevo()) {
            if (usuario != null) {
                auditoria.registrarComo(usuario.getId(), usuario.getUsername(), ACCION_CUENTA_BLOQUEADA,
                        "USUARIO", usuario.getId(), "Bloqueo de " + bloqueoPorCuenta.duracionDelBloqueo().toMinutes()
                                + " minutos de los intentos desde una conexión por intentos fallidos");
            }
            throw bloqueoPorCuenta.bloqueoRecienAplicado();
        }
    }

    private Usuario buscar(Long id) {
        return usuarioRepository.findById(id).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "Usuario no encontrado."));
    }

    private LoginResponse emitir(Usuario usuario) {
        String token = jwtService.generarToken(new UsuarioPrincipal(usuario));
        return new LoginResponse(token, "Bearer", jwtService.getExpirationSeconds(),
                UsuarioResumen.de(usuario));
    }
}
