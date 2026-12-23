package ec.edu.ups.tipi.usuarios;

import ec.edu.ups.tipi.usuarios.dto.RolResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class RolService {

    private final RolRepository repository;

    @Transactional(readOnly = true)
    public List<RolResponse> listar() {
        return repository.findAll(Sort.by("id")).stream()
                .map(r -> new RolResponse(r.getCodigo(), r.getNombre(), r.getDescripcion()))
                .toList();
    }
}
