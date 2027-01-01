import { FileSpreadsheet, FileText } from "lucide-react";
import { useId } from "react";
import { ETIQUETA_CONTROL } from "@/components/ui/estilos-control";
import { FORMATO_POR_DEFECTO, OPCIONES_DE_FORMATO, type FormatoReporte } from "@/lib/portal/filtros-reportes";

const ICONOS: Record<FormatoReporte, typeof FileText> = {
  PDF: FileText,
  XLSX: FileSpreadsheet,
};

export function SelectorDeFormato() {
  const id = useId();

  return (
    <fieldset className="min-w-0">
      <legend className={ETIQUETA_CONTROL}>Formato</legend>
      <div className="@container mt-2">
        <div className="grid grid-cols-1 gap-1 @min-[21rem]:grid-cols-2 rounded-control border border-linea bg-superficie p-1">
          {OPCIONES_DE_FORMATO.map((opcion) => {
            const Icono = ICONOS[opcion.valor];
            return (
              <label
                key={opcion.valor}
                htmlFor={`${id}-${opcion.valor}`}
                className="flex min-h-11 min-w-0 cursor-pointer select-none items-center justify-center gap-2 rounded-[7px] px-2 text-center text-[0.9375rem] text-tenue transition-[background-color,color] duration-150 ease-salida hover:text-tinta has-checked:bg-fondo has-checked:font-medium has-checked:text-tinta has-checked:shadow-[inset_0_0_0_1px_var(--acento)] has-focus-visible:outline-2 has-focus-visible:outline-offset-2 has-focus-visible:outline-acento"
              >
                <input
                  id={`${id}-${opcion.valor}`}
                  type="radio"
                  name="formato"
                  value={opcion.valor}
                  defaultChecked={opcion.valor === FORMATO_POR_DEFECTO}
                  className="sr-only"
                />
                <Icono aria-hidden="true" size={16} className="shrink-0" />
                <span className="min-w-0">{opcion.texto}</span>
              </label>
            );
          })}
        </div>
      </div>
    </fieldset>
  );
}
