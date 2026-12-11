package ec.edu.ups.tipi.inscripciones;

import ec.edu.ups.tipi.clubes.ClubRepository;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.cursos.CursoRepository;
import ec.edu.ups.tipi.docentes.Docente;
import ec.edu.ups.tipi.docentes.DocenteRepository;
import ec.edu.ups.tipi.estudiantes.EstudianteRepository;
import ec.edu.ups.tipi.instituciones.InstitucionRepository;
import ec.edu.ups.tipi.periodos.PeriodoRepository;
import ec.edu.ups.tipi.security.AlcanceInstitucional;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.usuarios.Rol;
import ec.edu.ups.tipi.usuarios.Usuario;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ConteoInscripcionesServiceTest {

    private static final List<Long> CLUBES = List.of(7L, 9L, 11L);

    private InscripcionRepository inscripcionRepository;
    private DocenteRepository docenteRepository;
    private InscripcionService service;

    @BeforeEach
    void preparar() {
        inscripcionRepository = mock(InscripcionRepository.class);
        docenteRepository = mock(DocenteRepository.class);
        service = new InscripcionService(inscripcionRepository, mock(InscripcionCursoRepository.class),
                mock(EstudianteRepository.class), mock(ClubRepository.class), mock(CursoRepository.class),
                mock(InstitucionRepository.class), mock(PeriodoRepository.class), docenteRepository,
                new AlcanceInstitucional());
    }

    @Test
    void conUnaColeccionVaciaDevuelveUnMapaVacioSinConsultar() {
        assertThat(service.contarPorClubYEstado(List.of(), usuario("ADMIN", null))).isEmpty();
        assertThat(service.contarPorClubYEstado(List.of(), usuario("DOCENTE", 8L))).isEmpty();
        verifyNoInteractions(inscripcionRepository, docenteRepository);
    }

    @Test
    void cadaClubConInscripcionesTieneLosCuatroEstadosConCerosDondeNoHayFilas() {
        when(inscripcionRepository.contarPorClubYEstado(CLUBES, null, null)).thenReturn(List.of(
                new ConteoInscripciones(7L, EstadoInscripcion.ACTIVA, 9),
                new ConteoInscripciones(7L, EstadoInscripcion.RETIRADA, 2),
                new ConteoInscripciones(9L, EstadoInscripcion.FINALIZADA, 4)));

        Map<Long, Map<EstadoInscripcion, Long>> conteos = service.contarPorClubYEstado(CLUBES, usuario("ADMIN", null));

        assertThat(conteos).containsOnlyKeys(7L, 9L);
        assertThat(conteos.get(7L)).isEqualTo(Map.of(
                EstadoInscripcion.ACTIVA, 9L, EstadoInscripcion.RETIRADA, 2L,
                EstadoInscripcion.TRASLADADA, 0L, EstadoInscripcion.FINALIZADA, 0L));
        assertThat(conteos.get(9L)).containsOnlyKeys(EstadoInscripcion.values())
                .containsEntry(EstadoInscripcion.FINALIZADA, 4L)
                .containsEntry(EstadoInscripcion.ACTIVA, 0L);
    }

    @Test
    void losRolesGlobalesNoFiltranPorInstitucionNiDocente() {
        for (String rol : List.of("ADMIN", "COORDINADOR", "CONSULTA")) {
            service.contarPorClubYEstado(CLUBES, usuario(rol, 8L));
        }
        verify(inscripcionRepository, times(3)).contarPorClubYEstado(CLUBES, null, null);
        verifyNoInteractions(docenteRepository);
    }

    @Test
    void elResponsableSoloCuentaSuInstitucion() {
        service.contarPorClubYEstado(CLUBES, usuario("RESP_INSTITUCIONAL", 8L));

        verify(inscripcionRepository).contarPorClubYEstado(CLUBES, 8L, null);
    }

    @Test
    void elDocenteSoloCuentaLosClubesQueCoordina() {
        Docente docente = new Docente();
        docente.setId(5L);
        when(docenteRepository.findByUsuarioId(10L)).thenReturn(Optional.of(docente));

        service.contarPorClubYEstado(CLUBES, usuario("DOCENTE", 8L));

        verify(inscripcionRepository).contarPorClubYEstado(CLUBES, null, 5L);
    }

    @Test
    void sinDocenteVinculadoOSinInstitucionRespondeProhibidoSinConsultar() {
        when(docenteRepository.findByUsuarioId(10L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.contarPorClubYEstado(CLUBES, usuario("DOCENTE", 8L)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThatThrownBy(() -> service.contarPorClubYEstado(CLUBES, usuario("RESP_INSTITUCIONAL", null)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(inscripcionRepository, never()).contarPorClubYEstado(any(), any(), any());
    }

    private UsuarioPrincipal usuario(String rolCodigo, Long institucionId) {
        Rol rol = new Rol();
        rol.setCodigo(rolCodigo);
        Usuario usuario = new Usuario();
        usuario.setId(10L);
        usuario.setUsername("prueba");
        usuario.setRol(rol);
        usuario.setInstitucionId(institucionId);
        return new UsuarioPrincipal(usuario);
    }
}
