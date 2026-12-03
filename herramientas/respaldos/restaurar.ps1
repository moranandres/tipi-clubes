[CmdletBinding()]
param(
    [Parameter(Position = 0, Mandatory = $true)]
    [ValidateSet('verificar', 'restaurar')]
    [string]$Modo,

    [Parameter(Mandatory = $true)]
    [string]$Archivo,

    [string]$Base,
    [string]$Confirmar,
    [string]$ArchivosDestino,
    [string]$Servidor = 'localhost',
    [ValidateRange(1, 65535)]
    [int]$Puerto = 5432,
    [string]$Usuario = 'postgres',
    [string]$PgRestore,
    [string]$Jar
)

$ErrorActionPreference = 'Stop'
$ClasePrincipal = 'ec.edu.ups.tipi.respaldos.restauracion.RestauradorRespaldo'
$Lanzador = 'org.springframework.boot.loader.launch.PropertiesLauncher'

function Resolve-JarRespaldo {
    param([string]$Indicado)
    if ($Indicado) {
        if (-not (Test-Path -LiteralPath $Indicado -PathType Leaf)) {
            throw "No existe el jar indicado en -Jar: $Indicado"
        }
        return (Resolve-Path -LiteralPath $Indicado).Path
    }
    $raiz = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
    $objetivo = Join-Path $raiz 'backend\target'
    $candidatos = @(Get-ChildItem -LiteralPath $objetivo -Filter 'tipi-backend-*.jar' -File -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -notlike '*.original' } |
        Sort-Object LastWriteTime -Descending)
    if ($candidatos.Count -eq 0) {
        throw "No se encontró el jar en $objetivo. Constrúyalo con: cd backend; .\mvnw.cmd -DskipTests package"
    }
    return $candidatos[0].FullName
}

function Resolve-JavaRespaldo {
    if ($env:JAVA_HOME) {
        $java = Join-Path $env:JAVA_HOME 'bin\java.exe'
        if (Test-Path -LiteralPath $java -PathType Leaf) {
            return $java
        }
    }
    $comando = Get-Command java -ErrorAction SilentlyContinue
    if (-not $comando) {
        throw 'No se encontró java. Instale Java 17 o defina JAVA_HOME.'
    }
    return $comando.Source
}

function Resolve-PgRestoreRespaldo {
    param([string]$Indicado)
    if ($Indicado) {
        if (-not (Test-Path -LiteralPath $Indicado -PathType Leaf)) {
            throw "No existe pg_restore en la ruta indicada en -PgRestore: $Indicado"
        }
        return (Resolve-Path -LiteralPath $Indicado).Path
    }
    if ($env:RESPALDO_PG_RESTORE) {
        return $env:RESPALDO_PG_RESTORE
    }
    $instalados = @(Get-ChildItem -Path (Join-Path $env:ProgramFiles 'PostgreSQL\*\bin\pg_restore.exe') -File -ErrorAction SilentlyContinue |
        Sort-Object { [int]($_.Directory.Parent.Name -replace '[^0-9].*$', '0') } -Descending)
    if ($instalados.Count -gt 0) {
        return $instalados[0].FullName
    }
    $comando = Get-Command pg_restore -ErrorAction SilentlyContinue
    if ($comando) {
        return $comando.Source
    }
    throw 'No se encontró pg_restore. Indique su ruta con -PgRestore.'
}

function Read-SecretoRespaldo {
    param([string]$Indicacion)
    $seguro = Read-Host -Prompt $Indicacion -AsSecureString
    $puntero = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($seguro)
    try {
        return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($puntero)
    }
    finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($puntero)
        $seguro.Dispose()
    }
}

try {
    $jarRespaldo = Resolve-JarRespaldo -Indicado $Jar
    $java = Resolve-JavaRespaldo
    $argumentos = @('-Dsun.stdout.encoding=UTF-8', '-Dsun.stderr.encoding=UTF-8', '-cp', $jarRespaldo,
        "-Dloader.main=$ClasePrincipal", $Lanzador, $Modo, '--archivo', $Archivo)
    if ($Modo -eq 'restaurar') {
        if (-not $Base -or -not $Confirmar -or -not $ArchivosDestino) {
            Write-Host 'La restauración exige -Base, -Confirmar (igual a -Base) y -ArchivosDestino.' -ForegroundColor Red
            exit 2
        }
        $pgRestoreRespaldo = Resolve-PgRestoreRespaldo -Indicado $PgRestore
        $argumentos += @('--host', $Servidor, '--puerto', "$Puerto", '--usuario', $Usuario, '--base', $Base,
            '--archivos-destino', $ArchivosDestino, '--confirmar', $Confirmar, '--pg-restore', $pgRestoreRespaldo)
    }
}
catch {
    Write-Host $_.Exception.Message -ForegroundColor Red
    exit 2
}

$claveAnterior = $env:RESPALDO_CLAVE
$contrasenaAnterior = $env:PGPASSWORD
$codificacionAnterior = $null
$codigo = 4
try {
    try {
        $codificacionAnterior = [Console]::OutputEncoding
        [Console]::OutputEncoding = New-Object System.Text.UTF8Encoding($false)
    }
    catch {
        $codificacionAnterior = $null
    }
    $secretosLeidos = $true
    try {
        if (-not $env:RESPALDO_CLAVE) {
            $env:RESPALDO_CLAVE = Read-SecretoRespaldo -Indicacion 'Clave del respaldo (Base64)'
        }
        if ($Modo -eq 'restaurar' -and -not $env:PGPASSWORD) {
            $env:PGPASSWORD = Read-SecretoRespaldo -Indicacion "Contraseña de PostgreSQL para $Usuario"
        }
    }
    catch {
        $secretosLeidos = $false
        Write-Host 'No se pudo pedir la clave o la contraseña en esta consola. Defina RESPALDO_CLAVE y PGPASSWORD en la sesión y vuelva a intentarlo.' -ForegroundColor Red
        $codigo = 2
    }
    if ($secretosLeidos) {
        $ErrorActionPreference = 'Continue'
        & $java @argumentos 2>&1 | ForEach-Object {
            if ($_ -is [System.Management.Automation.ErrorRecord]) {
                [Console]::Error.WriteLine($_.ToString())
            }
            else {
                Write-Output $_
            }
        }
        $codigo = $LASTEXITCODE
    }
}
finally {
    $env:RESPALDO_CLAVE = $claveAnterior
    $env:PGPASSWORD = $contrasenaAnterior
    if ($codificacionAnterior) {
        [Console]::OutputEncoding = $codificacionAnterior
    }
}

if ($codigo -eq 3 -and $Modo -eq 'restaurar') {
    Write-Host ''
    Write-Host 'El destino no está vacío o se rechazó. Cree una base nueva y vacía con createdb y use una carpeta que no exista.' -ForegroundColor Yellow
    Write-Host 'Este script no borra bases ni carpetas; si decide vaciarlas, hágalo usted.' -ForegroundColor Yellow
}
exit $codigo
