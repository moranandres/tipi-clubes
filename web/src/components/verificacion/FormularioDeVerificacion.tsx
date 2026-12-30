"use client";

import { SearchCheck } from "lucide-react";
import { useRouter } from "next/navigation";
import { useRef, useState, useTransition, type FormEvent } from "react";
import { useAlOcultar } from "@/components/portal/formularios/ganchos";
import { Boton } from "@/components/ui/Boton";
import { Campo } from "@/components/ui/Campo";

type Props = {
  ruta: string;
  codigo: string;
};

const LONGITUD_MAXIMA = 40;

export function FormularioDeVerificacion({ ruta, codigo }: Props) {
  const router = useRouter();
  const [texto, setTexto] = useState(codigo);
  const [codigoVisto, setCodigoVisto] = useState(codigo);
  const [error, setError] = useState<string | undefined>();
  const [pendiente, iniciar] = useTransition();
  const campo = useRef<HTMLInputElement>(null);

  function mostrarCodigo() {
    setTexto(codigo);
    setError(undefined);
  }

  if (codigo !== codigoVisto) {
    setCodigoVisto(codigo);
    mostrarCodigo();
  }

  useAlOcultar(mostrarCodigo);

  function alEnviar(evento: FormEvent<HTMLFormElement>) {
    evento.preventDefault();
    if (pendiente) {
      return;
    }
    const limpio = texto.trim();
    if (!limpio) {
      setError("Escribe el código de verificación del certificado.");
      campo.current?.focus();
      return;
    }
    setError(undefined);
    iniciar(() => {
      router.push(`${ruta}?codigo=${encodeURIComponent(limpio)}`);
    });
  }

  return (
    <form
      method="get"
      action={ruta}
      onSubmit={alEnviar}
      noValidate
      className="mt-8"
      aria-label="Verificar un certificado"
    >
      <Campo
        ref={campo}
        etiqueta="Código de verificación"
        name="codigo"
        type="text"
        autoComplete="off"
        autoCapitalize="characters"
        spellCheck={false}
        required
        maxLength={LONGITUD_MAXIMA}
        value={texto}
        error={error}
        placeholder="TIPI-XXXX-XXXX-XXXX"
        className="cifras uppercase tracking-wide placeholder:normal-case"
        ayuda="Está al pie del certificado, junto al código QR."
        onChange={(evento) => {
          setTexto(evento.target.value);
          setError(undefined);
        }}
      />
      <Boton
        type="submit"
        funcionaSinJavaScript
        cargando={pendiente}
        textoCargando="Verificando"
        className="mt-2 w-full sm:w-auto"
      >
        <SearchCheck aria-hidden="true" size={16} />
        Verificar
      </Boton>
    </form>
  );
}
