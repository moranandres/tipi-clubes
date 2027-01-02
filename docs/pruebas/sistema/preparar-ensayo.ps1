[CmdletBinding()]
param(
    [Parameter(Position = 0)]
    [ValidateSet('montar', 'estado', 'restablecer', 'retirar', 'ayuda')]
    [string]$Modo,

    [string]$Carpeta = (Join-Path ([IO.Path]::GetTempPath()) 'tipi-ensayo'),
    [string]$Proyecto = 'tipi-ensayo',
    [int]$PuertoHttps = 8443,
    [int]$PuertoHttp = 8088,
    [int]$PuertoApi = 18080,
    [int]$PuertoBuzon = 18025,
    [string]$Version,
    [string]$Commit,
    [switch]$Vacio
)

$ErrorActionPreference = 'Stop'
$PSNativeCommandArgumentPassing = 'Legacy'
$CarpetaPrincipal = $Carpeta
$ProyectoPrincipal = $Proyecto
$Servicios = @('db', 'backend', 'web', 'proxy', 'correo')
$CronDeAvisos = '0 0 8 * * *'
$ModoVacio = ''
if ($Vacio) {
    $Carpeta = Join-Path $Carpeta 'vacio'
    $Proyecto = "$Proyecto-vacio"
    $PuertoHttps += 100
    $PuertoHttp += 100
    $PuertoApi += 100
    $PuertoBuzon += 100
    $Servicios = @('db', 'backend', 'correo')
    $CronDeAvisos = '0 * * * * *'
    $ModoVacio = ' -Vacio'
}
$VersionPedida = $Version
$CommitPedido = $Commit
$Etiqueta = 'v1.3.0'
$Version = '1.3.0'
$Commit = '8c4b723056cae061f5bb872b1f41582d7f5336bc'
$VersionImagenes = $Commit.Substring(0, 7)
$VersionFlyway = ''
$Base = 'tipi_ensayo'
$UsuarioBase = 'tipi'
$Sitio = "localhost:$PuertoHttps"
$Portal = "https://$Sitio"
$Api = "http://127.0.0.1:$PuertoApi"
$Puertos = @($PuertoHttps, $PuertoHttp, $PuertoApi, $PuertoBuzon)
$DominioCorreo = 'practica.tipi.test'
$ServidorCorreo = 'smtp.tipi-ensayo.test'
$ImagenCorreo = 'axllent/mailpit:v1.34.1@sha256:1c0beb8db617aa61841cfcbb166529a6c246f606059038e3b0bf08d609fbfb3d'
$Periodo = 'Período de práctica SUS'
$RaizRepositorio = Split-Path -Parent (Split-Path -Parent (Split-Path -Parent $PSScriptRoot))
$ArchivoCompose = Join-Path $RaizRepositorio 'docker-compose.prod.yml'
$ArchivoCarga = Join-Path $RaizRepositorio 'docs\pruebas\datos_prueba_sus.sql'
$ArchivoPersonas = Join-Path $PSScriptRoot 'personas.json'
$ArchivoEntorno = Join-Path $Carpeta '.env'
$ArchivoComplemento = Join-Path $Carpeta 'complemento.yml'
$ArchivoCuentas = Join-Path $Carpeta 'cuentas.json'
$CarpetaCertificados = Join-Path $Carpeta 'certificados'
$CarpetaFuente = Join-Path $Carpeta 'fuente'
$Codificacion = New-Object System.Text.UTF8Encoding($false)
$VariablesDelEntorno = @('TIPI_VERSION', 'POSTGRES_DB', 'POSTGRES_USER', 'POSTGRES_PASSWORD', 'JWT_SECRET',
    'JWT_EXPIRATION_MINUTES', 'FRONTEND_BASE_URL', 'CORS_ALLOWED_ORIGINS', 'ADMIN_INITIAL_PASSWORD', 'MAIL_HOST',
    'MAIL_PORT', 'MAIL_USERNAME', 'MAIL_PASSWORD', 'MAIL_SMTP_AUTH', 'MAIL_STARTTLS', 'MAIL_SSL',
    'MAIL_TIEMPO_ESPERA_MS', 'MAIL_FROM', 'TIPI_CORREO_AVISOS', 'AVISO_RESPALDOS_CRON', 'RESPALDO_CLAVE',
    'RESPALDO_CRON', 'RESPALDO_RETENCION_DIAS', 'SESION_COOKIE_SEGURA', 'TIPI_SITIO', 'TIPI_CORREO_ACME',
    'TIPI_PUERTO_HTTP', 'TIPI_PUERTO_HTTPS', 'TIPI_PROXIES_INTERNOS', 'COMPOSE_FILE', 'COMPOSE_PROJECT_NAME',
    'COMPOSE_ENV_FILES')

function Show-UsoEnsayo {
    $lineas = @(
        'Uso, desde cualquier carpeta:',
        '  docs\pruebas\sistema\preparar-ensayo.ps1 montar       [-Vacio] [-Carpeta ruta] [-Version x.y.z -Commit commit]',
        '  docs\pruebas\sistema\preparar-ensayo.ps1 estado       [-Vacio] [-Carpeta ruta]',
        '  docs\pruebas\sistema\preparar-ensayo.ps1 restablecer  [-Vacio] [-Carpeta ruta]',
        '  docs\pruebas\sistema\preparar-ensayo.ps1 retirar      [-Vacio] [-Carpeta ruta]',
        '',
        "Monta un ensayo desechable de la versión $Version ($VersionImagenes) con docker-compose.prod.yml, en el proyecto de",
        "Compose $Proyecto y con su propia base, $Base. Usa los puertos locales $($Puertos -join ', ').",
        'La carpeta del ensayo queda fuera del repositorio (por defecto, tipi-ensayo dentro de la carpeta temporal) y guarda',
        'el .env, el complemento de Compose, el certificado del correo y cuentas.json. Las claves son al azar, están solo en',
        'esos archivos y nunca se muestran.',
        '',
        'montar sobre un ensayo que ya funciona solo informa su estado. restablecer vuelve a iniciar los contenedores con',
        'su configuración original, sin tocar los datos. retirar borra los contenedores, los volúmenes, la red y los',
        'archivos del ensayo, y también los del ensayo vacío: las imágenes y las evidencias se conservan.',
        '',
        '-Version y -Commit van juntos y montan otra versión: las imágenes se construyen desde ese commit de este',
        'repositorio, sin necesidad de una etiqueta, y llevan como nombre sus siete primeros caracteres. cuentas.json guarda',
        'la versión y el commit, y los demás modos los toman de ahí.',
        '',
        '-Vacio usa otro ensayo, sin datos ni portal, con el proyecto y la carpeta terminados en vacio y los puertos cien',
        'números más arriba. Revisa cada minuto si falta un respaldo. Lo usa un solo caso, que lo monta y lo retira.',
        '-Proyecto, -PuertoHttps, -PuertoHttp, -PuertoApi y -PuertoBuzon cambian los valores del ensayo principal.',
        '',
        'Códigos de salida: 0 correcto, 2 uso incorrecto o falta un requisito, 3 hay un ensayo incompleto, 4 falló el montaje.'
    )
    foreach ($linea in $lineas) {
        Write-Host $linea
    }
}

function Stop-Ensayo {
    param([int]$Codigo, [string[]]$Lineas)
    foreach ($linea in $Lineas) {
        Write-Host $linea -ForegroundColor Red
    }
    exit $Codigo
}

function Write-Paso {
    param([string]$Texto)
    Write-Host ("[{0}] {1}" -f (Get-Date -Format 'HH:mm:ss'), $Texto)
}

function Invoke-Docker {
    param([string[]]$Argumentos, [switch]$Mostrar)
    $anterior = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $salida = @(& docker @Argumentos 2>&1 | ForEach-Object {
                $linea = "$_"
                if ($Mostrar) {
                    Write-Host "  $linea"
                }
                $linea
            })
        $codigo = $LASTEXITCODE
    }
    finally {
        $ErrorActionPreference = $anterior
    }
    return @{ Codigo = $codigo; Salida = $salida }
}

function Invoke-Compose {
    param([string[]]$Argumentos, [switch]$Mostrar)
    $base = @('compose', '-p', $Proyecto, '--project-directory', $RaizRepositorio, '--env-file', $ArchivoEntorno,
        '-f', $ArchivoCompose, '-f', $ArchivoComplemento)
    return Invoke-Docker -Argumentos ($base + $Argumentos) -Mostrar:$Mostrar
}

function Assert-Requisitos {
    if (-not (Get-Command docker -CommandType Application -ErrorAction SilentlyContinue)) {
        Stop-Ensayo -Codigo 2 -Lineas @('No se encontró docker. Instale Docker Desktop y vuelva a ejecutar este script.')
    }
    if ((Invoke-Docker -Argumentos @('info', '--format', '{{.ServerVersion}}')).Codigo -ne 0) {
        Stop-Ensayo -Codigo 2 -Lineas @('El motor de Docker no responde. Inicie Docker Desktop y vuelva a ejecutar este script.')
    }
    $completa = [IO.Path]::GetFullPath($Carpeta).TrimEnd('\') + '\'
    $repositorio = [IO.Path]::GetFullPath($RaizRepositorio).TrimEnd('\') + '\'
    if ($completa.StartsWith($repositorio, [StringComparison]::OrdinalIgnoreCase)) {
        Stop-Ensayo -Codigo 2 -Lineas @('La carpeta del ensayo guarda claves y no puede estar dentro del repositorio.')
    }
}

function Set-VersionPedida {
    if (-not $VersionPedida -and -not $CommitPedido) {
        return
    }
    if ($Modo -ne 'montar') {
        Stop-Ensayo -Codigo 2 -Lineas @('-Version y -Commit solo se usan con el modo montar; los demás leen cuentas.json.')
    }
    if ($VersionPedida -notmatch '^\d+\.\d+\.\d+$' -or $CommitPedido -notmatch '^[0-9a-fA-F]{7,40}$') {
        Stop-Ensayo -Codigo 2 -Lineas @('Indique las dos: -Version con tres números, como 1.3.1, y -Commit con 7 a 40 caracteres del commit.')
    }
    $anterior = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    $completo = "$(& git -C $RaizRepositorio rev-parse --verify --quiet "$CommitPedido^{commit}" 2>$null)".Trim()
    $ErrorActionPreference = $anterior
    if (-not $completo) {
        Stop-Ensayo -Codigo 2 -Lineas @("El commit $CommitPedido no está en este repositorio. Ejecute git fetch origin y vuelva a intentarlo.")
    }
    $script:Etiqueta = ''
    $script:Version = $VersionPedida
    $script:Commit = $completo
    $script:VersionImagenes = $completo.Substring(0, 7)
}

function Get-VersionFlywayDelCommit {
    param([string]$Repositorio, [string]$CommitDeLaVersion)
    $anterior = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    $archivos = @(& git -C $Repositorio ls-tree -r --name-only $CommitDeLaVersion -- backend/src/main/resources/db/migration 2>$null)
    $ErrorActionPreference = $anterior
    $numeros = @($archivos | Where-Object { $_ -match '/V(\d+)__[^/]+\.sql$' } | ForEach-Object { [int]$Matches[1] })
    if ($numeros.Count -eq 0) {
        Stop-Ensayo -Codigo 2 -Lineas @("No se pudieron leer las migraciones del commit $CommitDeLaVersion. Ejecute git fetch --tags origin y vuelva a intentarlo.")
    }
    return "$(($numeros | Measure-Object -Maximum).Maximum)"
}

function Get-VersionMontada {
    if (-not (Test-Path -LiteralPath $ArchivoCuentas)) {
        return $null
    }
    $montada = [IO.File]::ReadAllText($ArchivoCuentas, $Codificacion) | ConvertFrom-Json
    return @{ Version = $montada.version; Commit = $montada.commit; Imagenes = $montada.commit.Substring(0, 7) }
}

function Set-VersionMontada {
    $montada = Get-VersionMontada
    if ($montada) {
        $script:Version = $montada.Version
        $script:Commit = $montada.Commit
        $script:VersionImagenes = $montada.Imagenes
    }
}

function Get-RecursosEnsayo {
    $filtro = "label=com.docker.compose.project=$Proyecto"
    return @{
        Contenedores = @((Invoke-Docker -Argumentos @('ps', '-aq', '--filter', $filtro)).Salida | Where-Object { $_ })
        Volumenes = @((Invoke-Docker -Argumentos @('volume', 'ls', '-q', '--filter', $filtro)).Salida | Where-Object { $_ })
        Redes = @((Invoke-Docker -Argumentos @('network', 'ls', '-q', '--filter', $filtro)).Salida | Where-Object { $_ })
    }
}

function Test-ApiEnsayo {
    try {
        $null = Invoke-WebRequest -Uri "$Api/api/auth/me" -UseBasicParsing -TimeoutSec 5
        return $false
    }
    catch {
        return [int]$_.Exception.Response.StatusCode -eq 401
    }
}

function Get-FlywayEnsayo {
    $consulta = 'select version from flyway_schema_history where success and version is not null order by installed_rank desc limit 1'
    $resultado = Invoke-Compose -Argumentos @('exec', '-T', 'db', 'psql', '-U', $UsuarioBase, '-d', $Base, '-At', '-c', $consulta)
    if ($resultado.Codigo -ne 0) {
        return ''
    }
    return "$($resultado.Salida | Select-Object -Last 1)".Trim()
}

function Show-EstadoEnsayo {
    $recursos = Get-RecursosEnsayo
    $completo = $true
    Write-Host "Ensayo de la versión $Version ($VersionImagenes), proyecto de Compose $Proyecto"
    Write-Host "  Carpeta: $Carpeta"
    if ($recursos.Contenedores.Count -eq 0) {
        Write-Host '  Contenedores: ninguno. El ensayo no está montado.'
        if ($recursos.Volumenes.Count -gt 0 -or $recursos.Redes.Count -gt 0) {
            Write-Host '  Quedan volúmenes o redes de un montaje anterior. Retírelos con el modo retirar.' -ForegroundColor Yellow
        }
        return $false
    }
    $filas = (Invoke-Docker -Argumentos @('ps', '-a', '--filter', "label=com.docker.compose.project=$Proyecto", '--format',
            '{{.Names}}: {{.Status}}')).Salida
    foreach ($fila in ($filas | Sort-Object)) {
        Write-Host "  $fila"
        if ($fila -notmatch ': Up ') {
            $completo = $false
        }
    }
    if ($recursos.Contenedores.Count -ne $Servicios.Count) {
        $completo = $false
    }
    if (Test-ApiEnsayo) {
        Write-Host "  API: responde en $Api"
    }
    else {
        Write-Host "  API: no responde en $Api" -ForegroundColor Yellow
        $completo = $false
    }
    if ($Servicios -contains 'proxy') {
        Write-Host "  Portal: $Portal"
    }
    Write-Host "  Buzón de pruebas: http://127.0.0.1:$PuertoBuzon"
    if ((Test-Path -LiteralPath $ArchivoEntorno) -and (Test-Path -LiteralPath $ArchivoComplemento)) {
        $flyway = Get-FlywayEnsayo
        Write-Host "  Base: $Base, migración V$flyway"
        if ($flyway -ne $VersionFlyway) {
            $completo = $false
        }
    }
    else {
        Write-Host '  Faltan el .env o el complemento de Compose del ensayo.' -ForegroundColor Yellow
        $completo = $false
    }
    if (Test-Path -LiteralPath $ArchivoCuentas) {
        $cuentas = [IO.File]::ReadAllText($ArchivoCuentas, $Codificacion) | ConvertFrom-Json
        Write-Host "  Cuentas: $(@($cuentas.cuentas.PSObject.Properties).Count), en $ArchivoCuentas"
    }
    else {
        Write-Host '  Cuentas: falta cuentas.json.' -ForegroundColor Yellow
        $completo = $false
    }
    return $completo
}

function New-BytesAlAzar {
    param([int]$Cantidad)
    $bytes = New-Object byte[] $Cantidad
    $generador = [Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $generador.GetBytes($bytes)
    }
    finally {
        $generador.Dispose()
    }
    return , $bytes
}

function New-ClaveAlAzar {
    $letras = 'abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789'
    do {
        $clave = -join ((New-BytesAlAzar 24) | ForEach-Object { $letras[$_ % $letras.Length] })
    } until ($clave -cmatch '[a-z]' -and $clave -cmatch '[A-Z]' -and $clave -match '[0-9]')
    return $clave
}

function ConvertTo-Pem {
    param([byte[]]$Bytes, [string]$Tipo)
    $texto = [Convert]::ToBase64String($Bytes, [Base64FormattingOptions]::InsertLineBreaks) -replace "`r`n", "`n"
    return "-----BEGIN $Tipo-----`n$texto`n-----END $Tipo-----`n"
}

function New-CertificadoCorreo {
    $null = New-Item -ItemType Directory -Path $CarpetaCertificados -Force
    $parametros = New-Object Security.Cryptography.CngKeyCreationParameters
    $parametros.ExportPolicy = [Security.Cryptography.CngExportPolicies]::AllowPlaintextExport
    $longitud = New-Object Security.Cryptography.CngProperty('Length', [BitConverter]::GetBytes(2048),
        [Security.Cryptography.CngPropertyOptions]::None)
    $parametros.Parameters.Add($longitud)
    $clave = [Security.Cryptography.CngKey]::Create([Security.Cryptography.CngAlgorithm]::Rsa, [NullString]::Value, $parametros)
    $rsa = New-Object Security.Cryptography.RSACng($clave)
    try {
        $solicitud = New-Object Security.Cryptography.X509Certificates.CertificateRequest("CN=$ServidorCorreo", $rsa,
            [Security.Cryptography.HashAlgorithmName]::SHA256, [Security.Cryptography.RSASignaturePadding]::Pkcs1)
        $nombres = New-Object Security.Cryptography.X509Certificates.SubjectAlternativeNameBuilder
        $nombres.AddDnsName($ServidorCorreo)
        $solicitud.CertificateExtensions.Add($nombres.Build())
        $certificado = $solicitud.CreateSelfSigned([DateTimeOffset]::UtcNow.AddDays(-1), [DateTimeOffset]::UtcNow.AddDays(60))
        $publico = $certificado.Export([Security.Cryptography.X509Certificates.X509ContentType]::Cert)
        $privado = $clave.Export([Security.Cryptography.CngKeyBlobFormat]::Pkcs8PrivateBlob)
        [IO.File]::WriteAllText((Join-Path $CarpetaCertificados 'correo.crt'), (ConvertTo-Pem $publico 'CERTIFICATE'), $Codificacion)
        [IO.File]::WriteAllText((Join-Path $CarpetaCertificados 'correo.key'), (ConvertTo-Pem $privado 'PRIVATE KEY'), $Codificacion)
        $certificado.Dispose()
    }
    finally {
        $rsa.Dispose()
        $clave.Dispose()
    }
}

function New-ArchivosEnsayo {
    param([string]$ClaveInicial)
    $entorno = @(
        "TIPI_VERSION=$VersionImagenes",
        "POSTGRES_DB=$Base",
        "POSTGRES_USER=$UsuarioBase",
        "POSTGRES_PASSWORD=$(New-ClaveAlAzar)",
        "JWT_SECRET=$([Convert]::ToBase64String((New-BytesAlAzar 72)))",
        'JWT_EXPIRATION_MINUTES=30',
        "AVISO_RESPALDOS_CRON=$CronDeAvisos",
        "FRONTEND_BASE_URL=$Portal",
        "CORS_ALLOWED_ORIGINS=$Portal",
        "ADMIN_INITIAL_PASSWORD=$ClaveInicial",
        "MAIL_HOST=$ServidorCorreo",
        'MAIL_PORT=1025',
        'MAIL_SMTP_AUTH=false',
        'MAIL_STARTTLS=true',
        'MAIL_SSL=false',
        'MAIL_FROM=no-responder@tipi-ensayo.test',
        "RESPALDO_CLAVE=$([Convert]::ToBase64String((New-BytesAlAzar 32)))",
        'SESION_COOKIE_SEGURA=true',
        "TIPI_SITIO=$Sitio",
        'TIPI_CORREO_ACME=ensayo@tipi-ensayo.test',
        "TIPI_PUERTO_HTTP=$PuertoHttp",
        "TIPI_PUERTO_HTTPS=$PuertoHttps"
    )
    [IO.File]::WriteAllText($ArchivoEntorno, (($entorno -join "`n") + "`n"), $Codificacion)
    $certificados = $CarpetaCertificados.Replace('\', '/')
    $complemento = @(
        'services:',
        '  backend:',
        '    depends_on:',
        '      correo:',
        '        condition: service_started',
        '    environment:',
        "      SPRING_APPLICATION_JSON: '{`"spring.mail.properties.mail.smtp.ssl.trust`":`"$ServidorCorreo`"}'",
        '      SERVER_TOMCAT_ACCESSLOG_ENABLED: "true"',
        '      SERVER_TOMCAT_ACCESSLOG_BUFFERED: "false"',
        '      SERVER_TOMCAT_ACCESSLOG_DIRECTORY: /tmp/accesos',
        "      SERVER_TOMCAT_ACCESSLOG_PATTERN: '%{yyyy-MM-dd HH:mm:ss.SSS}t %m %U %s'",
        '    ports:',
        "      - `"127.0.0.1:${PuertoApi}:8080`"",
        '  correo:',
        "    image: $ImagenCorreo",
        '    restart: unless-stopped',
        '    mem_limit: 128m',
        '    environment:',
        '      MP_SMTP_TLS_CERT: /certificados/correo.crt',
        '      MP_SMTP_TLS_KEY: /certificados/correo.key',
        '      MP_SMTP_REQUIRE_STARTTLS: "true"',
        '    ports:',
        "      - `"127.0.0.1:${PuertoBuzon}:8025`"",
        '    volumes:',
        "      - `"${certificados}:/certificados:ro`"",
        '    networks:',
        '      default:',
        '        aliases:',
        "          - $ServidorCorreo"
    )
    [IO.File]::WriteAllText($ArchivoComplemento, (($complemento -join "`n") + "`n"), $Codificacion)
}

function Test-Imagen {
    param([string]$Imagen)
    return (Invoke-Docker -Argumentos @('image', 'inspect', $Imagen, '--format', '{{.Id}}')).Codigo -eq 0
}

function Initialize-Imagenes {
    if ((Test-Imagen "tipi-backend:$VersionImagenes") -and (Test-Imagen "tipi-web:$VersionImagenes")) {
        Write-Paso "Imágenes $VersionImagenes presentes; no se construye nada."
        return
    }
    $origen = if ($Etiqueta) { $Etiqueta } else { "$VersionImagenes, versión $Version" }
    Write-Paso "Construyendo las imágenes $VersionImagenes desde una copia de $origen. Tarda varios minutos."
    $anterior = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    if ($Etiqueta) {
        & git clone --quiet --no-hardlinks --branch $Etiqueta --depth 1 ([Uri]$RaizRepositorio).AbsoluteUri $CarpetaFuente 2>&1 | Out-Null
    }
    else {
        & git clone --quiet --shared --no-checkout $RaizRepositorio $CarpetaFuente 2>&1 | Out-Null
        & git -C $CarpetaFuente checkout --quiet --detach $Commit 2>&1 | Out-Null
    }
    $commitCopia = "$(& git -C $CarpetaFuente rev-parse HEAD 2>$null)".Trim()
    $ErrorActionPreference = $anterior
    if ($commitCopia -ne $Commit) {
        throw "La copia de $origen no está en el commit $VersionImagenes. Ejecute git fetch --tags y vuelva a intentarlo."
    }
    $construccion = Invoke-Docker -Mostrar -Argumentos @('compose', '-p', $Proyecto, '--env-file', $ArchivoEntorno, '-f',
        (Join-Path $CarpetaFuente 'docker-compose.prod.yml'), 'build', 'backend', 'web')
    if ($construccion.Codigo -ne 0) {
        throw 'Falló la construcción de las imágenes.'
    }
    Remove-Item -LiteralPath $CarpetaFuente -Recurse -Force
}

function New-ClienteHttp {
    Add-Type -AssemblyName System.Net.Http
    $cliente = New-Object System.Net.Http.HttpClient
    $cliente.BaseAddress = [Uri]$Api
    $cliente.Timeout = [TimeSpan]::FromSeconds(60)
    return $cliente
}

function Invoke-ApiEnsayo {
    param([string]$Metodo, [string]$Ruta, $Cuerpo, [string]$Sesion, [string]$Tarea)
    $peticion = New-Object System.Net.Http.HttpRequestMessage((New-Object System.Net.Http.HttpMethod($Metodo)), $Ruta)
    if ($Sesion) {
        $peticion.Headers.Authorization = New-Object System.Net.Http.Headers.AuthenticationHeaderValue('Bearer', $Sesion)
    }
    if ($null -ne $Cuerpo) {
        $peticion.Content = New-Object System.Net.Http.StringContent((ConvertTo-Json $Cuerpo -Depth 6), $Codificacion, 'application/json')
    }
    $respuesta = $ClienteHttp.SendAsync($peticion).GetAwaiter().GetResult()
    $texto = $Codificacion.GetString($respuesta.Content.ReadAsByteArrayAsync().GetAwaiter().GetResult())
    $estado = [int]$respuesta.StatusCode
    if ($estado -ge 400) {
        $detalle = ''
        try {
            $detalle = (ConvertFrom-Json $texto).detail
        }
        catch {
            $detalle = ''
        }
        throw "$Tarea respondió con el código $estado. $detalle"
    }
    if ($texto) {
        return ConvertFrom-Json $texto
    }
    return $null
}

function Open-Sesion {
    param([string]$Usuario, [string]$Clave)
    return (Invoke-ApiEnsayo -Metodo 'POST' -Ruta '/api/auth/login' -Tarea "El ingreso de $Usuario" -Cuerpo @{
            identificador = $Usuario; password = $Clave }).accessToken
}

function Set-ClavePropia {
    param([string]$Usuario, [string]$Actual, [string]$Nueva)
    $sesion = Open-Sesion -Usuario $Usuario -Clave $Actual
    return (Invoke-ApiEnsayo -Metodo 'POST' -Ruta '/api/auth/cambiar-password' -Sesion $sesion -Tarea "El cambio de contraseña de $Usuario" -Cuerpo @{
            passwordActual = $Actual; passwordNueva = $Nueva }).accessToken
}

function Find-Unico {
    param([string]$Ruta, [string]$Busqueda, [string]$Nombre, [string]$Sesion)
    $lista = Invoke-ApiEnsayo -Metodo 'GET' -Ruta ("{0}?q={1}&tamano=100" -f $Ruta, [Uri]::EscapeDataString($Busqueda)) -Sesion $Sesion -Tarea "La búsqueda de $Nombre"
    $encontrados = @($lista.contenido | Where-Object { $_.nombre -eq $Nombre })
    if ($encontrados.Count -ne 1) {
        throw "Se esperaba un registro llamado «$Nombre» y hay $($encontrados.Count)."
    }
    return $encontrados[0]
}

function Write-Cuentas {
    param($Claves)
    $documento = [ordered]@{
        version = $Version
        commit = $Commit
        api = $Api
        portal = $Portal
        buzon = "http://127.0.0.1:$PuertoBuzon"
        base = $Base
        proyecto = $Proyecto
        periodo = $Periodo
        montado = [DateTimeOffset]::Now.ToString('o')
        cuentas = $Claves
    }
    [IO.File]::WriteAllText($ArchivoCuentas, (ConvertTo-Json $documento -Depth 6), $Codificacion)
}

function Initialize-Datos {
    param([string]$ClaveInicial)
    $claves = [ordered]@{}
    $claveAdmin = New-ClaveAlAzar
    $sesionAdmin = Set-ClavePropia -Usuario 'admin' -Actual $ClaveInicial -Nueva $claveAdmin
    if ($Vacio) {
        $claves['admin'] = [ordered]@{ usuario = 'admin'; clave = $claveAdmin; rol = 'ADMIN' }
        Write-Cuentas -Claves $claves
        return
    }

    Write-Paso 'Cargando docs/pruebas/datos_prueba_sus.sql en la base del ensayo.'
    $copia = Invoke-Compose -Argumentos @('cp', $ArchivoCarga, 'db:/tmp/datos_prueba_sus.sql')
    if ($copia.Codigo -ne 0) {
        throw 'No se pudo copiar la carga de datos al contenedor de la base.'
    }
    $carga = Invoke-Compose -Argumentos @('exec', '-T', 'db', 'psql', '-U', $UsuarioBase, '-d', $Base, '-q', '-v',
        "base_confirmada=$Base", '-f', '/tmp/datos_prueba_sus.sql')
    if ($carga.Codigo -ne 0) {
        throw "Falló la carga de datos: $($carga.Salida | Select-Object -Last 3)"
    }

    Write-Paso 'Creando las ocho cuentas; cada una cambia su contraseña temporal.'
    $personas = ([IO.File]::ReadAllText($ArchivoPersonas, $Codificacion) | ConvertFrom-Json).personas
    $instituciones = @{}
    $identificadores = @{}
    foreach ($persona in $personas) {
        $institucionId = $null
        if ($persona.institucion) {
            if (-not $instituciones.ContainsKey($persona.institucion)) {
                $instituciones[$persona.institucion] = (Find-Unico -Ruta '/api/instituciones' -Busqueda $persona.institucion -Nombre $persona.institucion -Sesion $sesionAdmin).id
            }
            $institucionId = $instituciones[$persona.institucion]
        }
        $temporal = New-ClaveAlAzar
        $definitiva = New-ClaveAlAzar
        $cuenta = Invoke-ApiEnsayo -Metodo 'POST' -Ruta '/api/usuarios' -Sesion $sesionAdmin -Tarea "La creación de $($persona.usuario)" -Cuerpo @{
            username = $persona.usuario
            email = "$($persona.usuario)@$DominioCorreo"
            nombres = $persona.nombres
            apellidos = $persona.apellidos
            rolCodigo = $persona.rol
            institucionId = $institucionId
            passwordTemporal = $temporal
        }
        $null = Set-ClavePropia -Usuario $persona.usuario -Actual $temporal -Nueva $definitiva
        $identificadores[$persona.clave] = $cuenta.id
        $claves[$persona.clave] = [ordered]@{ usuario = $persona.usuario; clave = $definitiva; rol = $persona.rol }
    }
    $claves['admin'] = [ordered]@{ usuario = 'admin'; clave = $claveAdmin; rol = 'ADMIN' }

    Write-Paso 'Registrando a los tres docentes y asignando los dos clubes de la Práctica 01.'
    $sesionMarina = Open-Sesion -Usuario $claves['marina'].usuario -Clave $claves['marina'].clave
    foreach ($persona in @($personas | Where-Object { $_.docente })) {
        $docente = Invoke-ApiEnsayo -Metodo 'POST' -Ruta '/api/docentes' -Sesion $sesionMarina -Tarea "El registro de $($persona.usuario) como docente" -Cuerpo @{
            institucionId = $instituciones[$persona.institucion]
            nombres = $persona.nombres
            apellidos = $persona.apellidos
            usuarioId = $identificadores[$persona.clave]
        }
        if ($persona.club) {
            $club = Find-Unico -Ruta '/api/clubes' -Busqueda $persona.club -Nombre $persona.club -Sesion $sesionMarina
            $null = Invoke-ApiEnsayo -Metodo 'PUT' -Ruta "/api/clubes/$($club.id)" -Sesion $sesionMarina -Tarea "La asignación de $($persona.club)" -Cuerpo @{
                nombre = $club.nombre
                objetivo = $club.objetivo
                docenteId = $docente.id
                cupoMaximo = $club.cupoMaximo
                diaSemana = $club.diaSemana
                horaInicio = $club.horaInicio
                horaFin = $club.horaFin
                lugar = $club.lugar
            }
        }
    }

    Write-Cuentas -Claves $claves
}

function Wait-Api {
    $limite = (Get-Date).AddMinutes(5)
    while ((Get-Date) -lt $limite) {
        if (Test-ApiEnsayo) {
            return
        }
        Start-Sleep -Seconds 3
    }
    throw "La API no respondió en $Api después de 5 minutos. Revise: docker logs $Proyecto-backend-1"
}

function Install-Ensayo {
    $recursos = Get-RecursosEnsayo
    if ($recursos.Contenedores.Count -gt 0) {
        $montada = Get-VersionMontada
        if ($montada -and $montada.Commit -ne $Commit) {
            Stop-Ensayo -Codigo 3 -Lineas @("Ya hay un ensayo de la versión $($montada.Version) ($($montada.Imagenes)) y se pidió la $Version ($VersionImagenes).",
                'No se cambió nada. Use el modo retirar y vuelva a montarlo.')
        }
        Write-Host 'El ensayo ya está montado; no se cambió nada.'
        if (Show-EstadoEnsayo) {
            exit 0
        }
        Stop-Ensayo -Codigo 3 -Lineas @('El ensayo está incompleto o todavía arranca. Espere un minuto y consulte el modo estado;',
            'si sigue igual, use el modo retirar y vuelva a montarlo.')
    }
    if ($recursos.Volumenes.Count -gt 0 -or $recursos.Redes.Count -gt 0 -or (Test-Path -LiteralPath $ArchivoEntorno)) {
        Stop-Ensayo -Codigo 3 -Lineas @('Quedan restos de un ensayo anterior, sin contenedores. Use el modo retirar y vuelva a montarlo.')
    }
    foreach ($variable in $VariablesDelEntorno) {
        if ([Environment]::GetEnvironmentVariable($variable)) {
            Stop-Ensayo -Codigo 2 -Lineas @("La variable $variable está definida en esta sesión y Docker Compose la usaría en lugar de la del ensayo.",
                "Quítela con: Remove-Item Env:$variable")
        }
    }
    $escuchas = [Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners().Port
    $ocupados = @($Puertos | Where-Object { $escuchas -contains $_ })
    if ($ocupados.Count -gt 0) {
        Stop-Ensayo -Codigo 2 -Lineas @("El ensayo necesita puertos que ya están en uso: $($ocupados -join ', '). No se detuvo ni se cambió nada.")
    }

    $null = New-Item -ItemType Directory -Path $Carpeta -Force
    $claveInicial = New-ClaveAlAzar
    Write-Paso "Preparando la carpeta $Carpeta"
    New-ArchivosEnsayo -ClaveInicial $claveInicial
    New-CertificadoCorreo
    Initialize-Imagenes
    Write-Paso "Levantando el proyecto $Proyecto."
    $arranque = Invoke-Compose -Argumentos (@('up', '-d', '--no-build') + $Servicios)
    if ($arranque.Codigo -ne 0) {
        throw "Docker Compose no pudo levantar el ensayo: $($arranque.Salida | Select-Object -Last 3)"
    }
    Write-Paso 'Esperando a que responda la API.'
    Wait-Api
    $flyway = Get-FlywayEnsayo
    if ($flyway -ne $VersionFlyway) {
        throw "La base quedó en la migración V$flyway y se esperaba V$VersionFlyway."
    }
    $script:ClienteHttp = New-ClienteHttp
    try {
        Initialize-Datos -ClaveInicial $claveInicial
    }
    finally {
        $script:ClienteHttp.Dispose()
    }
    Write-Paso 'Ensayo listo.'
    if (-not (Show-EstadoEnsayo)) {
        throw 'El ensayo terminó de montarse, pero alguna comprobación no se cumple.'
    }
}

function Restore-Ensayo {
    if ((Get-RecursosEnsayo).Contenedores.Count -eq 0 -or -not (Test-Path -LiteralPath $ArchivoEntorno)) {
        Stop-Ensayo -Codigo 3 -Lineas @("El ensayo no está montado. Móntelo con el modo montar$ModoVacio.")
    }
    Write-Paso "Iniciando el proyecto $Proyecto con su configuración original."
    $arranque = Invoke-Compose -Argumentos (@('up', '-d', '--no-build') + $Servicios)
    if ($arranque.Codigo -ne 0) {
        throw "Docker Compose no pudo restablecer el ensayo: $($arranque.Salida | Select-Object -Last 3)"
    }
    Wait-Api
    if (-not (Show-EstadoEnsayo)) {
        throw 'El ensayo se inició, pero alguna comprobación no se cumple.'
    }
}

function Uninstall-EnsayoVacio {
    $deProyecto = "label=com.docker.compose.project=$ProyectoPrincipal-vacio"
    $restos = @(@('ps', '-aq'), @('volume', 'ls', '-q'), @('network', 'ls', '-q')) | ForEach-Object {
        (Invoke-Docker -Argumentos ($_ + @('--filter', $deProyecto))).Salida | Where-Object { $_ }
    }
    if (@($restos).Count -gt 0 -or (Test-Path -LiteralPath (Join-Path $CarpetaPrincipal 'vacio'))) {
        & $PSCommandPath retirar -Vacio -Carpeta $CarpetaPrincipal -Proyecto $ProyectoPrincipal
        if ($LASTEXITCODE -ne 0) {
            throw 'No se pudo retirar el ensayo vacío.'
        }
    }
}

function Uninstall-Ensayo {
    if (-not $Vacio) {
        Uninstall-EnsayoVacio
    }
    $recursos = Get-RecursosEnsayo
    if ($recursos.Contenedores.Count -gt 0) {
        $null = Invoke-Docker -Argumentos (@('rm', '-f') + $recursos.Contenedores)
    }
    if ($recursos.Volumenes.Count -gt 0) {
        $null = Invoke-Docker -Argumentos (@('volume', 'rm') + $recursos.Volumenes)
    }
    if ($recursos.Redes.Count -gt 0) {
        $null = Invoke-Docker -Argumentos (@('network', 'rm') + $recursos.Redes)
    }
    foreach ($archivo in @($ArchivoEntorno, $ArchivoComplemento, $ArchivoCuentas)) {
        if (Test-Path -LiteralPath $archivo) {
            Remove-Item -LiteralPath $archivo -Force
        }
    }
    foreach ($subcarpeta in @($CarpetaCertificados, $CarpetaFuente, (Join-Path $Carpeta 'corridas'), (Join-Path $Carpeta 'en-curso'),
            (Join-Path $Carpeta 'adicionales'))) {
        if (Test-Path -LiteralPath $subcarpeta) {
            Remove-Item -LiteralPath $subcarpeta -Recurse -Force
        }
    }
    if ((Test-Path -LiteralPath $Carpeta) -and @(Get-ChildItem -LiteralPath $Carpeta -Force).Count -eq 0) {
        Remove-Item -LiteralPath $Carpeta -Force
    }
    $restantes = Get-RecursosEnsayo
    $cantidad = $restantes.Contenedores.Count + $restantes.Volumenes.Count + $restantes.Redes.Count
    if ($cantidad -gt 0) {
        Stop-Ensayo -Codigo 4 -Lineas @("Quedaron $cantidad recursos de Docker del proyecto $Proyecto. Repita el modo retirar.")
    }
    Write-Host ("Ensayo retirado: {0} contenedores, {1} volúmenes y {2} redes. Las imágenes $VersionImagenes y las evidencias se conservan." -f
        $recursos.Contenedores.Count, $recursos.Volumenes.Count, $recursos.Redes.Count)
    if (Test-Path -LiteralPath $Carpeta) {
        Write-Host "La carpeta $Carpeta tiene archivos que no son del ensayo y no se borró." -ForegroundColor Yellow
    }
}

if (-not $Modo -or $Modo -eq 'ayuda') {
    Show-UsoEnsayo
    if ($Modo -eq 'ayuda') {
        exit 0
    }
    exit 2
}

$ClienteHttp = $null
$codificacionAnterior = [Console]::OutputEncoding
try {
    [Console]::OutputEncoding = $Codificacion
    Assert-Requisitos
    Set-VersionPedida
    if ($Modo -ne 'montar') {
        Set-VersionMontada
    }
    if ($Modo -ne 'retirar') {
        $VersionFlyway = Get-VersionFlywayDelCommit -Repositorio $RaizRepositorio -CommitDeLaVersion $Commit
    }
    switch ($Modo) {
        'montar' { Install-Ensayo }
        'estado' {
            if (-not (Show-EstadoEnsayo)) {
                exit 3
            }
        }
        'restablecer' { Restore-Ensayo }
        'retirar' { Uninstall-Ensayo }
    }
}
catch {
    Write-Host $_.Exception.Message -ForegroundColor Red
    Write-Host 'Si el montaje quedó a medias, use el modo retirar antes de repetirlo.' -ForegroundColor Yellow
    exit 4
}
finally {
    [Console]::OutputEncoding = $codificacionAnterior
}
exit 0
