export type GruposDeCampos<D> = readonly (readonly (keyof D)[])[];

export type CamposAlDia<D> = {
  valores: D;
  enConflicto: readonly (keyof D)[];
};

const SOLO_DE_TELEFONO = /^[\d\s()+.-]+$/;
const NO_DIGITOS = /\D/g;

function compacto(texto: string): string {
  return texto.trim().replace(/\s+/g, " ");
}

function numeroDe(texto: string): number {
  return texto ? Number(texto.replace(",", ".")) : Number.NaN;
}

export function mismoTexto(uno: string, otro: string): boolean {
  return compacto(uno) === compacto(otro);
}

function esElMismoDato(uno: string, otro: string): boolean {
  const a = compacto(uno).toLowerCase();
  const b = compacto(otro).toLowerCase();
  if (a === b) {
    return true;
  }
  if (Number.isFinite(numeroDe(a)) && Number.isFinite(numeroDe(b))) {
    return numeroDe(a) === numeroDe(b);
  }
  return (
    SOLO_DE_TELEFONO.test(a) &&
    SOLO_DE_TELEFONO.test(b) &&
    a.replace(NO_DIGITOS, "") === b.replace(NO_DIGITOS, "")
  );
}

function agrupar<D>(campos: readonly (keyof D)[], dependientes: GruposDeCampos<D>): (keyof D)[][] {
  return dependientes.reduce<(keyof D)[][]>(
    (grupos, unidos) => {
      const tocados = grupos.filter((grupo) => grupo.some((campo) => unidos.includes(campo)));
      return [...grupos.filter((grupo) => !tocados.includes(grupo)), tocados.flat()];
    },
    campos.map((campo) => [campo]),
  );
}

export function ponerCamposAlDia<D extends Record<string, string>>(
  enPantalla: D,
  conocidos: D,
  guardados: D,
  dependientes: GruposDeCampos<D>,
  conflictosPrevios: readonly (keyof D)[],
): CamposAlDia<D> {
  const campos = Object.keys(guardados) as (keyof D)[];
  const sinGuardar = (campo: keyof D) => !mismoTexto(enPantalla[campo], conocidos[campo]);
  const cambioEnElServidor = (campo: keyof D) => guardados[campo] !== conocidos[campo];
  const coincide = (campo: keyof D) => esElMismoDato(enPantalla[campo], guardados[campo]);

  const editadosQueCambiaron = campos.filter((campo) => sinGuardar(campo) && cambioEnElServidor(campo));
  const loGuardoEstaPagina =
    editadosQueCambiaron.some(coincide) &&
    editadosQueCambiaron.every((campo) => coincide(campo) || guardados[campo] === "");

  const valores = { ...guardados };
  const enConflicto: (keyof D)[] = [];

  for (const grupo of agrupar(campos, dependientes)) {
    if (loGuardoEstaPagina) {
      for (const campo of grupo) {
        if (sinGuardar(campo) && !cambioEnElServidor(campo)) {
          valores[campo] = enPantalla[campo];
        }
      }
      continue;
    }
    if (!grupo.some(sinGuardar) || grupo.every(coincide)) {
      continue;
    }
    for (const campo of grupo) {
      valores[campo] = enPantalla[campo];
    }
    if (grupo.some((campo) => conflictosPrevios.includes(campo) || (cambioEnElServidor(campo) && !coincide(campo)))) {
      enConflicto.push(...grupo);
    }
  }

  return { valores, enConflicto };
}
