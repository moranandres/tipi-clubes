import { ejecutar } from "./contenedores.ts";

const HORAS_ANTERIORES = 24;
const LECTURA = [
  "$ErrorActionPreference = 'Stop'",
  "function Leer($filtro) { try { @(Get-WinEvent -FilterHashtable $filtro | Sort-Object TimeCreated) } catch { if ($_.FullyQualifiedErrorId -notlike 'NoMatchingEventsFound*') { throw } } }",
  "function Milisegundos($fecha) { ([DateTimeOffset]$fecha.ToUniversalTime()).ToUnixTimeMilliseconds() }",
  "$sistema = @{ LogName = 'System'; StartTime = $desde }",
  "Leer ($sistema + @{ ProviderName = 'Microsoft-Windows-Kernel-General'; Id = 1 }) | ForEach-Object { '{0} {1}' -f (Milisegundos $_.Properties[1].Value), (Milisegundos $_.Properties[0].Value) }",
  "$pares = @{ 506 = 507; 13 = 12 }",
  "$inicio = @{}",
  "Leer ($sistema + @{ ProviderName = 'Microsoft-Windows-Kernel-Power', 'Microsoft-Windows-Kernel-General'; Id = 506, 507, 12, 13 }) | ForEach-Object { if ($pares.ContainsKey($_.Id)) { $inicio[$pares[$_.Id]] = $_.TimeCreated } elseif ($inicio[$_.Id]) { '{0} {1}' -f (Milisegundos $inicio[$_.Id]), (Milisegundos $_.TimeCreated); $inicio.Remove($_.Id) } }",
];
const SALTO_MINIMO = 60_000;

export async function estuvoSuspendido(desde: Date, hasta: Date): Promise<boolean> {
  const inicio = new Date(desde.getTime() - HORAS_ANTERIORES * 3_600_000).toISOString();
  const orden = [`$desde = [DateTimeOffset]::Parse('${inicio}').LocalDateTime`, ...LECTURA].join("\n");
  const { codigo, texto, error } = await ejecutar("powershell.exe", ["-NoProfile", "-NonInteractive", "-Command", orden]);
  if (codigo !== 0) {
    throw new Error(`No se pudo leer el registro de suspensiones de Windows. ${error.trim().split(/\r?\n/, 1)[0] ?? ""}`);
  }
  return texto
    .split(/\r?\n/)
    .filter((linea) => linea !== "")
    .map((linea) => linea.split(" ").map(Number))
    .some(([entra = 0, sale = 0]) => sale - entra >= SALTO_MINIMO && entra < hasta.getTime() && sale > desde.getTime());
}
