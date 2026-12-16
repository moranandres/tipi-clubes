#!/usr/bin/env bash
set -euo pipefail

export MSYS_NO_PATHCONV=1

RAIZ="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$RAIZ"
COMPOSE=(docker compose -f docker-compose.prod.yml)
RESPALDOS="/var/lib/tipi/respaldos-lectura"
ARCHIVOS="/var/lib/tipi/archivos"
INTERNO='if [ "$1" = restaurar ] && [ -z "${TIPI_USUARIO_DESTINO:-}" ]; then TIPI_USUARIO_DESTINO="$SPRING_DATASOURCE_USERNAME"; fi
export PGPASSWORD="${PGPASSWORD:-$SPRING_DATASOURCE_PASSWORD}"
if [ "$1" = restaurar ]; then set -- "$@" --usuario "$TIPI_USUARIO_DESTINO"; fi
exec java -cp /app/aplicacion.jar -Dloader.main=ec.edu.ups.tipi.respaldos.restauracion.RestauradorRespaldo org.springframework.boot.loader.launch.PropertiesLauncher "$@"'

uso() {
    cat <<'TEXTO'
Uso:
  herramientas/respaldos/restaurar.sh verificar --archivo tipi-respaldo-AAAAMMDD-HHmmss.tipibak
  herramientas/respaldos/restaurar.sh restaurar --archivo tipi-respaldo-AAAAMMDD-HHmmss.tipibak \
      --base tipi_clubes --confirmar tipi_clubes [--usuario tipi]

El archivo se lee del volumen tipi_respaldos, montado solo en lectura. La restauración usa el servicio db
del docker-compose.prod.yml y escribe los archivos en el volumen tipi_archivos, que debe estar vacío.
RESPALDO_CLAVE y POSTGRES_PASSWORD salen del .env de Compose; nunca se pasan como argumento.
Este script no detiene, no borra ni crea servicios, volúmenes ni bases de datos.
TEXTO
}

modo="${1:-}"
if [ $# -gt 0 ]; then
    shift
fi
case "$modo" in
    verificar | restaurar) ;;
    -h | --ayuda | ayuda)
        uso
        exit 0
        ;;
    *)
        uso >&2
        exit 2
        ;;
esac

archivo=""
usuario=""
base=""
confirmar=""
while [ $# -gt 0 ]; do
    opcion="$1"
    case "$opcion" in
        --archivo | --usuario | --base | --confirmar)
            if [ $# -lt 2 ]; then
                echo "Falta el valor de $opcion." >&2
                exit 2
            fi
            case "$opcion" in
                --archivo) archivo="$2" ;;
                --usuario) usuario="$2" ;;
                --base) base="$2" ;;
                --confirmar) confirmar="$2" ;;
            esac
            shift 2
            ;;
        --*)
            echo "Opción no admitida: ${opcion%%=*}. La clave y las contraseñas nunca van como argumento." >&2
            exit 2
            ;;
        *)
            echo "Argumento inesperado; las opciones empiezan con --." >&2
            exit 2
            ;;
    esac
done

if [ -z "$archivo" ] || [[ "$archivo" == */* ]] || [[ "$archivo" == .* ]]; then
    echo "Indique en --archivo el nombre de un .tipibak que esté en el volumen tipi_respaldos, sin carpetas." >&2
    exit 2
fi
if [ "$modo" = restaurar ] && { [ -z "$base" ] || [ -z "$confirmar" ]; }; then
    echo "La restauración exige --base y --confirmar con el mismo nombre de base." >&2
    exit 2
fi

if ! "${COMPOSE[@]}" config -q; then
    echo "Docker Compose no pudo leer docker-compose.prod.yml con el .env de $RAIZ; corríjalo y vuelva a intentarlo." >&2
    exit 2
fi

servicios_activos="$("${COMPOSE[@]}" ps --status running --services 2>/dev/null || true)"
if [ "$modo" = restaurar ]; then
    if printf '%s\n' "$servicios_activos" | grep -qx backend; then
        echo "El servicio backend está en ejecución y usaría la base destino. Deténgalo usted con:" >&2
        echo "  docker compose -f docker-compose.prod.yml stop backend web" >&2
        echo "y vuelva a ejecutar este script. No se tocó nada." >&2
        exit 3
    fi
    if ! printf '%s\n' "$servicios_activos" | grep -qx db; then
        echo "El servicio db no está en ejecución. Levante solo la base con:" >&2
        echo "  docker compose -f docker-compose.prod.yml up -d db" >&2
        echo "y vuelva a ejecutar este script. No se tocó nada." >&2
        exit 3
    fi
fi

argumentos=("$modo" --archivo "$RESPALDOS/$archivo")
entorno=()
if [ "$modo" = restaurar ]; then
    argumentos+=(--host db --puerto 5432 --base "$base" --archivos-destino "$ARCHIVOS" --confirmar "$confirmar")
    if [ -n "$usuario" ]; then
        entorno+=(-e "TIPI_USUARIO_DESTINO=$usuario")
    fi
fi
terminal=()
if [ ! -t 0 ] || [ ! -t 1 ]; then
    terminal=(-T)
fi

set +e
"${COMPOSE[@]}" run --rm --no-deps "${terminal[@]}" "${entorno[@]}" \
    -v "tipi_respaldos:$RESPALDOS:ro" \
    --entrypoint sh backend -c "$INTERNO" restauracion "${argumentos[@]}"
codigo=$?
set -e

if [ "$codigo" -eq 3 ]; then
    echo >&2
    echo "El destino no está vacío o se rechazó. Para restaurar en un servidor nuevo:" >&2
    echo "  1. Use un proyecto de Compose cuyos volúmenes tipi_db y tipi_archivos sean nuevos." >&2
    echo "  2. Levante solo db y no arranque backend antes de restaurar: Flyway crearía el esquema." >&2
    echo "Este script no borra bases ni volúmenes; si decide vaciarlos, hágalo usted." >&2
fi
exit "$codigo"
