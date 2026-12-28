[CmdletBinding()]
param(
    [Parameter(Mandatory = $true, Position = 0, HelpMessage = 'Dirección del portal que se revisa, con https://')]
    [ValidateNotNullOrEmpty()]
    [string]$Direccion,

    [ValidateRange(1, 65535)]
    [int]$PuertoHttp = 80,

    [switch]$AceptarCertificadoLocal,

    [string]$Carpeta
)

$ErrorActionPreference = 'Stop'
$Rutas = @('/', '/login', '/recuperar', '/verificar', '/privacidad', '/terminos', '/portal')
$NombresLocales = @('localhost', '127.0.0.1')
$TiempoMaximo = 20000
$Consulta = 'SELECT count(*) FROM usuarios WHERE password_hash NOT LIKE ''$2_$%'' AND password_hash <> ''sin-clave-asignada'';'
$Lineas = New-Object System.Collections.Generic.List[string]
$Fallos = 0

function Write-Resultado {
    param([string]$Texto, [Nullable[bool]]$Correcto)
    $marca = ''
    $color = 'Gray'
    if ($null -ne $Correcto) {
        $marca = if ($Correcto) { 'CORRECTO  ' } else { 'FALLO     ' }
        $color = if ($Correcto) { 'Green' } else { 'Red' }
        if (-not $Correcto) {
            $script:Fallos += 1
        }
    }
    $script:Lineas.Add("$marca$Texto")
    Write-Host "$marca$Texto" -ForegroundColor $color
}

function Stop-Comprobacion {
    param([string]$Texto)
    Write-Host $Texto -ForegroundColor Red
    exit 2
}

function Get-Respuesta {
    param([Uri]$Pagina)
    $peticion = [Net.HttpWebRequest]::Create($Pagina)
    $peticion.Method = 'GET'
    $peticion.AllowAutoRedirect = $false
    $peticion.Timeout = $TiempoMaximo
    $peticion.UserAgent = 'comprobar-https'
    $peticion.KeepAlive = $false
    if ($AceptarCertificadoLocal) {
        $peticion.ServerCertificateValidationCallback = { $true }
    }
    $respuesta = $null
    try {
        $respuesta = $peticion.GetResponse()
    }
    catch [Net.WebException] {
        $respuesta = $_.Exception.Response
        if ($null -eq $respuesta) {
            return @{ Codigo = 0; Destino = $null; Error = $_.Exception.Message }
        }
    }
    try {
        $ubicacion = $respuesta.Headers['Location']
        $destino = if ($ubicacion) { New-Object Uri($Pagina, $ubicacion) } else { $null }
        return @{ Codigo = [int]$respuesta.StatusCode; Destino = $destino; Error = $null }
    }
    finally {
        $respuesta.Close()
    }
}

function Get-Certificado {
    param([Uri]$Sitio)
    $cliente = New-Object Net.Sockets.TcpClient
    $canal = $null
    $script:ErroresDelCertificado = [Net.Security.SslPolicyErrors]::None
    try {
        $cliente.Connect($Sitio.Host, $Sitio.Port)
        $revision = [Net.Security.RemoteCertificateValidationCallback] {
            param($origen, $presentado, $cadena, $errores)
            $script:ErroresDelCertificado = $errores
            return $true
        }
        $canal = New-Object Net.Security.SslStream($cliente.GetStream(), $false, $revision)
        $canal.AuthenticateAsClient($Sitio.Host, $null, [Security.Authentication.SslProtocols]::Tls12, $false)
        return @{
            Certificado = New-Object Security.Cryptography.X509Certificates.X509Certificate2($canal.RemoteCertificate)
            Protocolo = $canal.SslProtocol
            Errores = $script:ErroresDelCertificado
        }
    }
    finally {
        if ($null -ne $canal) {
            $canal.Dispose()
        }
        $cliente.Dispose()
    }
}

$Sitio = $null
if (-not [Uri]::TryCreate($Direccion, [UriKind]::Absolute, [ref]$Sitio) -or $Sitio.Scheme -ne 'https' -or $Sitio.PathAndQuery -ne '/' -or $Sitio.UserInfo) {
    Stop-Comprobacion 'La dirección debe ser la del portal, con https:// y sin ruta. Por ejemplo: https://localhost:8443'
}
if ($AceptarCertificadoLocal -and $NombresLocales -notcontains $Sitio.Host) {
    Stop-Comprobacion '-AceptarCertificadoLocal solo sirve para el ensayo de este equipo.'
}
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

Write-Resultado "CU-001-EE-1-PP-15, revisión de $($Sitio.GetLeftPart([UriPartial]::Authority)) el $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')"
Write-Resultado ''
Write-Resultado 'Paso 1. Las direcciones con http:// llevan a la misma dirección con https://'
foreach ($ruta in $Rutas) {
    $origen = (New-Object UriBuilder('http', $Sitio.Host, $PuertoHttp, $ruta)).Uri
    $respuesta = Get-Respuesta $origen
    $esperado = New-Object Uri($Sitio, $ruta)
    $correcto = @(301, 302, 307, 308) -contains $respuesta.Codigo -and $respuesta.Destino -eq $esperado
    $detalle = if ($respuesta.Error) { $respuesta.Error } else { "código $($respuesta.Codigo), destino $($respuesta.Destino)" }
    Write-Resultado "$($origen.AbsoluteUri): $detalle" $correcto
}

Write-Resultado ''
Write-Resultado 'Paso 2. El sitio responde por HTTPS con un certificado vigente y /portal lleva a /login'
try {
    $presentado = Get-Certificado $Sitio
    $certificado = $presentado.Certificado
    $ahora = Get-Date
    Write-Resultado "Certificado de $($certificado.GetNameInfo('DnsName', $false)), emitido por $($certificado.GetNameInfo('SimpleName', $true)), con $($presentado.Protocolo)"
    Write-Resultado "Vigente desde $($certificado.NotBefore.ToString('yyyy-MM-dd HH:mm:ss')) hasta $($certificado.NotAfter.ToString('yyyy-MM-dd HH:mm:ss'))" ($certificado.NotBefore -le $ahora -and $certificado.NotAfter -gt $ahora)
    if ($AceptarCertificadoLocal) {
        Write-Resultado "Confianza en el certificado: no se comprueba, porque es el certificado local del ensayo ($($presentado.Errores))"
    }
    else {
        Write-Resultado "Confianza de este equipo en el certificado: $(if ($presentado.Errores -eq 'None') { 'aceptado' } else { $presentado.Errores })" ($presentado.Errores -eq 'None')
    }
}
catch {
    Write-Resultado "No se pudo leer el certificado: $($_.Exception.GetBaseException().Message)" $false
}
foreach ($ruta in $Rutas) {
    $pagina = New-Object Uri($Sitio, $ruta)
    $respuesta = Get-Respuesta $pagina
    if ($ruta -eq '/portal') {
        $correcto = @(302, 303, 307, 308) -contains $respuesta.Codigo -and $respuesta.Destino -eq (New-Object Uri($Sitio, '/login'))
        $detalle = "código $($respuesta.Codigo), destino $($respuesta.Destino)"
    }
    else {
        $correcto = $respuesta.Codigo -eq 200
        $detalle = "código $($respuesta.Codigo)"
    }
    Write-Resultado "$($pagina.AbsoluteUri): $(if ($respuesta.Error) { $respuesta.Error } else { $detalle })" $correcto
}

Write-Resultado ''
Write-Resultado 'Paso 3. Este script no consulta la base. Ejecute esta consulta en el servidor, en psql; debe devolver 0:'
Write-Resultado "  $Consulta"
Write-Resultado ''
$resumen = if ($Fallos -eq 0) { 'Los pasos 1 y 2 están correctos. Falta el resultado de la consulta del paso 3.' } else { "Hay $Fallos comprobaciones con fallo en los pasos 1 y 2." }
Write-Resultado $resumen

if ($Carpeta) {
    $null = New-Item -ItemType Directory -Path $Carpeta -Force
    $archivo = Join-Path $Carpeta "CU-001-EE-1-PP-15-$(Get-Date -Format 'yyyyMMdd-HHmmss').txt"
    [IO.File]::WriteAllLines($archivo, $Lineas, (New-Object Text.UTF8Encoding($false)))
    Write-Host "Resultado guardado en $archivo"
}
exit $(if ($Fallos -eq 0) { 0 } else { 1 })
