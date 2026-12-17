import Link from "next/link";

type Props = {
  className?: string;
};

const ESTILO_ENLACE =
  "inline-flex min-h-11 items-center sm:min-h-6 underline decoration-linea underline-offset-4 transition-colors duration-150 ease-salida hover:text-tinta hover:decoration-current";

export function EnlacesLegales({ className = "" }: Props) {
  return (
    <nav aria-label="Información legal" className={className}>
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
      </ul>
    </nav>
  );
}
