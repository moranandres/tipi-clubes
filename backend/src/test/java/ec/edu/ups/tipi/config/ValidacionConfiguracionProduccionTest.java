package ec.edu.ups.tipi.config;

import ec.edu.ups.tipi.correo.ConfiguracionCorreo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.security.SecureRandom;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ValidacionConfiguracionProduccionTest {

    private static final String SECRETO_FUERTE = "q7Vt9pZr2LmX4wNc8KbY1sHd6FgJ3aQe5TuR0oPiWzMnBvCxElKjHgFdSaQwErTy";
    private static final String WEB = "https://clubes.tipi.ec";
    private static final String CLAVE_RESPALDO = claveAleatoria();
    private static final String RESPALDOS = "/var/lib/tipi/respaldos";
    private static final String ARCHIVOS = "/var/lib/tipi/archivos";
    private static final String CONTRASENA_SMTP = "Contrasena-SMTP-de-prueba-2026";
    private static final ValidacionConfiguracionProduccion.Correo CORREO = new ValidacionConfiguracionProduccion.Correo(
            "smtp.uni.edu.ec", "TIPI 3.0 <no-responder@uni.edu.ec>", true, "tipi@uni.edu.ec", CONTRASENA_SMTP,
            false, true);

    @Test
    void aceptaUnaConfiguracionCompleta() {
        assertThat(ValidacionConfiguracionProduccion.problemas(SECRETO_FUERTE, WEB, WEB)).isEmpty();
        assertThat(ValidacionConfiguracionProduccion.problemasDeRespaldos(true, CLAVE_RESPALDO, RESPALDOS, ARCHIVOS))
                .isEmpty();
    }

    @Test
    void rechazaElSecretoDeDesarrollo() {
        assertThat(ValidacionConfiguracionProduccion.problemas(
                "clave-solo-para-desarrollo-tipi-3-0-cambiala-en-produccion-xxxxxxxxxxxxxxxx", WEB, WEB))
                .anyMatch(problema -> problema.contains("ejemplo"));
    }

    @Test
    void rechazaUnSecretoCorto() {
        assertThat(ValidacionConfiguracionProduccion.problemas("corto", WEB, WEB))
                .contains("JWT_SECRET debe tener al menos 64 bytes aleatorios (64 caracteres ASCII, por ejemplo la "
                        + "salida de openssl rand -base64 48).");
    }

    @Test
    void mideElSecretoEnBytesYNoEnCaracteres() {
        String sesentaYDosLetrasYUnaEnie = "q7Vt9pZr2LmX4wNc8KbY1sHd6FgJ3aQe5TuR0oPiWzMnBvCxElKjHgFdSaQwEr" + "ñ";
        assertThat(sesentaYDosLetrasYUnaEnie).hasSize(63);
        assertThat(ValidacionConfiguracionProduccion.problemas(sesentaYDosLetrasYUnaEnie, WEB, WEB)).isEmpty();
        assertThat(ValidacionConfiguracionProduccion.problemas(SECRETO_FUERTE.substring(1), WEB, WEB))
                .anyMatch(problema -> problema.contains("64 bytes"));
    }

    @Test
    void exigeLaUrlPublicaYLosOrigenes() {
        assertThat(ValidacionConfiguracionProduccion.problemas(SECRETO_FUERTE, "", ""))
                .hasSize(2);
        assertThat(ValidacionConfiguracionProduccion.problemas(SECRETO_FUERTE, WEB, "*"))
                .anyMatch(problema -> problema.contains("sin comodines"));
    }

    @Test
    void exigeLaClaveDeRespaldoSiLosRespaldosEstanHabilitados() {
        assertThat(ValidacionConfiguracionProduccion.problemasDeRespaldos(true, "", RESPALDOS, ARCHIVOS))
                .containsExactly("RESPALDO_CLAVE no está definida.");
        assertThat(ValidacionConfiguracionProduccion.problemasDeRespaldos(true, null, RESPALDOS, ARCHIVOS))
                .hasSize(1);
        assertThat(ValidacionConfiguracionProduccion.problemasDeRespaldos(false, "", RESPALDOS, ARCHIVOS))
                .isEmpty();
    }

    @Test
    void rechazaUnaClaveDeRespaldoDeLargoIncorrecto() {
        byte[] corta = new byte[16];
        new SecureRandom().nextBytes(corta);
        assertThat(ValidacionConfiguracionProduccion.problemasDeRespaldos(true,
                Base64.getEncoder().encodeToString(corta), RESPALDOS, ARCHIVOS))
                .anyMatch(problema -> problema.contains("exactamente 32 bytes"));
        assertThat(ValidacionConfiguracionProduccion.problemasDeRespaldos(true, "no es base64 ***", RESPALDOS, ARCHIVOS))
                .anyMatch(problema -> problema.contains("Base64"));
    }

    @Test
    void rechazaUnaClaveDeRespaldoDeEjemplo() {
        String texto = Base64.getEncoder().encodeToString("clave-de-ejemplo-de-32-bytes-ok!".getBytes());
        String repetida = Base64.getEncoder().encodeToString(new byte[32]);
        assertThat(ValidacionConfiguracionProduccion.problemasDeRespaldos(true, texto, RESPALDOS, ARCHIVOS))
                .anyMatch(problema -> problema.contains("clave de ejemplo"));
        assertThat(ValidacionConfiguracionProduccion.problemasDeRespaldos(true, repetida, RESPALDOS, ARCHIVOS))
                .anyMatch(problema -> problema.contains("clave de ejemplo"));
    }

    @Test
    void rechazaElDirectorioDeRespaldosDentroDeLosArchivos() {
        assertThat(ValidacionConfiguracionProduccion.problemasDeRespaldos(true, CLAVE_RESPALDO,
                ARCHIVOS + "/respaldos", ARCHIVOS))
                .anyMatch(problema -> problema.contains("RESPALDO_DIR y APP_STORAGE_DIR"));
        assertThat(ValidacionConfiguracionProduccion.problemasDeRespaldos(false, "", ARCHIVOS, ARCHIVOS))
                .anyMatch(problema -> problema.contains("RESPALDO_DIR y APP_STORAGE_DIR"));
        assertThat(ValidacionConfiguracionProduccion.problemasDeRespaldos(true, CLAVE_RESPALDO,
                "/var/lib/tipi", ARCHIVOS))
                .anyMatch(problema -> problema.contains("RESPALDO_DIR y APP_STORAGE_DIR"));
    }

    @Test
    void detieneElArranqueSiFaltaAlgo() {
        ValidacionConfiguracionProduccion validacion =
                new ValidacionConfiguracionProduccion(SECRETO_FUERTE, "", WEB, true, CLAVE_RESPALDO, RESPALDOS, ARCHIVOS,
                        CORREO);
        assertThatThrownBy(validacion::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("FRONTEND_BASE_URL");
    }

    @Test
    void detieneElArranqueSinClaveDeRespaldoYNuncaLaMuestra() {
        String clave = Base64.getEncoder().encodeToString(new byte[20]);
        ValidacionConfiguracionProduccion validacion =
                new ValidacionConfiguracionProduccion(SECRETO_FUERTE, WEB, WEB, true, clave, RESPALDOS, ARCHIVOS,
                        CORREO);
        assertThatThrownBy(validacion::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RESPALDO_CLAVE")
                .hasMessageNotContaining(clave);
    }

    @Test
    void aceptaUnCorreoRealConStarttlsOTlsDirecto() {
        assertThat(ValidacionConfiguracionProduccion.problemasDeCorreo(CORREO)).isEmpty();
        assertThat(ValidacionConfiguracionProduccion.problemasDeCorreo(new ValidacionConfiguracionProduccion.Correo(
                "smtp.uni.edu.ec", "avisos@uni.edu.ec", true, "tipi", CONTRASENA_SMTP, true, false))).isEmpty();
        ValidacionConfiguracionProduccion validacion = new ValidacionConfiguracionProduccion(SECRETO_FUERTE, WEB, WEB,
                true, CLAVE_RESPALDO, RESPALDOS, ARCHIVOS, CORREO);
        assertThatCode(validacion::afterPropertiesSet).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"localhost", "127.0.0.1", "mailpit", "MailPit", " ", ""})
    void rechazaUnServidorSmtpDeDesarrollo(String servidor) {
        assertThat(ValidacionConfiguracionProduccion.problemasDeCorreo(correo(servidor, "avisos@uni.edu.ec", true,
                "tipi", CONTRASENA_SMTP, false, true)))
                .containsExactly("MAIL_HOST debe ser el servidor SMTP real (no localhost, 127.0.0.1 ni mailpit).");
    }

    @ParameterizedTest
    @ValueSource(strings = {"TIPI 3.0 <no-responder@tipi.local>", "no-responder@ejemplo.ec", "avisos@example.com",
            "avisos@correo.example.com"})
    void rechazaUnRemitenteDeEjemplo(String remitente) {
        assertThat(ValidacionConfiguracionProduccion.problemasDeCorreo(correo("smtp.uni.edu.ec", remitente, true,
                "tipi", CONTRASENA_SMTP, false, true)))
                .singleElement().asString().contains("MAIL_FROM usa un dominio de ejemplo");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "no-es-correo", "TIPI <sin-dominio>", "a@b"})
    void rechazaUnRemitenteVacioOInvalido(String remitente) {
        assertThat(ValidacionConfiguracionProduccion.problemasDeCorreo(correo("smtp.uni.edu.ec", remitente, true,
                "tipi", CONTRASENA_SMTP, false, true)))
                .singleElement().asString().startsWith("MAIL_FROM");
    }

    @Test
    void rechazaLaAutenticacionSinUsuarioOContrasena() {
        assertThat(ValidacionConfiguracionProduccion.problemasDeCorreo(correo("smtp.uni.edu.ec", "avisos@uni.edu.ec",
                true, "tipi", "", false, true)))
                .containsExactly("MAIL_SMTP_AUTH=true exige MAIL_USERNAME y MAIL_PASSWORD.");
        assertThat(ValidacionConfiguracionProduccion.problemasDeCorreo(correo("smtp.uni.edu.ec", "avisos@uni.edu.ec",
                true, null, CONTRASENA_SMTP, false, true)))
                .containsExactly("MAIL_SMTP_AUTH=true exige MAIL_USERNAME y MAIL_PASSWORD.");
        assertThat(ValidacionConfiguracionProduccion.problemasDeCorreo(correo("smtp.uni.edu.ec", "avisos@uni.edu.ec",
                false, "", "", false, true))).isEmpty();
    }

    @Test
    void rechazaSslYStarttlsALaVez() {
        assertThat(ValidacionConfiguracionProduccion.problemasDeCorreo(correo("smtp.uni.edu.ec", "avisos@uni.edu.ec",
                true, "tipi", CONTRASENA_SMTP, true, true)))
                .containsExactly(ConfiguracionCorreo.MENSAJE_SSL_Y_STARTTLS);
    }

    @Test
    void rechazaElCorreoSinCifrado() {
        assertThat(ValidacionConfiguracionProduccion.problemasDeCorreo(correo("smtp.uni.edu.ec", "avisos@uni.edu.ec",
                true, "tipi", CONTRASENA_SMTP, false, false)))
                .singleElement().asString().startsWith("Producción exige correo cifrado");
    }

    @Test
    void detieneElArranqueConUnCorreoDeEjemploYNuncaMuestraLaContrasena() {
        ValidacionConfiguracionProduccion validacion = new ValidacionConfiguracionProduccion(SECRETO_FUERTE, WEB, WEB,
                true, CLAVE_RESPALDO, RESPALDOS, ARCHIVOS, correo("localhost", "TIPI 3.0 <no-responder@tipi.local>",
                true, "tipi", CONTRASENA_SMTP, false, false));
        assertThatThrownBy(validacion::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("MAIL_HOST")
                .hasMessageContaining("MAIL_FROM")
                .hasMessageContaining("cifrado")
                .hasMessageNotContaining(CONTRASENA_SMTP);
        assertThat(CORREO.toString()).doesNotContain(CONTRASENA_SMTP);
    }

    @Test
    void aceptaClavesPropiasOVaciasParaElAdministradorYLaBase() {
        assertThat(ValidacionConfiguracionProduccion.problemasDeClavesDelRepositorio(
                new ValidacionConfiguracionProduccion.ClavesDelRepositorio("Clave#Propia-2027", "Base-Propia-9x"))).isEmpty();
        assertThat(ValidacionConfiguracionProduccion.problemasDeClavesDelRepositorio(
                new ValidacionConfiguracionProduccion.ClavesDelRepositorio("", "Base-Propia-9x"))).isEmpty();
    }

    @Test
    void rechazaLaClaveInicialDeDesarrolloDelAdministrador() {
        assertThat(ValidacionConfiguracionProduccion.problemasDeClavesDelRepositorio(
                new ValidacionConfiguracionProduccion.ClavesDelRepositorio(" Cambiar#2026 ", "Base-Propia-9x")))
                .singleElement().asString()
                .startsWith("ADMIN_INITIAL_PASSWORD usa la clave inicial de desarrollo")
                .doesNotContain("Cambiar#2026");
    }

    @Test
    void rechazaUnaClaveInicialDelAdministradorQueNoCumpleLaReglaSinMostrarla() {
        for (String debil : new String[]{"corta1A", "sinmayusculas2027", "Aa1" + "x".repeat(62), "Aa1" + "ñ".repeat(40)}) {
            assertThat(ValidacionConfiguracionProduccion.problemasDeClavesDelRepositorio(
                    new ValidacionConfiguracionProduccion.ClavesDelRepositorio(debil, "Base-Propia-9x")))
                    .singleElement().asString()
                    .startsWith("ADMIN_INITIAL_PASSWORD no cumple la regla de contraseñas")
                    .doesNotContain(debil);
        }
        assertThat(ValidacionConfiguracionProduccion.problemasDeClavesDelRepositorio(
                new ValidacionConfiguracionProduccion.ClavesDelRepositorio("Aa1" + "ñ".repeat(40), "Base-Propia-9x")))
                .singleElement().asString().contains("demasiado larga");
        assertThat(ValidacionConfiguracionProduccion.problemasDeClavesDelRepositorio(
                new ValidacionConfiguracionProduccion.ClavesDelRepositorio("Aa1" + "x".repeat(61), "Base-Propia-9x")))
                .isEmpty();
    }

    @Test
    void detieneElArranqueSiLaUrlPublicaNoUsaHttps() {
        assertThat(ValidacionConfiguracionProduccion.problemas(SECRETO_FUERTE, "http://clubes.tipi.ec", WEB))
                .containsExactly("FRONTEND_BASE_URL debe usar https:// en producción: arma los enlaces de "
                        + "recuperación y los códigos QR de los certificados.");
        ValidacionConfiguracionProduccion validacion = new ValidacionConfiguracionProduccion(SECRETO_FUERTE,
                "http://clubes.tipi.ec", WEB, true, CLAVE_RESPALDO, RESPALDOS, ARCHIVOS, CORREO);
        assertThatThrownBy(validacion::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("FRONTEND_BASE_URL debe usar https://");
    }

    @Test
    void rechazaLaContrasenaDeDesarrolloDeLaBase() {
        assertThat(ValidacionConfiguracionProduccion.problemasDeClavesDelRepositorio(
                new ValidacionConfiguracionProduccion.ClavesDelRepositorio("", "Salesiana")))
                .singleElement().asString()
                .startsWith("La contraseña de la base de datos")
                .doesNotContain("Salesiana");
    }

    @Test
    void detieneElArranqueConLasClavesDelRepositorioYNuncaLasMuestra() {
        ValidacionConfiguracionProduccion validacion = new ValidacionConfiguracionProduccion(SECRETO_FUERTE, WEB, WEB,
                true, CLAVE_RESPALDO, RESPALDOS, ARCHIVOS, CORREO,
                new ValidacionConfiguracionProduccion.ClavesDelRepositorio("Cambiar#2026", "Salesiana"));
        assertThatThrownBy(validacion::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ADMIN_INITIAL_PASSWORD")
                .hasMessageContaining("POSTGRES_PASSWORD")
                .hasMessageNotContaining("Cambiar#2026")
                .hasMessageNotContaining("Salesiana");
        assertThat(new ValidacionConfiguracionProduccion.ClavesDelRepositorio("Cambiar#2026", "Salesiana").toString())
                .doesNotContain("Cambiar#2026").doesNotContain("Salesiana");
    }

    private static ValidacionConfiguracionProduccion.Correo correo(String servidor, String remitente,
                                                                    boolean autenticacion, String usuario,
                                                                    String contrasena, boolean ssl, boolean starttls) {
        return new ValidacionConfiguracionProduccion.Correo(servidor, remitente, autenticacion, usuario, contrasena,
                ssl, starttls);
    }

    private static String claveAleatoria() {
        byte[] clave = new byte[32];
        new SecureRandom().nextBytes(clave);
        return Base64.getEncoder().encodeToString(clave);
    }
}
