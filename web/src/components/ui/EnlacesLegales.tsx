import Link from "next/link";
import { CORREO_SOPORTE } from "@/lib/proyecto";

type Props = {
  className?: string;
};

const ESTILO_ENLACE =
  "inline-flex min-h-6 items-center underline decoration-linea underline-offset-4 transition-colors duration-150 ease-salida hover:text-tinta hover:decoration-current";

export function EnlacesLegales({ className = "" }: Props) {
  return (
    <nav aria-label="Información legal y soporte" className={className}>
      <ul className="flex flex-wrap items-center gap-x-6 gap-y-2 text-sm text-tenue">
        <li>
          <Link href="/privacidad" className={ESTILO_ENLACE}>
            Privacidad
          </Link>
        </li>
        <li>
          <Link href="/terminos" className={ESTILO_ENLACE}>
            Términos de uso
          </Link>
        </li>
        <li>
          <a href={`mailto:${CORREO_SOPORTE}`} className={ESTILO_ENLACE}>
            Soporte: {CORREO_SOPORTE}
          </a>
        </li>
      </ul>
    </nav>
  );
}
