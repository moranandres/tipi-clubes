#!/usr/bin/env bash
set -euo pipefail

export LC_ALL=C
umask 077

CONFIGURACION=/etc/tipi/copia-externa.env
DATOS=/var/lib/tipi-copia-externa
REGISTRO="$DATOS/enviados.tsv"
CERROJO="$DATOS/cerrojo"
PATRON_NOMBRE='^tipi-respaldo-[0-9]{8}-[0-9]{6}\.tipibak$'
SERVIDOR_REGIONAL='objectstorage\.[a-z0-9-]+\.oraclecloud\.com'
SERVIDOR_DEDICADO='[a-z0-9]+\.objectstorage\.[a-z0-9-]+\.oci\.customer-oci\.com'
RUTA_PAR='/p/[A-Za-z0-9_-]+/n/[A-Za-z0-9_.-]+/b/[A-Za-z0-9_.-]+/o/'
TOPE_MAXIMO=8000000000
DIAS_MAXIMOS=33
PATRON_URL="^https://($SERVIDOR_REGIONAL|$SERVIDOR_DEDICADO)$RUTA_PAR\$"

origen=""
url=""
tope="$TOPE_MAXIMO"
dias="$DIAS_MAXIMOS"

uso() {
    cat <<'TEXTO'
Uso (como root):
  copia-externa.sh enviar    Sube a Object Storage los respaldos que faltan, del más viejo al más nuevo.
  copia-externa.sh estado    Muestra cuántos respaldos hay, cuántos se enviaron, cuáles faltan y cuánto del tope se usó.
                             No usa la red.
  copia-externa.sh ayuda     Muestra este texto.

Lee /etc/tipi/copia-externa.env (dueño root, permisos 600). Dos variables son obligatorias:
  TIPI_COPIA_ORIGEN      carpeta real del volumen tipi_respaldos
  TIPI_COPIA_URL         solicitud preautenticada de escritura del bucket; es un secreto y nunca se muestra
Y dos son opcionales; solo se pueden bajar:
  TIPI_COPIA_TOPE_BYTES  máximo de bytes enviados dentro de la ventana, 8000000000 si no se indica
  TIPI_COPIA_DIAS        ventana en días, 33 si no se indica: los 31 que dura una copia y 2 de margen

Antes de cada envío suma lo registrado dentro de la ventana. Si con el archivo nuevo se pasa del tope, no lo sube y
termina, para que el bucket no salga de los 10 GB gratuitos. La solución es acortar la retención, no subir el tope.

Cada envío queda en /var/lib/tipi-copia-externa/enviados.tsv: fecha, nombre, tamaño, SHA-256 y resultado.
«enviado» significa que Object Storage comprobó el MD5 y el SHA-256. «ya estaba» significa que el bucket ya tenía
un archivo con ese nombre y que su contenido no se comprobó.

Códigos de salida: 0 correcto, 2 uso incorrecto, 3 configuración rechazada, 4 faltan respaldos por enviar,
5 hay otra ejecución en curso, 6 se llegó al tope y no se subió el respaldo.
Este script nunca modifica ni borra respaldos.
TEXTO
}

rechazar() {
    echo "$1" >&2
    exit 3
}

leer_configuracion() {
    if [ "$(id -u)" -ne 0 ]; then
        rechazar "Ejecute este script como root."
    fi
    if [ ! -f "$CONFIGURACION" ] || [ -L "$CONFIGURACION" ]; then
        rechazar "No existe $CONFIGURACION o no es un archivo normal."
    fi
    if [ "$(stat -c '%u %a' "$CONFIGURACION")" != "0 600" ]; then
        rechazar "$CONFIGURACION debe ser de root y tener permisos 600."
    fi
    local linea
    while IFS= read -r linea || [ -n "$linea" ]; do
        linea="${linea%$'\r'}"
        case "$linea" in
            TIPI_COPIA_ORIGEN=*) origen="${linea#*=}" ;;
            TIPI_COPIA_URL=*) url="${linea#*=}" ;;
            TIPI_COPIA_TOPE_BYTES=*) tope="${linea#*=}" ;;
            TIPI_COPIA_DIAS=*) dias="${linea#*=}" ;;
            '') ;;
            *) rechazar "$CONFIGURACION solo admite TIPI_COPIA_ORIGEN, TIPI_COPIA_URL, TIPI_COPIA_TOPE_BYTES y TIPI_COPIA_DIAS." ;;
        esac
    done < "$CONFIGURACION"
    if [[ ! "$url" =~ $PATRON_URL ]]; then
        rechazar "TIPI_COPIA_URL no es una solicitud preautenticada https de Object Storage de Oracle."
    fi
    if [[ ! "$tope" =~ ^[1-9][0-9]{0,9}$ ]] || [ "$tope" -gt "$TOPE_MAXIMO" ]; then
        rechazar "TIPI_COPIA_TOPE_BYTES debe ser un entero entre 1 y $TOPE_MAXIMO."
    fi
    if [[ ! "$dias" =~ ^[1-9][0-9]?$ ]] || [ "$dias" -gt "$DIAS_MAXIMOS" ]; then
        rechazar "TIPI_COPIA_DIAS debe ser un entero entre 1 y $DIAS_MAXIMOS."
    fi
    origen="${origen%/}"
    if [[ ! "$origen" =~ ^/[A-Za-z0-9._/-]+$ ]] || [ ! -d "$origen" ]; then
        rechazar "TIPI_COPIA_ORIGEN no es una carpeta existente."
    fi
    if [ ! -r "$origen" ] || [ ! -x "$origen" ]; then
        rechazar "No se puede leer la carpeta de TIPI_COPIA_ORIGEN."
    fi
}

listar_respaldos() {
    local ruta nombre
    for ruta in "$origen"/tipi-respaldo-*.tipibak; do
        nombre="${ruta##*/}"
        if [[ "$nombre" =~ $PATRON_NOMBRE ]] && [ -f "$ruta" ] && [ ! -L "$ruta" ]; then
            printf '%s\n' "$nombre"
        fi
    done
}

resultado_registrado() {
    if [ -f "$REGISTRO" ]; then
        awk -F '\t' -v nombre="$1" '$2 == nombre && NF == 5 { resultado = $5 } END { print resultado }' "$REGISTRO"
    fi
}

bytes_en_ventana() {
    if [ ! -s "$REGISTRO" ]; then
        echo 0
        return 0
    fi
    local lineas fechas desde
    lineas="$(awk -F '\t' 'NF == 5 { print $1 "\t" $3 }' "$REGISTRO")" || return 1
    if [ -z "$lineas" ]; then
        echo 0
        return 0
    fi
    fechas="$(cut -f 1 <<< "$lineas" | date -f - '+%s' 2> /dev/null)" || return 1
    desde="$(date -d "$dias days ago" '+%s')" || return 1
    paste <(echo "$fechas") <(cut -f 2 <<< "$lineas") | awk -F '\t' -v desde="$desde" '
        $1 !~ /^[0-9]+$/ || $2 !~ /^[0-9]+$/ { malo = 1 }
        $1 >= desde { suma += $2 }
        END { if (malo) exit 1; printf "%.0f\n", suma }'
}

porcentaje_del_tope() {
    awk -v usado="$1" -v tope="$tope" 'BEGIN { texto = sprintf("%.2f", usado * 100 / tope); sub(/\./, ",", texto); print texto }'
}

cabe_en_el_tope() {
    local nombre="$1" tamano usado
    tamano="$(stat -c '%s' "$origen/$nombre")" || return 0
    if ! usado="$(bytes_en_ventana)"; then
        echo "$nombre: no se envió, no se pudo sumar lo ya enviado en $REGISTRO." >&2
        return 1
    fi
    if [ "$((usado + tamano))" -gt "$tope" ]; then
        echo "$nombre: no se envió, se pasaría del tope. En los últimos $dias días se enviaron $usado bytes, este archivo tiene $tamano y el tope es $tope. Acorte la retención en Oracle y TIPI_COPIA_DIAS; no suba el tope." >&2
        return 1
    fi
}

registrar() {
    if [ -s "$REGISTRO" ] && [ -n "$(tail -c 1 "$REGISTRO")" ]; then
        printf '\n' >> "$REGISTRO" || return 1
    fi
    printf '%s\t%s\t%s\t%s\t%s\n' "$(date '+%Y-%m-%dT%H:%M:%S%:z')" "$1" "$2" "$3" "$4" >> "$REGISTRO"
}

opciones_curl() {
    printf 'url = "%s%s"\n' "$url" "$1"
    printf 'upload-file = "%s/%s"\n' "$origen" "$1"
    printf 'header = "Content-Type: application/octet-stream"\n'
    printf 'header = "Content-MD5: %s"\n' "$2"
    printf 'header = "opc-checksum-algorithm: SHA256"\n'
    printf 'header = "opc-content-sha256: %s"\n' "$3"
    printf 'header = "If-None-Match: *"\n'
    printf 'proto = "=https"\n'
    printf 'silent\n'
    printf 'connect-timeout = 20\n'
    printf 'speed-limit = 1024\n'
    printf 'speed-time = 60\n'
    printf 'max-time = 1200\n'
    printf 'retry = 2\n'
    printf 'retry-delay = 20\n'
    printf 'write-out = "\\n%%{http_code}"\n'
}

motivo_de_red() {
    case "$1" in
        6) echo "no se pudo resolver el nombre del servidor" ;;
        7) echo "no se pudo conectar" ;;
        28) echo "se agotó el tiempo de espera" ;;
        35 | 60) echo "falló la conexión segura" ;;
        18 | 52 | 55 | 56 | 92) echo "la conexión se cortó" ;;
        *) echo "falló la transferencia" ;;
    esac
}

motivo_http() {
    case "$1" in
        400) echo "la petición se rechazó; la huella recibida no coincide o la petición no es válida" ;;
        401 | 403 | 404) echo "la solicitud preautenticada venció, se borró o perdió sus permisos" ;;
        429 | 5??) echo "el servicio no está disponible ahora" ;;
        *) echo "respuesta inesperada" ;;
    esac
}

enviar_respaldo() {
    local nombre="$1" ruta="$origen/$1" tamano sha_hex sha_base64 md5_base64 respuesta codigo detalle salida=0
    tamano="$(stat -c '%s' "$ruta")" || return 1
    sha_hex="$(sha256sum < "$ruta")" || return 1
    sha_hex="${sha_hex%% *}"
    sha_base64="$(openssl dgst -sha256 -binary < "$ruta" | base64 -w 0)" || return 1
    md5_base64="$(openssl dgst -md5 -binary < "$ruta" | base64 -w 0)" || return 1
    respuesta="$(opciones_curl "$nombre" "$md5_base64" "$sha_base64" | curl -q --config - 2> /dev/null)" || salida=$?
    if [ "$salida" -ne 0 ]; then
        echo "$nombre: no se envió, $(motivo_de_red "$salida") (curl $salida)." >&2
        return 1
    fi
    codigo="${respuesta##*$'\n'}"
    detalle=""
    if [[ "$respuesta" =~ \"code\"[[:space:]]*:[[:space:]]*\"([A-Za-z0-9]{1,60})\" ]]; then
        detalle=" ${BASH_REMATCH[1]}"
    fi
    case "$codigo$detalle" in
        200*)
            registrar "$nombre" "$tamano" "$sha_hex" "enviado" || return 1
            echo "$nombre: enviado, $tamano bytes, SHA-256 $sha_hex."
            ;;
        412* | '403 RetentionRuleViolation')
            registrar "$nombre" "$tamano" "$sha_hex" "ya estaba" || return 1
            echo "$nombre: ya estaba en el bucket; su contenido no se verificó."
            ;;
        *)
            echo "$nombre: no se envió, $(motivo_http "$codigo") (HTTP $codigo$detalle)." >&2
            return 1
            ;;
    esac
}

enviar() {
    install -d -m 700 "$DATOS"
    exec 9> "$CERROJO"
    if ! flock -n 9; then
        echo "Hay otra ejecución en curso; no se hizo nada." >&2
        exit 5
    fi
    local respaldos nombre total=0 nuevos=0 fallidos=0 tope_alcanzado=0
    mapfile -t respaldos < <(listar_respaldos)
    for nombre in "${respaldos[@]}"; do
        total=$((total + 1))
        if [ -n "$(resultado_registrado "$nombre")" ]; then
            continue
        fi
        if [ "$tope_alcanzado" -eq 1 ] || ! cabe_en_el_tope "$nombre"; then
            tope_alcanzado=1
            fallidos=$((fallidos + 1))
            continue
        fi
        if enviar_respaldo "$nombre"; then
            nuevos=$((nuevos + 1))
        else
            fallidos=$((fallidos + 1))
        fi
    done
    echo "Respaldos en la carpeta: $total. Registrados ahora: $nuevos. Sin enviar: $fallidos."
    if [ "$tope_alcanzado" -eq 1 ]; then
        exit 6
    fi
    if [ "$fallidos" -gt 0 ]; then
        exit 4
    fi
}

estado() {
    local respaldos nombre resultado enviados=0 ya_estaban=0 faltan=() ultimo="" usado
    mapfile -t respaldos < <(listar_respaldos)
    for nombre in "${respaldos[@]}"; do
        resultado="$(resultado_registrado "$nombre")"
        case "$resultado" in
            enviado) enviados=$((enviados + 1)) ;;
            'ya estaba') ya_estaban=$((ya_estaban + 1)) ;;
            *) faltan+=("$nombre") ;;
        esac
    done
    if [ -f "$REGISTRO" ]; then
        ultimo="$(awk -F '\t' '$5 == "enviado" { linea = $1 " " $2 } END { print linea }' "$REGISTRO")"
    fi
    echo "Respaldos en la carpeta: ${#respaldos[@]}"
    echo "Enviados y verificados: $enviados"
    echo "Ya estaban, sin verificar: $ya_estaban"
    echo "Faltan por enviar: ${#faltan[@]}"
    for nombre in "${faltan[@]}"; do
        echo "  $nombre"
    done
    echo "Último envío: ${ultimo:-ninguno}"
    if usado="$(bytes_en_ventana)"; then
        echo "Tope: $(porcentaje_del_tope "$usado") % usado, $usado de $tope bytes en los últimos $dias días"
    else
        echo "Tope: no se pudo sumar lo enviado; revise $REGISTRO" >&2
        exit 6
    fi
    if [ "${#faltan[@]}" -gt 0 ]; then
        exit 4
    fi
}

if [ $# -ne 1 ]; then
    uso >&2
    exit 2
fi
case "$1" in
    enviar)
        leer_configuracion
        enviar
        ;;
    estado)
        leer_configuracion
        estado
        ;;
    -h | --ayuda | ayuda)
        uso
        ;;
    *)
        uso >&2
        exit 2
        ;;
esac
