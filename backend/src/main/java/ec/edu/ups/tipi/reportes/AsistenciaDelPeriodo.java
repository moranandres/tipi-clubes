package ec.edu.ups.tipi.reportes;

import ec.edu.ups.tipi.asistencias.AsistenciaService;
import ec.edu.ups.tipi.asistencias.dto.ResumenAsistenciaResponse;
import ec.edu.ups.tipi.security.UsuarioPrincipal;
import ec.edu.ups.tipi.seguimiento.dto.ClubSeguimientoResponse;
import ec.edu.ups.tipi.seguimiento.dto.ResumenSeguimientoResponse;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

record AsistenciaDelPeriodo(List<ClubAsistencia> clubes) {

    static AsistenciaDelPeriodo calcular(ResumenSeguimientoResponse r, AsistenciaService asistencia,
                                         UsuarioPrincipal usuario) {
        return new AsistenciaDelPeriodo(r.clubes().stream()
                .map(c -> new ClubAsistencia(c,
                        asistencia.resumen(c.clubId(), null, r.desde(), r.hasta(), usuario)))
                .toList());
    }

    Acumulado total() {
        Acumulado total = new Acumulado();
        clubes.forEach(c -> total.agregar(c.asistencia()));
        return total;
    }

    Map<Long, Acumulado> porInstitucion() {
        Map<Long, Acumulado> instituciones = new LinkedHashMap<>();
        clubes.forEach(c -> instituciones.computeIfAbsent(c.club().institucionId(), k -> new Acumulado())
                .agregar(c.asistencia()));
        return instituciones;
    }

    record ClubAsistencia(ClubSeguimientoResponse club, ResumenAsistenciaResponse asistencia) {
    }

    static final class Acumulado {

        private long clubes;
        private long sesiones;
        private long esperados;
        private long tomados;
        private long pendientes;
        private long presentes;
        private long atrasados;
        private long ausentes;
        private long justificados;

        private void agregar(ResumenAsistenciaResponse a) {
            clubes++;
            sesiones += a.sesionesEjecutadas();
            esperados += a.registrosEsperados();
            tomados += a.registrosTomados();
            pendientes += a.registrosPendientes();
            presentes += a.conteo().presentes();
            atrasados += a.conteo().atrasados();
            ausentes += a.conteo().ausentes();
            justificados += a.conteo().justificados();
        }

        long clubes() {
            return clubes;
        }

        long sesiones() {
            return sesiones;
        }

        long esperados() {
            return esperados;
        }

        long tomados() {
            return tomados;
        }

        long pendientes() {
            return pendientes;
        }

        long presentes() {
            return presentes;
        }

        long atrasados() {
            return atrasados;
        }

        long ausentes() {
            return ausentes;
        }

        long justificados() {
            return justificados;
        }

        Porcentaje completitud() {
            return Porcentaje.de(tomados, esperados);
        }

        Porcentaje asistencia() {
            return Porcentaje.de(presentes + atrasados, presentes + atrasados + ausentes);
        }
    }
}
