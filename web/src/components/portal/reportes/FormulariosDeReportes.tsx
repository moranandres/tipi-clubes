import type { ReactNode } from "react";
import { CampoSeleccion } from "@/components/ui/CampoSeleccion";
import { OPCIONES_DE_TIPO_DE_CERTIFICADO } from "@/lib/portal/filtros-certificados";
import { NOMBRES_DE_ESTADO_DE_EVIDENCIA } from "@/lib/portal/filtros-evidencias";
import {
  ADHESION_POR_DEFECTO,
  OPCIONES_DE_ADHESION_EN_PLURAL,
  OPCIONES_DE_ESTADO_DE_CERTIFICADO,
  OPCIONES_DE_ESTADO_DE_CLUB,
  OPCIONES_DE_ESTADO_DE_INSCRIPCION,
  OPCIONES_DE_EVIDENCIA_RETIRADA,
  OPCIONES_DE_TIPO_DE_EVIDENCIA,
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

function FormularioConsolidado(props: Props) {
  return (
    <TarjetaDeReporte
      reporte="consolidado"
      descripcion="Indicadores de cobertura, participación, ejecución y resultados del período, con la forma en que se calcula cada uno. Si abarca varias instituciones, también los separa por institución. No usa el rango de fechas."
      filtros={props.filtros}
      aviso={avisoPara("consolidado", props)}
    />
  );
}

function FormularioInstituciones(props: Props) {
  return (
    <TarjetaDeReporte
      reporte="instituciones"
      descripcion="Código AMIE, ubicación, responsable, fecha y estado de adhesión de cada institución. No usa el período ni el rango de fechas."
      filtros={props.filtros}
      aviso={avisoPara("instituciones", props)}
    >
      <CampoSeleccion
        name="estado"
        etiqueta="Estado de adhesión"
        opciones={OPCIONES_DE_ADHESION_EN_PLURAL}
        textoSinEleccion="Todos los estados"
        defaultValue={ADHESION_POR_DEFECTO}
      />
    </TarjetaDeReporte>
  );
}

function FormularioMatricula(props: Props) {
  const conSelectorDeClub = props.clubes.tipo === "lista" && props.clubes.opciones.length > 0;

  return (
    <TarjetaDeReporte
      reporte="matricula"
      descripcion="Inscripciones y cupos de cada club y curso del período, incluidos los clubes planificados. Con un club, su nómina de inscritos. No usa el rango de fechas."
      filtros={props.filtros}
      aviso={avisoPara("matricula", props)}
    >
      <SelectorDeClub clubes={props.clubes} />
      <CampoSeleccion
        name="estadoClub"
        etiqueta="Estado del club"
        opciones={OPCIONES_DE_ESTADO_DE_CLUB}
        textoSinEleccion="Todos los estados"
        defaultValue=""
        ayuda="No se aplica si eliges un club."
      />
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

function FormularioParticipantes(props: Props) {
  return (
    <TarjetaDeReporte
      reporte="participantes"
      descripcion="Estudiantes únicos e inscripciones por nivel y curso educativo, institución y club, solo con totales. No cuenta los clubes planificados ni usa el rango de fechas."
      filtros={props.filtros}
      aviso={avisoPara("participantes", props)}
    >
      <SelectorDeClub clubes={props.clubes} />
      <CampoSeleccion
        name="estado"
        etiqueta="Estado de la inscripción"
        opciones={OPCIONES_DE_ESTADO_DE_INSCRIPCION}
        textoSinEleccion="Todas"
        defaultValue=""
      />
    </TarjetaDeReporte>
  );
}

function FormularioSeguimiento(props: Props) {
  return (
    <TarjetaDeReporte
      reporte="seguimiento"
      descripcion="Semáforo de cumplimiento de las sesiones programadas, por institución, club y mes. Con un club, el detalle de sus actividades. Usa todos los filtros de la barra."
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
      descripcion="Asistencia consolidada por club en el rango elegido. Con un club, el resumen del club y la asistencia de cada estudiante. Usa todos los filtros de la barra."
      filtros={props.filtros}
      aviso={avisoPara("asistencia", props)}
    >
      <SelectorDeClub clubes={props.clubes} />
    </TarjetaDeReporte>
  );
}

function FormularioEvidencias(props: Props) {
  return (
    <TarjetaDeReporte
      reporte="evidencias"
      descripcion="Evidencias por tipo, institución y club, porcentaje de clubes con evidencias y la lista con su actividad y su enlace. No cuenta los clubes planificados. Usa todos los filtros de la barra."
      filtros={props.filtros}
      aviso={avisoPara("evidencias", props)}
      ancha
    >
      <SelectorDeClub clubes={props.clubes} />
      <CampoSeleccion
        name="tipo"
        etiqueta="Tipo"
        opciones={OPCIONES_DE_TIPO_DE_EVIDENCIA}
        textoSinEleccion="Todos los tipos"
        defaultValue=""
      />
      <CampoSeleccion
        name="estado"
        etiqueta="Estado"
        opciones={OPCIONES_DE_EVIDENCIA_RETIRADA}
        textoSinEleccion={NOMBRES_DE_ESTADO_DE_EVIDENCIA.ACTIVA}
        defaultValue=""
      />
    </TarjetaDeReporte>
  );
}

function FormularioResultados(props: Props) {
  return (
    <TarjetaDeReporte
      reporte="resultados"
      descripcion="Proyectos, prototipos, avances y competencias por institución y club, y la lista de proyectos. No cuenta los clubes planificados ni usa el rango de fechas."
      filtros={props.filtros}
      aviso={avisoPara("resultados", props)}
    >
      <SelectorDeClub clubes={props.clubes} />
    </TarjetaDeReporte>
  );
}

function FormularioCertificados(props: Props) {
  return (
    <TarjetaDeReporte
      reporte="certificados"
      descripcion="Certificados emitidos en el rango, con totales por tipo, institución y club, y la lista con su código de verificación. Usa todos los filtros de la barra."
      filtros={props.filtros}
      aviso={avisoPara("certificados", props)}
    >
      <SelectorDeClub clubes={props.clubes} />
      <div className="@container">
        <div className="grid gap-3 @min-[27rem]:grid-cols-2">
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
        </div>
      </div>
    </TarjetaDeReporte>
  );
}

function GrupoDeReportes({ titulo, children }: { titulo: string; children: ReactNode }) {
  return (
    <section className="min-w-0">
      <h2 className="text-xl font-medium tracking-tight text-balance">{titulo}</h2>
      <div className="mt-4 grid gap-6 lg:grid-cols-2">{children}</div>
    </section>
  );
}

export function FormulariosDeReportes(props: Props) {
  return (
    <div className="mt-2 flex min-w-0 flex-col gap-12">
      <GrupoDeReportes titulo="Informe general">
        <FormularioConsolidado {...props} />
        <FormularioInstituciones {...props} />
      </GrupoDeReportes>
      <GrupoDeReportes titulo="Clubes y participantes">
        <FormularioMatricula {...props} />
        <FormularioParticipantes {...props} />
      </GrupoDeReportes>
      <GrupoDeReportes titulo="Actividades y asistencia">
        <FormularioSeguimiento {...props} />
        <FormularioAsistencia {...props} />
        <FormularioEvidencias {...props} />
      </GrupoDeReportes>
      <GrupoDeReportes titulo="Resultados y certificados">
        <FormularioResultados {...props} />
        <FormularioCertificados {...props} />
      </GrupoDeReportes>
    </div>
  );
}
