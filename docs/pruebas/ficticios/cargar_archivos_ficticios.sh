#!/usr/bin/env bash
set -euo pipefail

carpeta="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

uso() {
    echo "Uso: $0 autorizaciones <plan de la etapa 1> | evidencias <plan de la etapa 2> | probar-sin-clave <usuario>" >&2
    echo "     $0 comprobar-archivos <lista> | borrar-archivos <lista> | quedan-archivos <lista>" >&2
    exit 2
}

python_disponible() {
    for candidato in python3 python; do
        if command -v "$candidato" >/dev/null 2>&1 && "$candidato" -c 'import sys; sys.exit(0 if sys.version_info >= (3, 8) else 1)' >/dev/null 2>&1; then
            echo "$candidato"
            return 0
        fi
    done
    echo "Se necesita Python 3.8 o superior" >&2
    exit 1
}

revisar_archivos='
set -u
base="$1"
modo="$2"
cd "$base" || { echo "No existe la carpeta de archivos $base" >&2; exit 1; }
total=0
presentes=0
faltan=0
distintos=0
rechazadas=0
borrados=0
while IFS="|" read -r marca tabla id ruta huella; do
    [ "$marca" = "ARCHIVO" ] || continue
    total=$((total + 1))
    if ! [[ "$ruta" =~ ^(autorizaciones|evidencias|certificados|adhesiones)/[0-9]{4}/[0-9]{2}/[0-9a-f-]{36}\.(pdf|png|jpg)$ ]]; then
        echo "RECHAZADA|$tabla|$id|$ruta"
        rechazadas=$((rechazadas + 1))
        continue
    fi
    if [ ! -f "$ruta" ]; then
        faltan=$((faltan + 1))
        [ "$modo" = "comprobar" ] && echo "FALTA|$tabla|$id|$ruta"
        continue
    fi
    presentes=$((presentes + 1))
    if [ "$modo" = "comprobar" ] && [ -n "$huella" ]; then
        calculada="$(sha256sum "$ruta" | cut -d " " -f 1)"
        if [ "$calculada" != "$huella" ]; then
            echo "DISTINTO|$tabla|$id|$ruta"
            distintos=$((distintos + 1))
        fi
    fi
    if [ "$modo" = "borrar" ]; then
        rm -f -- "$ruta"
        borrados=$((borrados + 1))
    fi
    if [ "$modo" = "quedan" ]; then
        echo "QUEDA|$tabla|$id|$ruta"
    fi
done
echo "ARCHIVOS|listados|$total"
echo "ARCHIVOS|presentes antes de la orden|$presentes"
echo "ARCHIVOS|no encontrados|$faltan"
echo "ARCHIVOS|hash distinto|$distintos"
echo "ARCHIVOS|rutas rechazadas|$rechazadas"
[ "$modo" = "borrar" ] && echo "ARCHIVOS|borrados|$borrados"
if [ "$rechazadas" -gt 0 ]; then exit 1; fi
if [ "$modo" = "comprobar" ] && { [ "$faltan" -gt 0 ] || [ "$distintos" -gt 0 ]; }; then exit 1; fi
if [ "$modo" = "quedan" ] && [ "$presentes" -gt 0 ]; then exit 1; fi
exit 0
'

archivos() {
    local modo="$1"
    local lista="$2"
    [ -f "$lista" ] || { echo "No existe la lista $lista" >&2; exit 1; }
    if [ -n "${TIPI_COMPOSE:-}" ]; then
        tr -d '\r' < "$lista" | $TIPI_COMPOSE exec -T backend bash -c "$revisar_archivos" revisar /var/lib/tipi/archivos "$modo"
    else
        : "${TIPI_DIR_ARCHIVOS:?Defina TIPI_DIR_ARCHIVOS con la carpeta APP_STORAGE_DIR del backend, o TIPI_COMPOSE para usar el contenedor backend}"
        tr -d '\r' < "$lista" | bash -c "$revisar_archivos" revisar "$TIPI_DIR_ARCHIVOS" "$modo"
    fi
}

[ $# -eq 2 ] || uso
orden="$1"
case "$orden" in
    autorizaciones|evidencias|probar-sin-clave)
        : "${TIPI_API_URL:?Defina TIPI_API_URL con la dirección del backend}"
        interprete="$(python_disponible)"
        exec "$interprete" -I "$carpeta/cargador_ficticio.py" "$orden" "$2"
        ;;
    comprobar-archivos)
        archivos comprobar "$2"
        ;;
    borrar-archivos)
        archivos borrar "$2"
        ;;
    quedan-archivos)
        archivos quedan "$2"
        ;;
    *)
        uso
        ;;
esac
