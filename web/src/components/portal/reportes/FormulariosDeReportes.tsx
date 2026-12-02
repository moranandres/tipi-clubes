import { CampoSeleccion } from "@/components/ui/CampoSeleccion";
import { OPCIONES_DE_TIPO_DE_CERTIFICADO } from "@/lib/portal/filtros-certificados";
import {
  OPCIONES_DE_ESTADO_DE_CERTIFICADO,
  OPCIONES_DE_ESTADO_DE_INSCRIPCION,
  type AvisoDeReporte,
  type FiltrosCompartidos,
  type Reporte,
} from "@/lib/portal/filtros-reportes";
import { SelectorDeClub, type ClubesDelAlcance } from "./SelectorDeClub";
import { TarjetaDeReporte } from "./TarjetaDeReporte";

type Props = {
  filtros: FiltrosCompartidos;
  clubes: ClubesDelAlcance;
  aviso: AvisoDeReporte | null;
  reporteConAviso: Reporte | null;
};

function avisoPara(reporte: Reporte, { aviso, reporteConAviso }: Props): AvisoDeReporte | null {
  return reporteConAviso === reporte ? aviso : null;
}

function FormularioSeguimiento(props: Props) {
  return (
    <TarjetaDeReporte
      reporte="seguimiento"
      descripcion="Semáforo de cumplimiento de las sesiones programadas, por institución, club y mes. Con un club, el detalle de sus actividades."
      filtros={props.filtros}
      aviso={avisoPara("seguimiento", props)}
    >
      <SelectorDeClub clubes={props.clubes} />
    </TarjetaDeReporte>
  );
}

function FormularioAsistencia(props: Props) {
  return (
    <TarjetaDeReporte
      reporte="asistencia"
      descripcion="Asistencia consolidada por club en el rango elegido. Con un club, el resumen del club y la asistencia de cada estudiante."
      filtros={props.filtros}
      aviso={avisoPara("asistencia", props)}
    >
      <SelectorDeClub clubes={props.clubes} />
    </TarjetaDeReporte>
  );
}

function FormularioMatricula(props: Props) {
  const conSelectorDeClub = props.clubes.tipo === "lista" && props.clubes.opciones.length > 0;

  return (
    <TarjetaDeReporte
      reporte="matricula"
      descripcion="Inscripciones y cupos de cada club y curso del período. Con un club, su nómina de inscritos. No usa el rango de fechas."
      filtros={props.filtros}
      aviso={avisoPara("matricula", props)}
    >
      <SelectorDeClub clubes={props.clubes} />
      {conSelectorDeClub ? (
        <div data-solo-con-club="">
          <CampoSeleccion
            name="estado"
            etiqueta="Estado de la inscripción"
            opciones={OPCIONES_DE_ESTADO_DE_INSCRIPCION}
            textoSinEleccion="Todas"
            defaultValue=""
            ayuda="Solo se aplica a la nómina del club elegido."
          />
        </div>
      ) : null}
    </TarjetaDeReporte>
  );
}

function FormularioCertificados(props: Props) {
  return (
    <TarjetaDeReporte
      reporte="certificados"
      descripcion="Certificados emitidos en el rango, con totales por tipo, institución y club, y la lista con su código de verificación."
      filtros={props.filtros}
      aviso={avisoPara("certificados", props)}
    >
      <SelectorDeClub clubes={props.clubes} />
      <CampoSeleccion
        name="tipo"
        etiqueta="Tipo"
        opciones={OPCIONES_DE_TIPO_DE_CERTIFICADO}
        textoSinEleccion="Todos los tipos"
        defaultValue=""
      />
      <CampoSeleccion
        name="estado"
        etiqueta="Estado"
        opciones={OPCIONES_DE_ESTADO_DE_CERTIFICADO}
        textoSinEleccion="Vigentes y anulados"
        defaultValue=""
      />
    </TarjetaDeReporte>
  );
}

export function FormulariosDeReportes(props: Props) {
  return (
    <div className="grid gap-6 lg:grid-cols-2">
      <FormularioSeguimiento {...props} />
      <FormularioAsistencia {...props} />
      <FormularioMatricula {...props} />
      <FormularioCertificados {...props} />
    </div>
  );
}
