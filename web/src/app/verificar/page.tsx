import type { Metadata } from "next";
import Link from "next/link";
import { ArrowLeft, BadgeCheck, CircleAlert, CircleX, Clock } from "lucide-react";
import type { ReactNode } from "react";
import { PieLegal } from "@/components/legal/PieLegal";
import { BotonRecargar } from "@/components/portal/formularios/BotonRecargar";
import { ListaDeDatos } from "@/components/portal/ListaDeDatos";
import { Marca } from "@/components/ui/Marca";
import { SelectorTema } from "@/components/ui/SelectorTema";
import { AnuncioDeResultado } from "@/components/verificacion/AnuncioDeResultado";
import { ComprobarArchivo } from "@/components/verificacion/ComprobarArchivo";
import { FormularioDeVerificacion } from "@/components/verificacion/FormularioDeVerificacion";
import {
  codigoDeConsulta,
  verificarCertificado,
  type ResultadoDeVerificacion,
  type VerificacionPublica,
} from "@/lib/api/verificacion";
import { textoDeMinutos } from "@/lib/api/limite";
import {
  NOMBRES_DE_TIPO_DE_CERTIFICADO,
  type TipoCertificado,
} from "@/lib/portal/filtros-certificados";
import { metadatosDePagina } from "@/lib/metadatos";
import { fechaCorta } from "@/lib/portal/tiempo";

export const instant = false;

export const metadata: Metadata = metadatosDePagina({
  titulo: "Verificar certificado",
  descripcion:
    "Comprueba con el código o el QR si un certificado de los clubes de robótica y programación TIPI 3.0 es auténtico y sigue vigente.",
  ruta: "/verificar",
});

type Props = PageProps<"/verificar">;

const RUTA_VERIFICAR = "/verificar";
const SIN_SERVICIO = {
  titulo: "No pudimos consultar el certificado",
  texto: "El servidor de TIPI 3.0 no responde en este momento. Vuelve a intentarlo en unos minutos.",
};
const DEMASIADAS_CONSULTAS = "Demasiadas consultas seguidas";
const NO_ENCONTRADO = "No encontramos ese certificado";

function nombreDeTipo(tipo?: TipoCertificado): string | null {
  return tipo ? NOMBRES_DE_TIPO_DE_CERTIFICADO[tipo] : null;
}

function resumenDe(resultado: ResultadoDeVerificacion): string {
  switch (resultado.estado) {
    case "sin-servicio":
      return `${SIN_SERVICIO.titulo}. ${SIN_SERVICIO.texto}`;
    case "limitado":
      return `${DEMASIADAS_CONSULTAS}. Espera ${textoDeMinutos(resultado.minutos)} y vuelve a verificar el certificado.`;
    case "rechazado":
      return `${NO_ENCONTRADO}. ${resultado.mensaje}`;
    case "ok": {
      const { valido, tipo, institucionNombre } = resultado.datos;
      const nombre = nombreDeTipo(tipo);
      return [
        valido ? "Certificado válido." : "Certificado anulado.",
        nombre ? `Tipo: ${nombre}.` : null,
        institucionNombre ? `Institución: ${institucionNombre}.` : null,
      ]
        .filter((parte) => parte !== null)
        .join(" ");
    }
  }
}

function CertificadoValido({ datos }: { datos: VerificacionPublica }) {
  return (
    <div className="flex flex-col gap-6">
      <section aria-labelledby="titulo-resultado" className="rounded-pieza bg-superficie p-6 sm:p-8">
        <p className="flex items-center gap-2.5 font-medium text-exito">
          <BadgeCheck aria-hidden="true" size={22} />
          <span id="titulo-resultado">Certificado válido</span>
        </p>
        <h2 className="mt-4 break-words text-2xl font-medium tracking-tight">{datos.titulo}</h2>
        <div className="mt-6">
          <ListaDeDatos
            datos={[
              { termino: "Tipo", valor: nombreDeTipo(datos.tipo) },
              { termino: "Institución", valor: datos.institucionNombre },
              { termino: "Emitido el", valor: fechaCorta(datos.fechaEmision) },
              {
                termino: "Código",
                valor: <span className="cifras tracking-wide">{datos.codigoVerificacion}</span>,
              },
              datos.archivoHash
                ? {
                    termino: "Huella SHA-256 del PDF",
                    valor: <span className="cifras break-all text-sm">{datos.archivoHash}</span>,
                    ancho: true,
                  }
                : null,
            ]}
          />
        </div>
      </section>
      {datos.archivoHash ? <ComprobarArchivo key={datos.archivoHash} huella={datos.archivoHash} /> : null}
    </div>
  );
}

function CertificadoAnulado({ datos }: { datos: VerificacionPublica }) {
  return (
    <section aria-labelledby="titulo-resultado" className="rounded-pieza bg-superficie p-6 sm:p-8">
      <p className="flex items-center gap-2.5 font-medium text-error">
        <CircleX aria-hidden="true" size={22} />
        <span id="titulo-resultado">Certificado anulado</span>
      </p>
      <h2 className="mt-4 break-words text-2xl font-medium tracking-tight">{datos.titulo}</h2>
      <p className="mt-3 max-w-[60ch] text-tenue">{datos.mensaje}</p>
      <div className="mt-6">
        <ListaDeDatos
          datos={[
            { termino: "Tipo", valor: nombreDeTipo(datos.tipo) },
            { termino: "Institución", valor: datos.institucionNombre },
            { termino: "Emitido el", valor: fechaCorta(datos.fechaEmision) },
            { termino: "Anulado el", valor: fechaCorta(datos.fechaAnulacion) },
            {
              termino: "Código",
              valor: <span className="cifras tracking-wide">{datos.codigoVerificacion}</span>,
            },
          ]}
        />
      </div>
    </section>
  );
}

function Aviso({
  icono,
  titulo,
  children,
  accion,
}: {
  icono: ReactNode;
  titulo: string;
  children: ReactNode;
  accion?: ReactNode;
}) {
  return (
    <section className="rounded-pieza bg-superficie p-6 sm:p-8">
      <p className="flex items-center gap-2.5 font-medium">
        {icono}
        {titulo}
      </p>
      <p className="mt-3 max-w-[60ch] text-tenue">{children}</p>
      {accion ? <div className="mt-5">{accion}</div> : null}
    </section>
  );
}

function Resultado({ resultado }: { resultado: ResultadoDeVerificacion }) {
  if (resultado.estado === "sin-servicio") {
    return (
      <Aviso
        icono={<CircleAlert aria-hidden="true" size={22} className="text-aviso" />}
        titulo={SIN_SERVICIO.titulo}
        accion={<BotonRecargar />}
      >
        {SIN_SERVICIO.texto}
      </Aviso>
    );
  }

  if (resultado.estado === "limitado") {
    return (
      <Aviso
        icono={<Clock aria-hidden="true" size={22} className="text-aviso" />}
        titulo={DEMASIADAS_CONSULTAS}
        accion={<BotonRecargar />}
      >
        Hay muchas consultas desde esta conexión en poco tiempo. Espera{" "}
        {textoDeMinutos(resultado.minutos)} y vuelve a verificar el certificado; la comprobación
        del PDF estará disponible cuando la consulta responda.
      </Aviso>
    );
  }

  if (resultado.estado === "rechazado") {
    return (
      <Aviso
        icono={<CircleX aria-hidden="true" size={22} className="text-error" />}
        titulo={NO_ENCONTRADO}
      >
        {resultado.mensaje} Revisa que lo hayas copiado completo; las letras O, I y L se leen
        como 0, 1 y 1.
      </Aviso>
    );
  }

  return resultado.datos.valido ? (
    <CertificadoValido datos={resultado.datos} />
  ) : (
    <CertificadoAnulado datos={resultado.datos} />
  );
}

function Indicaciones() {
  return (
    <section className="rounded-pieza border border-dashed border-linea p-6 sm:p-8">
      <h2 className="font-medium">Cómo funciona</h2>
      <ol className="mt-4 flex list-decimal flex-col gap-2.5 pl-5 text-[0.9375rem] text-tenue marker:text-tinta">
        <li>Escribe el código que aparece al pie del certificado o escanea su código QR.</li>
        <li>Te diremos si el certificado está vigente o si fue anulado, y quién lo emitió.</li>
        <li>Si es válido, puedes comprobar que tu PDF no fue modificado comparando su huella.</li>
      </ol>
    </section>
  );
}

async function Contenido({ searchParams }: Pick<Props, "searchParams">) {
  const codigo = codigoDeConsulta((await searchParams).codigo);
  const resultado = codigo ? await verificarCertificado(codigo) : null;

  return (
    <div className="grid gap-12 lg:grid-cols-12 lg:gap-6">
      <div className="lg:col-span-5">
        <h1 className="text-seccion">Verificar certificado</h1>
        <p className="mt-5 max-w-[44ch] text-tenue">
          Comprueba si un certificado de un club TIPI 3.0 es auténtico y sigue vigente. No
          necesitas una cuenta.
        </p>
        <FormularioDeVerificacion ruta={RUTA_VERIFICAR} codigo={codigo} />
      </div>
      <div className="lg:col-span-6 lg:col-start-7">
        <AnuncioDeResultado
          respuesta={crypto.randomUUID()}
          texto={resultado ? resumenDe(resultado) : ""}
        />
        {resultado ? <Resultado resultado={resultado} /> : <Indicaciones />}
      </div>
    </div>
  );
}

export default function PaginaVerificar({ searchParams }: Props) {
  return (
    <>
      <header className="border-b border-linea">
        <div className="contenedor flex h-16 items-center justify-between gap-6">
          <Marca />
          <SelectorTema />
        </div>
      </header>
      <main id="contenido" className="flex-1 py-16 lg:py-24">
        <div className="contenedor">
          <Contenido searchParams={searchParams} />
          <Link
            href="/"
            className="group mt-12 inline-flex items-center gap-2 text-[0.9375rem] font-medium text-acento"
          >
            <ArrowLeft
              aria-hidden="true"
              size={16}
              className="transition-transform duration-150 ease-salida group-hover:-translate-x-0.5 motion-reduce:transform-none"
            />
            Volver al inicio
          </Link>
        </div>
      </main>
      <PieLegal />
    </>
  );
}
