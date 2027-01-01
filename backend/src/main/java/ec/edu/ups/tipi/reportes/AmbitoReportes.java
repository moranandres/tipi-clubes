package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.clubes.ClubService;
import ec.edu.ups.tipi.clubes.EstadoClub;
import ec.edu.ups.tipi.clubes.dto.ClubResponse;
import ec.edu.ups.tipi.common.ApiException;
import ec.edu.ups.tipi.periodos.PeriodoAcademico;
import ec.edu.ups.tipi.periodos.PeriodoRepository;
import ec.edu.ups.tipi.reportes.ApoyoReportes.InstitucionReporte;
import ec.edu.ups.tipi.security.AlcanceInstitucional;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.text.Collator;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

import static ec.edu.ups.tipi.reportes.ApoyoReportes.SELLO;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.collator;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.slug;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.texto;
import static ec.edu.ups.tipi.reportes.ApoyoReportes.todas;

@Component
@RequiredArgsConstructor
public class AmbitoReportes {

    public static final String TODOS_LOS_CLUBES = "Todos los clubes";

    static final int TAMANO_PAGINA = 100;

    private final ClubService clubService;
    private final PeriodoRepository periodoRepository;
    private final AlcanceInstitucional alcance;
    private final ApoyoReportes apoyo;

    public record Ambito(Integer periodoId, String periodoNombre, InstitucionReporte institucion, ClubResponse club,
                         List<ClubResponse> clubes) {

        List<ClubResponse> clubesIniciados() {
            return clubes.stream().filter(c -> c.estado() != EstadoClub.PLANIFICADO).toList();
        }

        boolean porInstitucion() {
            return !institucion.soloDocente()
                    && clubes.stream().map(ClubResponse::institucionId).distinct().count() > 1;
        }

        Long clubId() {
            return club == null ? null : club.id();
        }

        String etiquetaClub() {
            return club == null ? TODOS_LOS_CLUBES : texto(club.nombre());
        }

        String nombreArchivo(String prefijo, LocalDateTime ahora, FormatoReporte formato) {
            return prefijo + "_" + slug(periodoNombre) + "_" + institucion.sufijoArchivo()
                    + (club == null ? "" : "_club-" + club.id())
                    + "_" + ahora.format(SELLO) + "." + formato.extension();
        }

        String filtrosAuditoria() {
            return "periodoId=" + periodoId + ", institucionId=" + institucion.filtroAuditoria()
                    + ", clubId=" + (club == null ? "todos" : club.id());
        }
    }

    public Ambito resolver(Integer periodoId, Long institucionId, Long clubId, UsuarioPrincipal usuario) {
        if (institucionId != null) {
            alcance.verificar(usuario, institucionId);
        }
        if (clubId != null) {
            ClubResponse club = clubService.obtener(clubId, usuario);
            if (periodoId != null && !periodoId.equals(club.periodoId())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "El club no pertenece al período indicado.");
            }
            if (institucionId != null && !institucionId.equals(club.institucionId())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "El club no pertenece a la institución indicada.");
            }
            return new Ambito(club.periodoId(), club.periodoNombre(), apoyo.institucion(club.institucionId(), usuario),
                    club, List.of(club));
        }
        PeriodoAcademico periodo = periodo(periodoId);
        List<ClubResponse> clubes = ordenar(todas(pagina -> clubService.listar(null, institucionId, periodo.getId(),
                null, pagina, TAMANO_PAGINA, usuario)));
        return new Ambito(periodo.getId(), periodo.getNombre(), apoyo.institucion(institucionId, usuario), null,
                clubes);
    }

    private static List<ClubResponse> ordenar(List<ClubResponse> clubes) {
        Collator collator = collator();
        return clubes.stream()
                .sorted(Comparator.comparing((ClubResponse c) -> texto(c.institucionNombre()), collator)
                        .thenComparing(c -> texto(c.nombre()), collator)
                        .thenComparing(ClubResponse::id))
                .toList();
    }

    private PeriodoAcademico periodo(Integer periodoId) {
        if (periodoId != null) {
            return periodoRepository.findById(periodoId).orElseThrow(() ->
                    new ApiException(HttpStatus.BAD_REQUEST, "El período académico indicado no existe."));
        }
        return periodoRepository.findByActivoTrue().orElseThrow(() ->
                new ApiException(HttpStatus.BAD_REQUEST,
                        "No hay un período académico activo; indique el período en «periodoId»."));
    }
}
