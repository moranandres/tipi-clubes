import type { Metadata } from "next";
import Link from "next/link";
import { CircleAlert, History, Trash2 } from "lucide-react";
import { Suspense } from "react";
import {
  AvisoDenegado,
  AvisoNoEncontrado,
  AvisoSinAcceso,
  AvisoSinServicio,
} from "@/components/portal/formularios/AvisosDeGestion";
import {
  COLUMNAS_DE_GESTION,
  CONTENEDOR_DE_GESTION,
  EncabezadoDeGestion,
  EnlaceVolver,
  EsqueletoDeGestion,
} from "@/components/portal/formularios/PiezasDeGestion";
import { ListaDeDatos } from "@/components/portal/ListaDeDatos";
import { BotonVerificar } from "@/components/portal/respaldos/AccionesDeRespaldo";
import {
  Codigo,
  ConVariables,
  EstadoDelRespaldo,
  VerificacionDelRespaldo,
  versionDeEsquema,
} from "@/components/portal/respaldos/PiezasDeRespaldo";
import { RefrescoMientrasHayTrabajo } from "@/components/portal/respaldos/RefrescoMientrasHayTrabajo";
import { consultarEstadoDeRespaldos, obtenerRespaldo, type EstadoDeRespaldos } from "@/lib/api/respaldos";
import { puedeAdministrarRespaldos } from "@/lib/portal/permisos";
import {
  EXPLICACION_DE_HUELLA,
  EXPLICACION_DE_VERIFICACION,
  NOMBRES_DE_ESTADO_DE_RESPALDO,
  RUTA_RESPALDOS,
  duracionLegible,
  rutaDeAuditoriaDeRespaldo,
  sePuedeVerificar,
  tamanoLegible,
  textoDeArchivos,
  textoDeOrigen,
} from "@/lib/portal/reglas-respaldos";
import { momentoCorto } from "@/lib/portal/tiempo";
import { idDe } from "@/lib/portal/validacion";
import { exigirSesion } from "@/lib/sesion/usuario";

export const metadata: Metadata = {
  title: "Respaldo",
};

type Props = PageProps<"/portal/respaldos/[id]">;

const RECURSO = { recurso: "respaldos", rutaDeLista: RUTA_RESPALDOS };
const NO_ENCONTRADO = "Este respaldo no existe";
const FORMATO_BYTES = new Intl.NumberFormat("es-EC");
const ESPACIO_FIJO = String.fromCharCode(160);

function bloqueoDeVerificacion(
  huellaDelRespaldo: string | undefined,
  estado: EstadoDeRespaldos | null,
): string | null {
  if (!estado) {
    return null;
  }
  if (!estado.habilitado || !estado.claveConfigurada) {
    return "No disponible: los respaldos están desactivados en este servidor.";
  }
  if (estado.hayEnCurso || estado.hayVerificacionEnCurso) {
    return "No disponible: hay un respaldo o una verificación en curso.";
  }
  if (huellaDelRespaldo && estado.huellaClave && huellaDelRespaldo !== estado.huellaClave) {
    return "No disponible: este respaldo se cifró con otra clave y la clave actual del servidor no puede abrirlo.";
  }
  return null;
}

async function Contenido({ params }: Props) {
  const [{ id: segmento }, usuario] = await Promise.all([params, exigirSesion()]);

  if (usuario && !puedeAdministrarRespaldos(usuario.rol)) {
    return <AvisoSinAcceso quienes="el administrador" />;
  }

  const id = idDe(segmento);
  if (!id) {
    return <AvisoNoEncontrado titulo={NO_ENCONTRADO} {...RECURSO} />;
  }

  const [resultado, estado] = await Promise.all([obtenerRespaldo(id), consultarEstadoDeRespaldos()]);

  if (resultado.estado === "no-encontrado") {
    return <AvisoNoEncontrado titulo={NO_ENCONTRADO} {...RECURSO} />;
  }
  if (resultado.estado === "denegado") {
    return <AvisoDenegado mensaje={resultado.mensaje} {...RECURSO} />;
  }
  if (resultado.estado === "sin-servicio") {
    return <AvisoSinServicio />;
  }

  const respaldo = resultado.datos;
  const datosDeEstado = estado.estado === "ok" ? estado.datos : null;
  const verificando = Boolean(
    datosDeEstado?.hayVerificacionEnCurso && datosDeEstado.enVerificacion?.id === respaldo.id,
  );
  const enCurso = respaldo.estado === "EN_CURSO" || verificando;
  const duracion = duracionLegible(respaldo.inicio, respaldo.fin);
  const completado = respaldo.estado === "COMPLETADO";

  return (
    <>
      <EncabezadoDeGestion
        titulo={`Respaldo del ${momentoCorto(respaldo.inicio).replaceAll(" ", ESPACIO_FIJO)}`}
        detalle={[
          textoDeOrigen(respaldo.origen, respaldo.solicitadoPor),
          respaldo.estado ? NOMBRES_DE_ESTADO_DE_RESPALDO[respaldo.estado] : null,
          tamanoLegible(respaldo.tamanoBytes),
          textoDeArchivos(respaldo.cantidadArchivos),
        ]
          .filter(Boolean)
          .join(" · ")}
      />
      {enCurso ? (
        <div className="mt-6 rounded-control bg-superficie px-4 py-3">
          <p className="font-medium">
            {verificando ? "Se está verificando la integridad de este respaldo." : "Este respaldo todavía se está generando."}
          </p>
          <RefrescoMientrasHayTrabajo key={`${verificando ? "v" : "r"}-${respaldo.id}`} />
        </div>
      ) : null}
      <div className={COLUMNAS_DE_GESTION}>
        <div className="flex min-w-0 flex-col gap-10">
          <section aria-labelledby="datos-del-respaldo">
            <h2 id="datos-del-respaldo" className="text-lg font-medium">
              Datos del respaldo
            </h2>
            <div className="mt-4">
              <ListaDeDatos
                datos={[
                  { termino: "Estado", valor: <EstadoDelRespaldo estado={respaldo.estado} /> },
                  {
                    termino: "Origen",
                    valor: textoDeOrigen(respaldo.origen, respaldo.solicitadoPor),
                  },
                  { termino: "Inicio", valor: <span className="cifras">{momentoCorto(respaldo.inicio)}</span> },
                  respaldo.fin
                    ? {
                        termino: "Fin",
                        valor: (
                          <span className="cifras">
                            {momentoCorto(respaldo.fin)}
                            {duracion ? <span className="block text-sm text-tenue">Duró {duracion}</span> : null}
                          </span>
                        ),
                      }
                    : null,
                  typeof respaldo.tamanoBytes === "number"
                    ? {
                        termino: "Tamaño",
                        valor: (
                          <span className="cifras">
                            {tamanoLegible(respaldo.tamanoBytes)}
                            <span className="block text-sm text-tenue">
                              {FORMATO_BYTES.format(respaldo.tamanoBytes)} bytes
                            </span>
                          </span>
                        ),
                      }
                    : null,
                  typeof respaldo.cantidadArchivos === "number"
                    ? {
                        termino: "Archivos incluidos",
                        valor: <span className="cifras">{textoDeArchivos(respaldo.cantidadArchivos)}</span>,
                      }
                    : null,
                  respaldo.versionEsquema
                    ? {
                        termino: "Versión del esquema",
                        valor: <span className="cifras">{versionDeEsquema(respaldo.versionEsquema)}</span>,
                      }
                    : null,
                  {
                    termino: "Nombre del archivo",
                    valor: <Codigo valor={respaldo.nombreArchivo} />,
                    ancho: true,
                  },
                  {
                    termino: "SHA-256",
                    valor: <Codigo valor={respaldo.sha256} className="select-all" />,
                    ancho: true,
                  },
                  {
                    termino: "Huella de la clave",
                    valor: (
                      <>
                        <Codigo valor={respaldo.huellaClave} />
                        <span className="mt-0.5 block text-sm text-tenue">{EXPLICACION_DE_HUELLA}</span>
                      </>
                    ),
                    ancho: true,
                  },
                ]}
              />
            </div>
          </section>

          {respaldo.estado === "FALLIDO" ? (
            <section aria-labelledby="motivo-del-fallo" className="rounded-pieza bg-superficie p-5">
              <h2 id="motivo-del-fallo" className="flex items-center gap-2 text-lg font-medium">
                <CircleAlert aria-hidden="true" size={18} className="text-error" />
                Motivo del fallo
              </h2>
              <p className="mt-3 whitespace-pre-line break-words">
                <ConVariables texto={respaldo.mensajeError ?? "El servidor no registró el motivo."} />
              </p>
            </section>
          ) : null}

          {respaldo.estado === "ELIMINADO" ? (
            <section aria-labelledby="retencion" className="rounded-pieza bg-superficie p-5">
              <h2 id="retencion" className="flex items-center gap-2 text-lg font-medium">
                <Trash2 aria-hidden="true" size={18} className="text-tenue" />
                Eliminado por retención
              </h2>
              <p className="mt-3 text-tenue">
                Su archivo se borró del servidor al cumplirse el plazo de conservación. El registro se
                guarda para la trazabilidad, pero ya no se puede verificar ni restaurar.
              </p>
            </section>
          ) : null}
        </div>

        <div className="flex min-w-0 flex-col gap-6">
          <section aria-labelledby="verificacion" className="rounded-pieza border border-linea p-5">
            <h2 id="verificacion" className="text-lg font-medium">
              Verificación de integridad
            </h2>
            <p className="mt-2 text-[0.9375rem] text-tenue">{EXPLICACION_DE_VERIFICACION}</p>
            {completado ? (
              <>
                <div className="mt-4 text-[0.9375rem]">
                  <VerificacionDelRespaldo verificacion={respaldo.verificacion} enCurso={verificando} />
                  {respaldo.verificadoEn && !verificando ? (
                    <span className="cifras mt-0.5 block text-sm text-tenue">
                      {momentoCorto(respaldo.verificadoEn)}
                    </span>
                  ) : null}
                  {respaldo.verificacionMensaje ? (
                    <p className="mt-2 whitespace-pre-line break-words text-error"><ConVariables texto={respaldo.verificacionMensaje} /></p>
                  ) : null}
                </div>
                {sePuedeVerificar(respaldo.estado) && respaldo.id ? (
                  <div className="mt-4">
                    <BotonVerificar
                      id={respaldo.id}
                      descripcion="este respaldo"
                      bloqueo={bloqueoDeVerificacion(respaldo.huellaClave, datosDeEstado)}
                      marca={`${respaldo.verificacion ?? ""}|${respaldo.verificadoEn ?? ""}`}
                    />
                  </div>
                ) : null}
              </>
            ) : (
              <p className="mt-4 text-[0.9375rem] text-tenue">
                Solo se verifican los respaldos completados.
              </p>
            )}
          </section>
          <section aria-labelledby="trazabilidad" className="rounded-pieza border border-linea p-5">
            <h2 id="trazabilidad" className="text-lg font-medium">
              Trazabilidad
            </h2>
            <p className="mt-2 text-[0.9375rem] text-tenue">
              Quién lo pidió, cuándo terminó, cada verificación y si se restauró en el servidor.
            </p>
            <Link
              href={rutaDeAuditoriaDeRespaldo(respaldo.id ?? id)}
              className="mt-4 inline-flex min-h-11 items-center gap-2 font-medium text-acento"
            >
              <History aria-hidden="true" size={16} />
              Ver sus eventos en la auditoría
            </Link>
          </section>
        </div>
      </div>
    </>
  );
}

export default function PaginaRespaldo(props: Props) {
  return (
    <div className={CONTENEDOR_DE_GESTION}>
      <EnlaceVolver href={RUTA_RESPALDOS}>Volver a respaldos</EnlaceVolver>
      <Suspense fallback={<EsqueletoDeGestion conEncabezado mensaje="Cargando el respaldo." />}>
        <Contenido {...props} />
      </Suspense>
    </div>
  );
}
