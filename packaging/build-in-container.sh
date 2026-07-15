#!/usr/bin/env bash
#
# Construye el AppImage de ViGroove DENTRO de un contenedor con base vieja (Ubuntu 22.04 / glibc 2.35).
#
# Por qué no basta con `build-appimage.sh` en el host:
#   - glibc es compatible hacia DELANTE, no hacia atrás. En Arch todo se enlaza contra **2.43**, así que el
#     AppImage no arranca en Debian 12, Ubuntu 22/24, Mint… Solo funciona en la máquina que lo construyó.
#   - Los plugins de VLC arrastran ~259 libs del sistema (libavcodec, dav1d, aom…). Copiar las del host no
#     arregla nada: también son 2.43. Hay que sacarlas de la misma base vieja.
# Son el MISMO problema, y por eso se resuelven en el mismo sitio.
#
#   ./packaging/build-in-container.sh
#
# Deja el resultado en dist/ViGroove-x86_64.AppImage, igual que el script del host.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
IMAGE="vigroove-build:22.04"

command -v docker >/dev/null || { echo "ERROR: hace falta docker."; exit 1; }

echo "[1/3] Imagen de build (Ubuntu 22.04 + libVLC + JDK)..."
docker build -f "$ROOT/packaging/Dockerfile.build" -t "$IMAGE" "$ROOT/packaging"

echo "[2/3] Compilando y empaquetando dentro del contenedor..."
# Caché de Gradle PROPIA del contenedor, no la de `~/.gradle`. Compartirla peta:
#   "Timeout waiting to lock journal cache. It is currently in use by another process"
# — el demonio de Gradle del host la tiene cogida. Con una aparte, los dos builds conviven.
# Se persiste entre ejecuciones, así que solo la primera vez baja las dependencias.
CACHE="$ROOT/build/.gradle-container"
mkdir -p "$CACHE"

# --user: lo que genere es del usuario, no de root.
docker run --rm \
    -v "$ROOT:/src" \
    -v "$CACHE:/gradle" \
    -e GRADLE_USER_HOME=/gradle \
    -e VIGROOVE_IN_CONTAINER=1 \
    --user "$(id -u):$(id -g)" \
    -w /src \
    "$IMAGE" \
    bash -lc './gradlew --no-daemon :composeApp:createDistributable && ./packaging/build-appimage.sh'

echo "[3/3] Comprobando contra qué glibc quedó enlazado..."
"$ROOT/packaging/check-glibc.sh" "$ROOT/dist/ViGroove-x86_64.AppImage"
