package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.avances.dto.ClubResultadosResponse;
import ec.edu.ups.tipi.avances.dto.ConteoAvances;
import ec.edu.ups.tipi.avances.dto.ConteoProyectos;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

record ResultadosDeInstitucion(String nombre, long clubes, ConteoProyectos proyectos, ConteoAvances avances) {

    static Map<Long, ResultadosDeInstitucion> agrupar(List<ClubResultadosResponse> clubes) {
        Map<Long, List<ClubResultadosResponse>> grupos = clubes.stream().collect(Collectors.groupingBy(
                ClubResultadosResponse::institucionId, LinkedHashMap::new, Collectors.toList()));
        Map<Long, ResultadosDeInstitucion> instituciones = new LinkedHashMap<>();
        grupos.forEach((id, suyos) -> instituciones.put(id, sumar(suyos)));
        return instituciones;
    }

    Porcentaje finalizacion() {
        return Porcentaje.de(proyectos.finalizados(), proyectos.validos());
    }

    private static ResultadosDeInstitucion sumar(List<ClubResultadosResponse> clubes) {
        long enDesarrollo = 0;
        long finalizados = 0;
        long prototipos = 0;
        long cancelados = 0;
        long deClub = 0;
        long deEstudiantes = 0;
        long deProyectos = 0;
        for (ClubResultadosResponse c : clubes) {
            enDesarrollo += c.proyectos().enDesarrollo();
            finalizados += c.proyectos().finalizados();
            prototipos += c.proyectos().prototiposFinalizados();
            cancelados += c.proyectos().cancelados();
            deClub += c.avances().deClub();
            deEstudiantes += c.avances().deEstudiantes();
            deProyectos += c.avances().deProyectos();
        }
        return new ResultadosDeInstitucion(clubes.get(0).institucionNombre(), clubes.size(),
                new ConteoProyectos(enDesarrollo, finalizados, prototipos, cancelados),
                new ConteoAvances(deClub, deEstudiantes, deProyectos));
    }
}
