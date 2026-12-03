import Link from "next/link";
import { ArrowRight, DatabaseBackup } from "lucide-react";
import { consultarEstadoDeRespaldos } from "@/lib/api/respaldos";
import { puedeAdministrarRespaldos } from "@/lib/portal/permisos";
import { RUTA_RESPALDOS, diagnosticar, textoDeMotivo } from "@/lib/portal/reglas-respaldos";
import { exigirSesion } from "@/lib/sesion/usuario";

export async function AvisoDeRespaldosEnPanel() {
  const usuario = await exigirSesion();
  if (!usuario || !puedeAdministrarRespaldos(usuario.rol)) {
    return null;
  }

  const resultado = await consultarEstadoDeRespaldos();
  if (resultado.estado !== "ok") {
    return null;
  }

  const diagnostico = diagnosticar(resultado.datos, resultado.consultadoEn);
  if (diagnostico.salud !== "atencion") {
    return null;
  }

  return (
    <section
      aria-labelledby="aviso-de-respaldos"
      className="mt-8 flex flex-col items-start gap-4 rounded-pieza bg-superficie p-5 sm:flex-row"
    >
      <span
        aria-hidden="true"
        className="grid size-10 shrink-0 place-items-center rounded-control bg-superficie-alta text-error"
      >
        <DatabaseBackup size={20} />
      </span>
      <div className="min-w-0">
        <h2 id="aviso-de-respaldos" className="text-lg font-medium">
          Los respaldos necesitan atención
        </h2>
        <p className="mt-1 max-w-[65ch] text-tenue">
          {textoDeMotivo(diagnostico.motivos[0], resultado.consultadoEn)}
        </p>
        <Link
          href={RUTA_RESPALDOS}
          className="group mt-2 inline-flex min-h-11 items-center gap-2 font-medium text-acento"
        >
          Revisar los respaldos
          <ArrowRight
            aria-hidden="true"
            size={16}
            className="transition-transform duration-150 ease-salida group-hover:translate-x-0.5 motion-reduce:transform-none"
          />
        </Link>
      </div>
    </section>
  );
}
