package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.clubes.ClubService;
import ec.edu.ups.tipi.clubes.EstadoClub;
import ec.edu.ups.tipi.clubes.dto.ClubResponse;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.common.PaginaResponse;
import ec.edu.ups.tipi.instituciones.InstitucionRepository;
import ec.edu.ups.tipi.periodos.PeriodoAcademico;
import ec.edu.ups.tipi.periodos.PeriodoRepository;
import ec.edu.ups.tipi.reportes.AmbitoReportes.Ambito;
import ec.edu.ups.tipi.security.AlcanceInstitucional;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AmbitoReportesTest {

    private ClubService clubService;
    private PeriodoRepository periodoRepository;
    private AlcanceInstitucional alcance;
    private UsuarioPrincipal usuario;
    private AmbitoReportes ambitos;

    @BeforeEach
    void preparar() {
        clubService = mock(ClubService.class);
        periodoRepository = mock(PeriodoRepository.class);
        alcance = mock(AlcanceInstitucional.class);
        usuario = mock(UsuarioPrincipal.class);
        ambitos = new AmbitoReportes(clubService, periodoRepository, alcance,
                new ApoyoReportes(mock(InstitucionRepository.class), alcance, mock(GeneradorPdfReporte.class),
                        mock(GeneradorXlsxReporte.class)));
    }

    @Test
    void sinPeriodoActivoPideElPeriodo() {
        when(periodoRepository.findByActivoTrue()).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ambitos.resolver(null, null, null, usuario))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST))
                .hasMessage("No hay un período académico activo; indique el período en «periodoId».");
        verifyNoInteractions(clubService);
    }

    @Test
    void unPeriodoInexistenteSeRechaza() {
        when(periodoRepository.findById(99)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ambitos.resolver(99, null, null, usuario)).isInstanceOf(ApiException.class)
                .hasMessage("El período académico indicado no existe.");
    }

    @Test
    void laInstitucionAjenaSeRechazaAntesDeConsultar() {
        doThrow(new ApiException(HttpStatus.FORBIDDEN, "No tiene permisos sobre esta institución."))
                .when(alcance).verificar(usuario, 2L);

        assertThatThrownBy(() -> ambitos.resolver(null, 2L, null, usuario))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
        verifyNoInteractions(clubService, periodoRepository);
    }

    @Test
    void elClubFijaElPeriodoYNoSeMezclaConOtroPeriodoNiOtraInstitucion() {
        ClubResponse club = club(5L, 8L, "Eloy Alfaro", "Robótica", EstadoClub.ACTIVO);
        when(clubService.obtener(5L, usuario)).thenReturn(club);

        Ambito ambito = ambitos.resolver(null, null, 5L, usuario);
        assertThat(ambito.periodoId()).isEqualTo(3);
        assertThat(ambito.clubes()).containsExactly(club);
        assertThat(ambito.etiquetaClub()).isEqualTo("Robótica");
        assertThat(ambito.porInstitucion()).isFalse();

        assertThatThrownBy(() -> ambitos.resolver(4, null, 5L, usuario)).isInstanceOf(ApiException.class)
                .hasMessage("El club no pertenece al período indicado.");
        assertThatThrownBy(() -> ambitos.resolver(3, 9L, 5L, usuario)).isInstanceOf(ApiException.class)
                .hasMessage("El club no pertenece a la institución indicada.");
    }

    @Test
    void recorreTodasLasPaginasYOrdenaPorInstitucionYClub() {
        PeriodoAcademico periodo = new PeriodoAcademico();
        periodo.setId(3);
        periodo.setNombre("2026-2027");
        when(periodoRepository.findByActivoTrue()).thenReturn(Optional.of(periodo));
        when(alcance.esGlobal(usuario)).thenReturn(true);
        ClubResponse zeta = club(1L, 8L, "Zaruma", "Robots", EstadoClub.ACTIVO);
        ClubResponse alba = club(2L, 9L, "Álamos", "Zorros", EstadoClub.PLANIFICADO);
        ClubResponse beta = club(3L, 9L, "Álamos", "Ábacos", EstadoClub.CERRADO);
        when(clubService.listar(isNull(), isNull(), eq(3), isNull(), anyInt(), eq(100), any()))
                .thenAnswer(i -> new PaginaResponse<>(i.getArgument(4, Integer.class) == 0 ? List.of(zeta, alba)
                        : List.of(beta), i.getArgument(4, Integer.class), 100, 3L, 2));

        Ambito ambito = ambitos.resolver(null, null, null, usuario);

        assertThat(ambito.clubes()).containsExactly(beta, alba, zeta);
        assertThat(ambito.clubesIniciados()).containsExactly(beta, zeta);
        assertThat(ambito.porInstitucion()).isTrue();
        assertThat(ambito.filtrosAuditoria()).isEqualTo("periodoId=3, institucionId=todas, clubId=todos");
    }

    private static ClubResponse club(Long id, Long institucionId, String institucion, String nombre,
                                     EstadoClub estado) {
        ClubResponse club = mock(ClubResponse.class);
        when(club.id()).thenReturn(id);
        when(club.periodoId()).thenReturn(3);
        when(club.periodoNombre()).thenReturn("2026-2027");
        when(club.institucionId()).thenReturn(institucionId);
        when(club.institucionNombre()).thenReturn(institucion);
        when(club.nombre()).thenReturn(nombre);
        when(club.estado()).thenReturn(estado);
        return club;
    }
}
