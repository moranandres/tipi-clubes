[CmdletBinding(DefaultParameterSetName = 'Local')]
param(
    [Parameter(Position = 0)]
    [ValidateSet('verificar', 'restaurar', 'ayuda')]
    [string]$Modo,

    [Parameter(ParameterSetName = 'Compose')]
    [switch]$Compose,

    [string]$Archivo,

    [string]$Base,
    [string]$Confirmar,
    [Parameter(ParameterSetName = 'Local')]
    [string]$ArchivosDestino,
    [Parameter(ParameterSetName = 'Local')]
    [string]$Servidor = 'localhost',
    [Parameter(ParameterSetName = 'Local')]
    [ValidateRange(1, 65535)]
    [int]$Puerto = 5432,
    [string]$Usuario = 'postgres',
    [Parameter(ParameterSetName = 'Local')]
    [string]$PgRestore,
    [Parameter(ParameterSetName = 'Local')]
    [string]$Jar
)

$ErrorActionPreference = 'Stop'
$PSNativeCommandArgumentPassing = 'Legacy'
$ClasePrincipal = 'ec.edu.ups.tipi.respaldos.restauracion.RestauradorRespaldo'
$Lanzador = 'org.springframework.boot.loader.launch.PropertiesLauncher'
$RaizRepositorio = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$ArchivoCompose = Join-Path $RaizRepositorio 'docker-compose.prod.yml'
$RespaldosLectura = '/var/lib/tipi/respaldos-lectura'
$ArchivosCompose = '/var/lib/tipi/archivos'
$ScriptInterno = @(
    'if [ "$1" = restaurar ] && [ -z "${TIPI_USUARIO_DESTINO:-}" ]; then TIPI_USUARIO_DESTINO="$SPRING_DATASOURCE_USERNAME"; fi',
    'export PGPASSWORD="${PGPASSWORD:-$SPRING_DATASOURCE_PASSWORD}"',
    'if [ "$1" = restaurar ]; then set -- "$@" --usuario "$TIPI_USUARIO_DESTINO"; fi',
    ('exec java -cp /app/aplicacion.jar -Dloader.main=' + $ClasePrincipal + ' ' + $Lanzador + ' "$@"')
) -join "`n"

function Show-UsoRespaldo {
    $lineas = @(
        'Uso:',
        '  Despliegue con Docker Compose (docker-compose.prod.yml), desde cualquier carpeta:',
        '    herramientas\respaldos\restaurar.ps1 verificar -Compose -Archivo tipi-respaldo-AAAAMMDD-HHmmss.tipibak',
        '    herramientas\respaldos\restaurar.ps1 restaurar -Compose -Archivo tipi-respaldo-AAAAMMDD-HHmmss.tipibak',
        '        -Base tipi_clubes -Confirmar tipi_clubes [-Usuario tipi]',
        '',
        '  PostgreSQL y carpeta de este equipo (sin -Compose):',
        '    herramientas\respaldos\restaurar.ps1 verificar -Archivo C:\ruta\tipi-respaldo-AAAAMMDD-HHmmss.tipibak [-Jar ruta]',
        '    herramientas\respaldos\restaurar.ps1 restaurar -Archivo C:\ruta\tipi-respaldo-AAAAMMDD-HHmmss.tipibak',
        '        -Base BASE -Confirmar BASE -ArchivosDestino CARPETA [-Servidor localhost] [-Puerto 5432]',
        '        [-Usuario postgres] [-PgRestore ruta] [-Jar ruta]',
        '',
        'Con -Compose, -Archivo es solo el nombre de un .tipibak del volumen tipi_respaldos del proyecto, que se monta',
        'solo en lectura. La restauración usa el servicio db y el volumen tipi_archivos, que deben estar vacíos, con el',
        'backend detenido y db en ejecución. RESPALDO_CLAVE y POSTGRES_PASSWORD salen del .env de Compose: nunca se',
        'piden ni se pasan como argumento. Se respetan COMPOSE_PROJECT_NAME y COMPOSE_ENV_FILES. No acepta -Servidor,',
        '-Puerto, -ArchivosDestino, -PgRestore ni -Jar: el host es db, el puerto 5432 y el destino /var/lib/tipi/archivos.',
        '',
        'Sin -Compose usa el jar de backend\target, java y pg_restore de este equipo; si RESPALDO_CLAVE o PGPASSWORD no',
        'están definidas en la sesión, las pide sin mostrarlas.',
        '',
        'Códigos de salida: 0 correcto, 1 respaldo inválido, 2 uso incorrecto, 3 destino no vacío o rechazado,',
        '4 fallo de pg_restore o de la comprobación posterior.',
        'Este script no detiene, no borra ni crea servicios, volúmenes ni bases de datos.'
    )
    foreach ($linea in $lineas) {
        Write-Host $linea
    }
}

function Stop-Respaldo {
    param([int]$Codigo, [string[]]$Lineas)
    foreach ($linea in $Lineas) {
        Write-Host $linea -ForegroundColor Red
    }
    exit $Codigo
}

function ConvertTo-ArgumentoNativo {
    param([string]$Valor)
    $escapado = $Valor -replace '(\\*)"', '$1$1\"'
    if ($escapado -match '\s') {
        $escapado = $escapado -replace '(\\+)$', '$1$1'
    }
    return $escapado
}

function Resolve-JarRespaldo {
    param([string]$Indicado)
    if ($Indicado) {
        if (-not (Test-Path -LiteralPath $Indicado -PathType Leaf)) {
            throw "No existe el jar indicado en -Jar: $Indicado"
        }
        return (Resolve-Path -LiteralPath $Indicado).Path
    }
    $objetivo = Join-Path $RaizRepositorio 'backend\target'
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

function Get-ServiciosActivosCompose {
    param([string]$Docker)
    $salida = @(& $Docker compose -f (ConvertTo-ArgumentoNativo $ArchivoCompose) ps --status running --services 2>$null)
    return @($salida | ForEach-Object { "$_".Trim() } | Where-Object { $_ })
}

function Get-ArgumentosCompose {
    $comandoParada = 'docker compose -f docker-compose.prod.yml stop backend web'
    $comandoBase = 'docker compose -f docker-compose.prod.yml up -d db'
    $desdeRaiz = "(desde la carpeta $RaizRepositorio)"
    $listado = 'docker compose -f docker-compose.prod.yml run --rm --no-deps -T --entrypoint ls backend -l /var/lib/tipi/respaldos'
    if (-not $Archivo -or $Archivo.Contains('\') -or $Archivo.Contains('/') -or $Archivo.StartsWith('.') -or $Archivo.Contains('"')) {
        Stop-Respaldo -Codigo 2 -Lineas @(
            'Con -Compose, indique en -Archivo solo el nombre de un .tipibak del volumen tipi_respaldos, sin carpetas,',
            'sin \ ni / y sin punto inicial; por ejemplo: -Archivo tipi-respaldo-20261213-023000.tipibak',
            "Para ver los respaldos del volumen: $listado $desdeRaiz")
    }
    if ($Modo -eq 'restaurar' -and (-not $Base -or -not $Confirmar)) {
        Stop-Respaldo -Codigo 2 -Lineas @('La restauración exige -Base y -Confirmar con el mismo nombre de base.')
    }
    foreach ($valor in @($Base, $Confirmar, $Usuario)) {
        if ($valor -and $valor.Contains('"')) {
            Stop-Respaldo -Codigo 2 -Lineas @('-Base, -Confirmar y -Usuario no pueden contener comillas dobles.')
        }
    }

    $docker = @(Get-Command docker -CommandType Application -ErrorAction SilentlyContinue)
    if ($docker.Count -eq 0) {
        Stop-Respaldo -Codigo 2 -Lineas @('No se encontró docker. Instale Docker Desktop con Docker Compose v2 o abra una consola',
            'donde el comando docker funcione, y vuelva a ejecutar este script.')
    }
    $ejecutable = $docker[0].Source
    $versionCompose = "$(& $ejecutable compose version --short 2>$null)".Trim()
    $mayorCompose = 0
    if ($LASTEXITCODE -ne 0 -or -not [int]::TryParse(($versionCompose -replace '^v', '' -replace '\..*$', ''), [ref]$mayorCompose) -or $mayorCompose -lt 2) {
        Stop-Respaldo -Codigo 2 -Lineas @('docker compose (Docker Compose v2 o posterior) no está disponible. Actualice Docker Desktop',
            'o instale el complemento de Compose, y vuelva a ejecutar este script.')
    }
    $null = & $ejecutable info --format '{{.ServerVersion}}' 2>$null
    if ($LASTEXITCODE -ne 0) {
        Stop-Respaldo -Codigo 2 -Lineas @('El motor de Docker no responde. Inicie Docker Desktop, espere a que indique que está en',
            'ejecución y vuelva a ejecutar este script. No se tocó nada.')
    }
    & $ejecutable compose -f (ConvertTo-ArgumentoNativo $ArchivoCompose) config -q 2>&1 | ForEach-Object {
        [Console]::Error.WriteLine("$_")
    }
    if ($LASTEXITCODE -ne 0) {
        Stop-Respaldo -Codigo 2 -Lineas @("Docker Compose no pudo leer docker-compose.prod.yml con el .env de $RaizRepositorio",
            '(o el de COMPOSE_ENV_FILES); corríjalo y vuelva a intentarlo.')
    }

    if ($Modo -eq 'restaurar') {
        $activos = Get-ServiciosActivosCompose -Docker $ejecutable
        if ($activos -contains 'backend') {
            Stop-Respaldo -Codigo 3 -Lineas @('El servicio backend está en ejecución y usaría la base destino. Deténgalo usted con:',
                "  $comandoParada",
                "  $desdeRaiz",
                'y vuelva a ejecutar este script. No se tocó nada.')
        }
        if ($activos -notcontains 'db') {
            Stop-Respaldo -Codigo 3 -Lineas @('El servicio db no está en ejecución. Levante solo la base con:',
                "  $comandoBase",
                "  $desdeRaiz",
                'y vuelva a ejecutar este script. No se tocó nada.')
        }
    }

    foreach ($variable in @('RESPALDO_CLAVE', 'POSTGRES_PASSWORD')) {
        if ([Environment]::GetEnvironmentVariable($variable)) {
            Write-Host "Aviso: $variable está definida en esta sesión; Docker Compose usa ese valor en lugar del del .env." -ForegroundColor Yellow
        }
    }

    $argumentos = @('compose', '-f', $ArchivoCompose, 'run', '--rm', '--no-deps', '-T')
    if ($Modo -eq 'restaurar' -and $UsuarioIndicado -and $Usuario) {
        $argumentos += @('-e', "TIPI_USUARIO_DESTINO=$Usuario")
    }
    $argumentos += @('-v', "tipi_respaldos:${RespaldosLectura}:ro", '--entrypoint', 'sh', 'backend', '-c', $ScriptInterno,
        'restauracion', $Modo, '--archivo', "$RespaldosLectura/$Archivo")
    if ($Modo -eq 'restaurar') {
        $argumentos += @('--host', 'db', '--puerto', '5432', '--base', $Base, '--archivos-destino', $ArchivosCompose,
            '--confirmar', $Confirmar)
    }
    return @{
        Ejecutable = $ejecutable
        Argumentos = @($argumentos | ForEach-Object { ConvertTo-ArgumentoNativo $_ })
    }
}

if (-not $Modo -or $Modo -eq 'ayuda') {
    Show-UsoRespaldo
    if ($Modo -eq 'ayuda') {
        exit 0
    }
    exit 2
}

$esCompose = $Compose.IsPresent
$UsuarioIndicado = $PSBoundParameters.ContainsKey('Usuario')
if ($esCompose) {
    try {
        $ErrorActionPreference = 'Continue'
        $preparado = Get-ArgumentosCompose
        $ejecutable = $preparado.Ejecutable
        $argumentos = $preparado.Argumentos
        $ErrorActionPreference = 'Stop'
    }
    catch {
        Write-Host $_.Exception.Message -ForegroundColor Red
        exit 2
    }
}
else {
    try {
        if (-not $Archivo) {
            throw 'Indique en -Archivo la ruta del .tipibak. Use -Modo ayuda para ver la sintaxis.'
        }
        $jarRespaldo = Resolve-JarRespaldo -Indicado $Jar
        $ejecutable = Resolve-JavaRespaldo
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
    if (-not $esCompose) {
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
    }
    if ($secretosLeidos) {
        $ErrorActionPreference = 'Continue'
        & $ejecutable @argumentos 2>&1 | ForEach-Object {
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
    if (-not $esCompose) {
        $env:RESPALDO_CLAVE = $claveAnterior
        $env:PGPASSWORD = $contrasenaAnterior
    }
    if ($codificacionAnterior) {
        [Console]::OutputEncoding = $codificacionAnterior
    }
}

if ($codigo -eq 3 -and $Modo -eq 'restaurar') {
    Write-Host ''
    if ($esCompose) {
        Write-Host 'El destino no está vacío o se rechazó. Para restaurar en un servidor nuevo:' -ForegroundColor Yellow
        Write-Host '  1. Use un proyecto de Compose cuyos volúmenes tipi_db y tipi_archivos sean nuevos.' -ForegroundColor Yellow
        Write-Host '  2. Levante solo db y no arranque backend antes de restaurar: Flyway crearía el esquema.' -ForegroundColor Yellow
        Write-Host 'Este script no borra bases ni volúmenes; si decide vaciarlos, hágalo usted.' -ForegroundColor Yellow
    }
    else {
        Write-Host 'El destino no está vacío o se rechazó. Cree una base nueva y vacía con createdb y use una carpeta que no exista.' -ForegroundColor Yellow
        Write-Host 'Este script no borra bases ni carpetas; si decide vaciarlas, hágalo usted.' -ForegroundColor Yellow
    }
}
exit $codigo
