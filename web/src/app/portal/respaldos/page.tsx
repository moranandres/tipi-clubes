import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { CircleAlert, DatabaseBackup, MailWarning, ShieldAlert } from "lucide-react";
import { Suspense } from "react";
import { AvisoDeLista } from "@/components/portal/AvisoDeLista";
import { BotonReintentar, ProveedorDeBusqueda, ZonaDeResultados } from "@/components/portal/Busqueda";
import { EsqueletoLista } from "@/components/portal/EsqueletoLista";
import { AvisoSinAcceso } from "@/components/portal/formularios/AvisosDeGestion";
import { CONTENEDOR_DE_GESTION } from "@/components/portal/formularios/PiezasDeGestion";
import { Paginacion } from "@/components/portal/Paginacion";
import {
  EstadoDeAvisosPorCorreo,
  ListaDeAvisosDeCorreo,
} from "@/components/portal/respaldos/AvisosPorCorreo";
import { EstadoDeRespaldos } from "@/components/portal/respaldos/EstadoDeRespaldos";
import {
  ListaDeRespaldos,
  MOTIVO_DE_BLOQUEO_EN_LISTA,
} from "@/components/portal/respaldos/ListaDeRespaldos";
import {
  consultarEstadoDeCorreo,
  consultarEstadoDeRespaldos,
  listarAvisosDeCorreo,
  listarRespaldos,
} from "@/lib/api/respaldos";
import { enteroPositivo, primerValor, type ParametrosDeBusqueda } from "@/lib/portal/parametros";
import { puedeAdministrarRespaldos } from "@/lib/portal/permisos";
import { RESPALDOS_POR_PAGINA, rutaDeRespaldos } from "@/lib/portal/reglas-respaldos";
import { exigirSesion } from "@/lib/sesion/usuario";

export const metadata: Metadata = {
  title: "Respaldos",
};

type PropsConParametros = {
  parametros: Promise<ParametrosDeBusqueda>;
};

const FORMATO_NUMERO = new Intl.NumberFormat("es-EC");
const ID_MOTIVO_DE_LISTA = "motivo-sin-verificacion";

function EsqueletoDeEstado() {
  return (
    <div aria-busy="true" className="mt-8">
      <p className="sr-only" role="status">
        Cargando el estado de los respaldos.
      </p>
      <div aria-hidden="true" className="rounded-pieza bg-superficie p-5 motion-safe:animate-pulse sm:p-6">
        <div className="grid gap-8 lg:grid-cols-[minmax(0,1fr)_18rem] lg:gap-10">
          <div>
            <div className="h-7 w-80 max-w-full rounded-full bg-superficie-alta" />
            <div className="mt-3 h-4 w-[32rem] max-w-full rounded-full bg-superficie-alta" />
          </div>
          <div className="h-11 rounded-control bg-superficie-alta" />
        </div>
        <div className="mt-8 grid gap-5 border-t border-linea pt-6 sm:grid-cols-2 xl:grid-cols-3">
          {[0, 1, 2, 3, 4].map((indice) => (
            <div key={indice}>
              <div className="h-3.5 w-32 rounded-full bg-superficie-alta" />
              <div className="mt-2.5 h-4 w-44 rounded-full bg-superficie-alta" />
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}

async function Estado() {
  const resultado = await consultarEstadoDeRespaldos();

  if (resultado.estado === "sin-servicio") {
    return (
      <div className="mt-8">
        <AvisoDeLista
          urgente
          icono={<CircleAlert size={20} />}
          titulo="No pudimos leer el estado de los respaldos"
          accion={<BotonReintentar />}
        >
          El servidor de TIPI 3.0 no responde en este momento. Tu sesión sigue guardada.
        </AvisoDeLista>
      </div>
    );
  }

  if (resultado.estado === "denegado") {
    return (
      <div className="mt-8">
        <AvisoDeLista urgente icono={<ShieldAlert size={20} />} titulo="No tienes acceso a los respaldos">
          {resultado.mensaje}
        </AvisoDeLista>
      </div>
    );
  }

  return <EstadoDeRespaldos estado={resultado.datos} ahora={resultado.consultadoEn} />;
}

function EsqueletoDeCorreo() {
  return (
    <div aria-busy="true">
      <p className="sr-only" role="status">
        Cargando la configuración del correo.
      </p>
      <div aria-hidden="true" className="rounded-pieza bg-superficie p-5 motion-safe:animate-pulse sm:p-6">
        <div className="grid gap-8 lg:grid-cols-[minmax(0,1fr)_18rem] lg:gap-10">
          <div>
            <div className="h-6 w-72 max-w-full rounded-full bg-superficie-alta" />
            <div className="mt-3 h-4 w-[28rem] max-w-full rounded-full bg-superficie-alta" />
          </div>
          <div className="h-11 rounded-control bg-superficie-alta" />
        </div>
        <div className="mt-8 grid gap-5 border-t border-linea pt-6 sm:grid-cols-2 xl:grid-cols-3">
          {[0, 1, 2].map((indice) => (
            <div key={indice}>
              <div className="h-3.5 w-28 rounded-full bg-superficie-alta" />
              <div className="mt-2.5 h-4 w-44 rounded-full bg-superficie-alta" />
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}

async function AvisosPorCorreo() {
  const [estado, avisos] = await Promise.all([consultarEstadoDeCorreo(), listarAvisosDeCorreo()]);

  if (estado.estado === "denegado" || avisos.estado === "denegado") {
    return (
      <AvisoDeLista urgente icono={<ShieldAlert size={20} />} titulo="No tienes acceso a los avisos por correo">
        {estado.estado === "denegado" ? estado.mensaje : "Solo el administrador puede consultar los avisos por correo."}
      </AvisoDeLista>
    );
  }

  if (estado.estado === "sin-servicio") {
    return (
      <AvisoDeLista
        urgente
        icono={<MailWarning size={20} />}
        titulo="No pudimos leer la configuración del correo"
        accion={<BotonReintentar />}
      >
        El servidor de TIPI 3.0 no responde en este momento. Los respaldos siguen funcionando.
      </AvisoDeLista>
    );
  }

  return (
    <>
      <EstadoDeAvisosPorCorreo estado={estado.datos} />
      <h3 className="mt-8 font-medium">Avisos y pruebas recientes</h3>
      <div className="mt-3">
        {avisos.estado === "ok" ? (
          <ListaDeAvisosDeCorreo avisos={avisos.datos.elementos} />
        ) : (
          <p role="alert" className="text-[0.9375rem] text-error">
            No pudimos cargar el historial de avisos. Vuelve a intentarlo en unos minutos.
          </p>
        )}
      </div>
    </>
  );
}

async function Historial({ parametros }: PropsConParametros) {
  const pagina = enteroPositivo(primerValor((await parametros).pagina)) ?? 1;
  const [resultado, estado] = await Promise.all([listarRespaldos(pagina), consultarEstadoDeRespaldos()]);

  if (resultado.estado === "sin-servicio") {
    return (
      <AvisoDeLista
        urgente
        icono={<CircleAlert size={20} />}
        titulo="No pudimos cargar el historial"
        accion={<BotonReintentar />}
      >
        El servidor de TIPI 3.0 no responde en este momento. Tu sesión sigue guardada.
      </AvisoDeLista>
    );
  }

  if (resultado.estado === "denegado") {
    return (
      <AvisoDeLista urgente icono={<ShieldAlert size={20} />} titulo="No tienes acceso al historial">
        {resultado.mensaje}
      </AvisoDeLista>
    );
  }

  const { elementos, total, totalPaginas } = resultado.datos;

  if (elementos.length === 0 && total > 0) {
    redirect(rutaDeRespaldos(totalPaginas));
  }

  const datos = estado.estado === "ok" ? estado.datos : null;

  if (total === 0) {
    const activos = Boolean(datos?.habilitado && datos.claveConfigurada);
    return (
      <AvisoDeLista icono={<DatabaseBackup size={20} />} titulo="El historial está vacío">
        {activos
          ? "Aquí aparecerá cada copia diaria programada y cada respaldo que lances con Respaldar ahora, con su tamaño y su verificación."
          : "Este servidor no genera respaldos porque están desactivados. Cuando se activen, aquí aparecerá cada copia diaria y cada respaldo manual."}
      </AvisoDeLista>
    );
  }

  const ocupado = Boolean(datos?.hayEnCurso || datos?.hayVerificacionEnCurso);
  const verificandoId = datos?.hayVerificacionEnCurso ? (datos.enVerificacion?.id ?? null) : null;
  const primero = (resultado.datos.pagina - 1) * RESPALDOS_POR_PAGINA + 1;
  const ultimo = primero + elementos.length - 1;

  return (
    <>
      <p role="status" className="cifras text-[0.9375rem] text-tenue">
        {total === 1 ? "1 respaldo" : `${FORMATO_NUMERO.format(total)} respaldos`}
        {totalPaginas > 1 ? `, del ${primero} al ${ultimo}` : ""}, del más reciente al más antiguo.
      </p>
      {ocupado ? (
        <p id={ID_MOTIVO_DE_LISTA} className="mt-1 text-[0.9375rem] text-tenue">
          {MOTIVO_DE_BLOQUEO_EN_LISTA}
        </p>
      ) : null}
      <div className="mt-4">
        <ListaDeRespaldos
          respaldos={elementos}
          ocupado={ocupado}
          verificandoId={verificandoId}
          idMotivo={ID_MOTIVO_DE_LISTA}
        />
      </div>
      <Paginacion
        etiqueta="Páginas del historial de respaldos"
        pagina={resultado.datos.pagina}
        totalPaginas={totalPaginas}
        rutaAnterior={resultado.datos.pagina > 1 ? rutaDeRespaldos(resultado.datos.pagina - 1) : null}
        rutaSiguiente={
          resultado.datos.pagina < totalPaginas ? rutaDeRespaldos(resultado.datos.pagina + 1) : null
        }
      />
    </>
  );
}

async function Contenido({ parametros }: PropsConParametros) {
  const usuario = await exigirSesion();

  if (usuario && !puedeAdministrarRespaldos(usuario.rol)) {
    return <AvisoSinAcceso quienes="el administrador" />;
  }

  return (
    <>
      <Suspense fallback={<EsqueletoDeEstado />}>
        <Estado />
      </Suspense>
      <section aria-labelledby="avisos-por-correo" className="mt-12">
        <h2 id="avisos-por-correo" className="text-lg font-medium">
          Avisos por correo
        </h2>
        <div className="mt-3">
          <Suspense fallback={<EsqueletoDeCorreo />}>
            <AvisosPorCorreo />
          </Suspense>
        </div>
      </section>
      <section aria-labelledby="historial-de-respaldos" className="mt-12">
        <h2 id="historial-de-respaldos" className="text-lg font-medium">
          Historial
        </h2>
        <div className="mt-3">
          <ZonaDeResultados>
            <Suspense fallback={<EsqueletoLista mensaje="Cargando el historial de respaldos." />}>
              <Historial parametros={parametros} />
            </Suspense>
          </ZonaDeResultados>
        </div>
      </section>
    </>
  );
}

export default function PaginaRespaldos({ searchParams }: PageProps<"/portal/respaldos">) {
  return (
    <div className={CONTENEDOR_DE_GESTION}>
      <h1 className="text-3xl font-medium tracking-tight">Respaldos</h1>
      <p className="mt-3 max-w-[70ch] text-tenue">
        Copias cifradas diarias de la base de datos y de los archivos del sistema: evidencias,
        autorizaciones y certificados. La restauración se hace en el servidor con el procedimiento
        técnico, no desde el portal.
      </p>
      <ProveedorDeBusqueda>
        <Suspense fallback={<EsqueletoDeEstado />}>
          <Contenido parametros={searchParams} />
        </Suspense>
      </ProveedorDeBusqueda>
    </div>
  );
}
