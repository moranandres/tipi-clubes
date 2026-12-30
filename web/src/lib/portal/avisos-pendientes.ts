const SIN_AVISOS: readonly string[] = [];
const pendientes = new Map<string, readonly string[]>();
const oyentes = new Set<() => void>();

function notificar() {
  oyentes.forEach((oyente) => oyente());
}

export function dejarAvisos(destino: string, avisos: readonly string[]) {
  if (avisos.length > 0) {
    pendientes.set(destino, avisos);
    notificar();
  }
}

export function avisosPara(destino: string): readonly string[] {
  return pendientes.get(destino) ?? SIN_AVISOS;
}

export function olvidarAvisos(destino: string) {
  if (pendientes.delete(destino)) {
    notificar();
  }
}

export function sinAvisos(): readonly string[] {
  return SIN_AVISOS;
}

export function escucharAvisos(oyente: () => void): () => void {
  oyentes.add(oyente);
  return () => {
    oyentes.delete(oyente);
  };
}
