package ec.edu.ups.tipi.respaldos;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EjecutorPgDumpTest {

    private static final String CONTRASENA = "Secreta#2026-prueba";

    @Test
    void leeServidorPuertoYBaseDeLaUrlJdbc() {
        assertThat(ConexionBase.desdeUrlJdbc("jdbc:postgresql://localhost:5432/tipi_clubes_test"))
                .isEqualTo(new ConexionBase("localhost", 5432, "tipi_clubes_test"));
        assertThat(ConexionBase.desdeUrlJdbc("jdbc:postgresql://db/tipi_clubes?sslmode=require&ApplicationName=x"))
                .isEqualTo(new ConexionBase("db", 5432, "tipi_clubes"));
        assertThat(ConexionBase.desdeUrlJdbc("jdbc:postgresql://[::1]:5433/base%20prueba"))
                .isEqualTo(new ConexionBase("::1", 5433, "base prueba"));
        assertThat(ConexionBase.desdeUrlJdbc("jdbc:postgresql://10.0.0.5:6543/tipi;loginTimeout=5"))
                .isEqualTo(new ConexionBase("10.0.0.5", 6543, "tipi"));
    }

    @Test
    void rechazaUrlsQueNoSirvenParaPgDump() {
        assertThatThrownBy(() -> ConexionBase.desdeUrlJdbc("jdbc:mysql://localhost/tipi"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ConexionBase.desdeUrlJdbc("jdbc:postgresql://a:5432,b:5432/tipi"))
                .hasMessageContaining("varios servidores");
        assertThatThrownBy(() -> ConexionBase.desdeUrlJdbc("jdbc:postgresql://localhost:5432/"))
                .hasMessageContaining("nombre de la base");
        assertThatThrownBy(() -> ConexionBase.desdeUrlJdbc("jdbc:postgresql://localhost:99999/tipi"))
                .hasMessageContaining("puerto");
        assertThatThrownBy(() -> ConexionBase.desdeUrlJdbc(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void armaLosArgumentosSinLaContrasena() {
        EjecutorPgDump ejecutor = new EjecutorPgDump("C:\\Program Files\\PostgreSQL\\16\\bin\\pg_dump.exe",
                "jdbc:postgresql://localhost:5432/tipi_clubes_test", "postgres", CONTRASENA, Duration.ofMinutes(1));

        List<String> argumentos = ejecutor.argumentos();

        assertThat(argumentos).containsExactly(
                "C:\\Program Files\\PostgreSQL\\16\\bin\\pg_dump.exe",
                "--format=custom",
                "--no-owner",
                "--no-privileges",
                "--no-password",
                "--host=localhost",
                "--port=5432",
                "--username=postgres",
                "--dbname=tipi_clubes_test");
        assertThat(argumentos).noneMatch(argumento -> argumento.contains(CONTRASENA));
        assertThat(String.join(" ", argumentos)).doesNotContain(CONTRASENA);
    }

    @Test
    void exigeElUsuarioDeLaBase() {
        EjecutorPgDump ejecutor = new EjecutorPgDump("pg_dump", "jdbc:postgresql://localhost/tipi", "",
                CONTRASENA, Duration.ofMinutes(1));

        assertThatThrownBy(ejecutor::argumentos).hasMessageContaining("SPRING_DATASOURCE_USERNAME");
    }

    @Test
    void reconoceLaVersionMayorDePgDump() {
        assertThat(EjecutorPgDump.versionMayor("pg_dump (PostgreSQL) 15.19")).isEqualTo(15);
        assertThat(EjecutorPgDump.versionMayor("pg_dump (PostgreSQL) 16.4 (Ubuntu 16.4-1.pgdg22.04+1)")).isEqualTo(16);
        assertThat(EjecutorPgDump.versionMayor("16.4")).isEqualTo(16);
    }

    @Test
    void exigeUnPgDumpIgualOMasNuevoQueElServidor() {
        assertThatThrownBy(() -> EjecutorPgDump.comprobarCompatibilidad(14, 16))
                .isInstanceOf(ErrorRespaldo.class)
                .hasMessageContaining("pg_dump 14 es anterior al servidor PostgreSQL 16");
        assertThatCode(() -> EjecutorPgDump.comprobarCompatibilidad(16, 16)).doesNotThrowAnyException();
        assertThatCode(() -> EjecutorPgDump.comprobarCompatibilidad(17, 16)).doesNotThrowAnyException();
    }

    @Test
    void unEjecutableInexistenteFallaConUnMensajeClaroYSinSecretos() {
        EjecutorPgDump ejecutor = new EjecutorPgDump("no-existe/pg_dump_inexistente.exe",
                "jdbc:postgresql://localhost:5432/tipi_clubes_test", "postgres", CONTRASENA, Duration.ofMinutes(1));

        assertThatThrownBy(() -> ejecutor.volcar(new ByteArrayOutputStream()))
                .isInstanceOf(ErrorRespaldo.class)
                .hasMessageContaining("RESPALDO_PG_DUMP")
                .hasMessageContaining("pg_dump_inexistente.exe")
                .hasMessageNotContaining("no-existe")
                .hasMessageNotContaining(CONTRASENA);
        assertThatThrownBy(ejecutor::version).isInstanceOf(ErrorRespaldo.class);
    }

    @Test
    void ocultaLaContrasenaEnLosMensajes() {
        EjecutorPgDump ejecutor = new EjecutorPgDump("pg_dump", "jdbc:postgresql://localhost/tipi", "postgres",
                CONTRASENA, Duration.ofMinutes(1));

        assertThat(ejecutor.ocultarSecretos("fallo con " + CONTRASENA + " al conectar"))
                .isEqualTo("fallo con **** al conectar");
    }
}
