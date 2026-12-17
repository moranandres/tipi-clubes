import { Info } from "lucide-react";

type Props = {
  children?: string;
  className?: string;
};

export const MENSAJE_SIN_JAVASCRIPT = "Para registrar o cambiar datos activa JavaScript en tu navegador.";

export function AvisoSinJavaScript({ children = MENSAJE_SIN_JAVASCRIPT, className = "" }: Props) {
  return (
    <noscript>
      <p
        role="note"
        className={`flex w-full basis-full items-start gap-2.5 rounded-control border border-linea bg-superficie px-4 py-3 text-[0.9375rem] text-tinta ${className}`}
      >
        <Info aria-hidden="true" size={18} className="mt-0.5 shrink-0 text-acento" />
        <span className="min-w-0">{children}</span>
      </p>
    </noscript>
  );
}
