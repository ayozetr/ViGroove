#!/usr/bin/env bash
#
# Dice contra qué versión de glibc quedó enlazado un AppImage, o sea: en qué distros arranca.
#
# Existe porque "¿funciona fuera de Arch?" no se puede responder a ojo. Se mira el símbolo GLIBC_x.y más
# alto que exige cada binario: ESE es el mínimo que necesita el sistema. glibc es compatible hacia
# delante, no hacia atrás.
#
#   ./packaging/check-glibc.sh dist/ViGroove-x86_64.AppImage
set -euo pipefail

APPIMAGE="${1:-dist/ViGroove-x86_64.AppImage}"
[ -f "$APPIMAGE" ] || { echo "ERROR: no existe $APPIMAGE"; exit 1; }
# Se resuelve ANTES del `cd`: si no, una ruta relativa deja de valer al cambiar de directorio.
APPIMAGE="$(realpath "$APPIMAGE")"

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

cd "$TMP"
"$APPIMAGE" --appimage-extract > /dev/null 2>&1 || { echo "ERROR: no se pudo extraer."; exit 1; }

# `|| true` en los dos: objdump devuelve error con los ficheros que no son binarios (el icono, el
# .desktop…), y con `set -euo pipefail` eso mataba el script justo aquí, sin imprimir nada.
SYMBOLS=$(find squashfs-root -type f \( -name "*.so*" -o -perm -u+x \) -print0 2>/dev/null \
    | xargs -0 -r -n1 objdump -T 2>/dev/null \
    | grep -oE "GLIBC_[0-9]+\.[0-9]+(\.[0-9]+)?" \
    | sort -u -V || true)

[ -n "$SYMBOLS" ] || { echo "ERROR: no se pudo leer ningún símbolo (¿objdump instalado?)."; exit 1; }

MAX=$(echo "$SYMBOLS" | tail -1)

echo "Símbolos de glibc exigidos por lo que va dentro (los 5 más altos):"
echo "$SYMBOLS" | tail -5 | sed 's/^/  /'

echo
echo "=> Mínimo necesario: ${MAX:-desconocido}"
# La del contenedor de build (Ubuntu 22.04), que es la que se promete. Si sale más alta es que algo se ha
# enlazado fuera de él, y ese AppImage no arranca donde decimos que arranca.
LIMIT="GLIBC_2.35"
if [ "$(printf '%s\n' "$MAX" "$LIMIT" | sort -V | tail -1)" = "$LIMIT" ]; then
    echo "   OK: arranca en Ubuntu 22.04+, Debian 12+, Fedora 36+ y derivadas."
else
    echo "   ⚠ ALTO: el máximo es $LIMIT; solo arrancará en distros con esa glibc o más nueva."
    echo "     Seguramente se ha construido en el host en vez de en el contenedor."
    echo "     Usa: ./packaging/build-in-container.sh"
    exit 1
fi
