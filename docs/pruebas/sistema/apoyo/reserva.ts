export const RESERVADO = "(reservado)";

const CAMPOS_RESERVADOS = /password|contrase|clave|token|authorization|cookie|secret|codigoderecuperacion/i;
const TOKEN_FIRMADO = /eyJ[\w-]+(?:\.[\w-]+){0,2}/g;
const CREDENCIAL_EN_CABECERA = /Bearer\s+[^\s"',]+/gi;
const ENLACE_DE_RECUPERACION = /https?:\/\/[^\s"'<>]*\/restablecer[#?][^\s"'<>]*/gi;
const TOKEN_EN_ENLACE = /([#?&]token=)[\w.~%-]+/gi;
const COLORES_DE_CONSOLA = /\u001b\[[0-9;]*m/g;
const LARGO_MINIMO = 8;

const valores = new Set<string>();

export function reservar(...secretos: (string | undefined)[]): void {
  for (const secreto of secretos) {
    if (secreto && secreto.length >= LARGO_MINIMO) {
      valores.add(secreto);
    }
  }
}

export function limpiarTexto(texto: string): string {
  let limpio = texto.replace(COLORES_DE_CONSOLA, "");
  for (const valor of valores) {
    limpio = limpio.replaceAll(valor, RESERVADO);
  }
  return limpio
    .replace(TOKEN_FIRMADO, RESERVADO)
    .replace(CREDENCIAL_EN_CABECERA, RESERVADO)
    .replace(ENLACE_DE_RECUPERACION, RESERVADO)
    .replace(TOKEN_EN_ENLACE, RESERVADO);
}

export function limpiar(valor: unknown): unknown {
  if (typeof valor === "string") {
    return limpiarTexto(valor);
  }
  if (Array.isArray(valor)) {
    return valor.map(limpiar);
  }
  if (valor !== null && typeof valor === "object") {
    return Object.fromEntries(
      Object.entries(valor).map(([campo, contenido]) => [
        campo,
        typeof contenido === "string" && CAMPOS_RESERVADOS.test(campo) ? RESERVADO : limpiar(contenido),
      ]),
    );
  }
  return valor;
}
