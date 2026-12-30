const oyentes = new Set<() => void>();
let formularios = 0;

function sumar(cantidad: number) {
  formularios += cantidad;
  oyentes.forEach((oyente) => oyente());
}

export function anunciarCambioAjeno(): () => void {
  sumar(1);
  return () => sumar(-1);
}

export function hayCambioAjeno(): boolean {
  return formularios > 0;
}

export function sinCambioAjeno(): boolean {
  return false;
}

export function escucharCambiosAjenos(oyente: () => void): () => void {
  oyentes.add(oyente);
  return () => {
    oyentes.delete(oyente);
  };
}
