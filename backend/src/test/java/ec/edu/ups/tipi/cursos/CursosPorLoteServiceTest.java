package ec.edu.ups.tipi.cursos;

import ec.edu.ups.tipi.actividades.CierreActividadesService;
import ec.edu.ups.tipi.auditoria.AuditoriaService;
import ec.edu.ups.tipi.clubes.ClubRepository;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.cursos.dto.CursoResponse;
import ec.edu.ups.tipi.docentes.DocenteRepository;
import ec.edu.ups.tipi.instituciones.InstitucionRepository;
import ec.edu.ups.tipi.security.AlcanceInstitucional;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.usuarios.Rol;
import ec.edu.ups.tipi.usuarios.Usuario;
import ec.edu.ups.tipi.usuarios.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CursosPorLoteServiceTest {

    private static final List<Long> CLUBES = List.of(7L, 9L);

    private CursoRepository cursoRepository;
    private HorarioRepository horarioRepository;
    private DocenteRepository docenteRepository;
    private CursoService service;

    @BeforeEach
    void preparar() {
        cursoRepository = mock(CursoRepository.class);
        horarioRepository = mock(HorarioRepository.class);
        docenteRepository = mock(DocenteRepository.class);
        service = new CursoService(cursoRepository, horarioRepository, mock(ClubRepository.class),
                mock(InstitucionRepository.class), docenteRepository, mock(CierreActividadesService.class),
                new AlcanceInstitucional(), mock(AuditoriaService.class),
                mock(CursoCambioEstadoRepository.class), mock(UsuarioRepository.class));
    }

    @Test
    void conUnaColeccionVaciaDevuelveUnaListaVaciaSinConsultar() {
        assertThat(service.listarDeClubes(List.of(), usuario("ADMIN", null))).isEmpty();
        assertThat(service.listarDeClubes(List.of(), usuario("DOCENTE", 8L))).isEmpty();
        verifyNoInteractions(cursoRepository, horarioRepository, docenteRepository);
    }

    @Test
    @SuppressWarnings("unchecked")
    void haceUnaSolaConsultaSinPaginarYArmaTodosLosCursosDeUnaVez() {
        when(cursoRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(
                curso(40L, 7L, "Arduino I", "https://reunion.tipi.test/a"),
                curso(41L, 9L, "Scratch", null)));

        List<CursoResponse> cursos = service.listarDeClubes(CLUBES, usuario("ADMIN", null));

        assertThat(cursos).extracting(CursoResponse::id).containsExactly(40L, 41L);
        assertThat(cursos.get(0).enlaceVirtual()).isEqualTo("https://reunion.tipi.test/a");
        verify(cursoRepository, times(1)).findAll(any(Specification.class), any(Sort.class));
        verify(cursoRepository, never()).findAll(any(Specification.class), any(Pageable.class));
        verify(horarioRepository, times(1)).findByCursoIdInOrderByDiaSemanaAscHoraInicioAsc(List.of(40L, 41L));
        verify(cursoRepository, times(1)).contarInscritosActivos(anyCollection());
    }

    @Test
    @SuppressWarnings("unchecked")
    void losRolesDeDatosMinimosNoRecibenElEnlaceVirtual() {
        when(cursoRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(
                curso(40L, 7L, "Arduino I", "https://reunion.tipi.test/a")));

        List<CursoResponse> cursos = service.listarDeClubes(CLUBES, usuario("COORDINADOR", null));

        assertThat(cursos).singleElement().satisfies(c -> {
            assertThat(c.enlaceVirtual()).isNull();
            assertThat(c.tieneEnlaceVirtual()).isTrue();
        });
    }

    @Test
    @SuppressWarnings("unchecked")
    void sinDocenteVinculadoRespondeProhibidoSinConsultarCursos() {
        when(docenteRepository.findByUsuarioId(10L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.listarDeClubes(CLUBES, usuario("DOCENTE", 8L)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(cursoRepository, never()).findAll(any(Specification.class), any(Sort.class));
    }

    private static Curso curso(Long id, Long clubId, String nombre, String enlace) {
        Curso curso = new Curso();
        curso.setId(id);
        curso.setClubId(clubId);
        curso.setInstitucionId(8L);
        curso.setNombre(nombre);
        curso.setNivel(NivelCurso.PRINCIPIANTE);
        curso.setModalidad(ModalidadCurso.HIBRIDO);
        curso.setEnlaceVirtual(enlace);
        curso.setFechaInicio(LocalDate.of(2026, 9, 1));
        curso.setFechaFin(LocalDate.of(2026, 12, 15));
        curso.setCupoMaximo(10);
        curso.setEstado(EstadoCurso.EN_CURSO);
        return curso;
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
