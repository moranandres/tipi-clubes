"use client";

import { useSyncExternalStore } from "react";

type Props = {
  respuesta: string;
  texto: string;
};

const sinSuscripcion = () => () => {};
const enCliente = () => true;
const enServidor = () => false;

export function AnuncioDeResultado({ respuesta, texto }: Props) {
  const montado = useSyncExternalStore(sinSuscripcion, enCliente, enServidor);

  return (
    <div role="status" className="sr-only">
      {montado && texto ? <p key={respuesta}>{texto}</p> : null}
    </div>
  );
}
