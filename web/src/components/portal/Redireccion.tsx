import Link from "next/link";
import { redirect } from "next/navigation";
import { connection } from "next/server";
import { Suspense } from "react";

type PropsRedireccion = {
  destino: string;
};

async function Redirigir({ destino }: PropsRedireccion): Promise<never> {
  await connection();
  redirect(destino);
}

function AvisoDeRedireccion({ destino }: PropsRedireccion) {
  return (
    <p className="mx-auto hidden w-full max-w-xl px-4 py-10 text-[0.9375rem] text-tenue sin-js:block">
      Te llevamos a la página que corresponde. Si no avanza en unos segundos,{" "}
      <Link href={destino} prefetch={false} className="font-medium text-acento underline underline-offset-4">
        continúa aquí
      </Link>
      .
    </p>
  );
}

export function Redireccion({ destino }: PropsRedireccion) {
  return (
    <Suspense fallback={<AvisoDeRedireccion destino={destino} />}>
      <Redirigir destino={destino} />
    </Suspense>
  );
}
