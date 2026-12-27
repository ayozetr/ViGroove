#!/usr/bin/env bash
#
# ¿Arranca el AppImage en un equipo que NO es este? Lo prueba en un Ubuntu 22.04 recién creado, SIN VLC
# y SIN Java, que es justo lo que tiene el usuario que se lo baja.
#
#   ./packaging/smoke-test.sh [dist/ViGroove-x86_64.AppImage]
#
# Existe porque este fallo NO se ve al construir: `build-appimage.sh` termina tan feliz y el AppImage
# revienta en la máquina ajena con
#   "Unable to load library 'vlc': libidn.so.12: cannot open shared object file"
# — libvlc.so iba dentro, pero SU dependencia no. En el host (Arch) no se notaba: la ponía el sistema.
#
# `check-glibc.sh` mira los símbolos y dice en qué distros DEBERÍA arrancar. Esto lo arranca de verdad.
# Se complementan: uno es estático, el otro empírico.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# Se resuelve ANTES de metérselo a docker: una ruta relativa no significa lo mismo dentro.
APPIMAGE="$(realpath "${1:-$ROOT/dist/ViGroove-x86_64.AppImage}")"
[ -f "$APPIMAGE" ] || { echo "ERROR: no existe $APPIMAGE"; exit 1; }

command -v docker >/dev/null || { echo "ERROR: hace falta docker."; exit 1; }

# Las libs de aquí son EXACTAMENTE las que `build-appimage.sh` excluye a propósito (EXCLUDE_RE): glibc y
# la pila gráfica/audio, que deben ser las del anfitrión. Si el AppImage necesitara algo más, tiene que
# llevarlo dentro — y este test es el que lo destapa. Ojo: no instalar aquí nada de más "para que pase",
# porque entonces deja de probar lo que dice probar. Y VLC o Java aquí NO PINTAN NADA, nunca.
docker run --rm -i \
    -v "$APPIMAGE:/tmp/ViGroove.AppImage:ro" \
    ubuntu:22.04 bash -s <<'EOF'
set -euo pipefail
export DEBIAN_FRONTEND=noninteractive

echo "[1/5] Un escritorio pelado (ni VLC ni Java, a propósito)..."
apt-get update -qq
apt-get install -y -qq --no-install-recommends \
    xvfb libgl1 libegl1 libglib2.0-0 libpulse0 libasound2 libfontconfig1 libfreetype6 \
    libdbus-1-3 libudev1 libx11-6 libxext6 libxrender1 libxrandr2 libxi6 libxtst6 libxcb1 \
    > /dev/null
echo "     VLC instalado: $(dpkg -l 2>/dev/null | grep -c vlc || true) paquetes · java: $(command -v java || echo ninguno)"

echo "[2/5] Extrayendo (dentro no hay FUSE, así que no se monta: se extrae y se lanza su AppRun)..."
cd /tmp && /tmp/ViGroove.AppImage --appimage-extract > /dev/null

echo "[3/5] Arrancando bajo Xvfb..."
# La app es de escritorio y no termina sola: se lanza al fondo, se le da tiempo a abrir libVLC y se
# inspecciona su /proc/PID/maps, que dice QUÉ FICHERO se abrió realmente — no lo que creemos.
xvfb-run -a /tmp/squashfs-root/AppRun > /tmp/app.log 2>&1 &
APP_BG=$!
for _ in $(seq 1 40); do
    PID="$(pgrep -f 'squashfs-root/lib/runtime/bin/java|squashfs-root/bin/ViGroove' | head -1 || true)"
    [ -n "$PID" ] && grep -q "libvlccore" "/proc/$PID/maps" 2>/dev/null && break
    sleep 1
done

FAIL=0
if [ -z "${PID:-}" ] || ! kill -0 "$PID" 2>/dev/null; then
    echo "  ✗ el proceso no llegó a levantar o se murió"
    FAIL=1
else
    # De dónde salió libVLC: tiene que ser la del AppImage. Si aquí saliera /usr/lib, es que el test
    # está mintiendo (habría VLC instalado) — pero es que ni está.
    if grep -q "squashfs-root/usr/lib/libvlccore" "/proc/$PID/maps"; then
        echo "  ✓ libVLC cargada DESDE EL BUNDLE:"
        grep -oE "/tmp/squashfs-root/usr/lib/libvlc[^ ]*" "/proc/$PID/maps" | sort -u | sed 's/^/      /'
    else
        echo "  ✗ libVLC NO se cargó desde el bundle"
        FAIL=1
    fi
    PLUGINS_MAPPED="$(grep -c "squashfs-root/usr/lib/vlc/plugins" "/proc/$PID/maps" || true)"
    echo "  · plugins de VLC mapeados: $PLUGINS_MAPPED"
    # Lo enciende la app al abrirse, y tiene que seguir vivo: si no arranca, no suena nada de YouTube.
    for _ in $(seq 1 20); do pgrep -f 'python/server.py' > /dev/null && break; sleep 1; done
    sleep 3
    if pgrep -f 'python/server.py' > /dev/null; then
        echo "  ✓ yt-dlp encendido y esperando canciones"
    else
        echo "  ✗ la app no ha podido encender su yt-dlp"
        FAIL=1
    fi
    kill "$PID" 2>/dev/null || true
fi
wait "$APP_BG" 2>/dev/null || true

# El error de la lib que falta sale por el log de la app, no por el estado de salida.
if grep -qiE "cannot open shared object|UnsatisfiedLink|Unable to load library" /tmp/app.log; then
    echo "  ✗ falta una librería:"
    grep -iE "cannot open shared object|UnsatisfiedLink|Unable to load library" /tmp/app.log | head -5 | sed 's/^/      /'
    FAIL=1
fi

echo "[4/5] yt-dlp con el Python embebido..."
# Este contenedor NO tiene python3, que es justo lo que hace válida la prueba: si esto arranca, arranca con
# el Python 3.13 de dentro. `usr/bin/yt-dlp` es un wrapper que lo localiza en tiempo de ejecución (la ruta
# del montaje cambia cada vez), y si estuviera mal NADA en el build se enteraría — la app fallaría al
# reproducir, en casa del usuario.
echo "     python del sistema: $(command -v python3 || echo 'ninguno (correcto)')"
if VER="$(/tmp/squashfs-root/usr/bin/yt-dlp --version 2>&1)"; then
    echo "     ✓ yt-dlp $VER"
else
    echo "     ✗ el wrapper de yt-dlp no arranca:"; echo "$VER" | head -3 | sed 's/^/       /'; FAIL=1
fi
# Sin curl_cffi no hay impersonation, y entonces esto es PEOR que el binario de siempre: todo el cambio
# se justifica en tener paridad con él.
if /tmp/squashfs-root/usr/bin/yt-dlp --list-impersonate-targets 2>/dev/null | grep -q "curl_cffi$"; then
    echo "     ✓ impersonation (curl_cffi) disponible"
else
    echo "     ✗ sin impersonation: curl_cffi no cargó"; FAIL=1
fi

if [ "$(/tmp/squashfs-root/usr/lib/python/bin/qjs -e 'console.log(1 + 1)')" = 2 ]; then
    echo "     ✓ QuickJS"
else
    echo "     ✗ QuickJS no funciona: YouTube solo daría el principio de las canciones"; FAIL=1
fi

echo "[5/5] Módulos del JDK que llevó el runtime..."
# `modules(...)` en build.gradle.kts deja fuera 47 de los 68 del JDK, así que conviene comprobar que los
# que importan llegaron. `lib/runtime/release` lo declara: es lo que jlink metió de verdad.
#
# Aquí NO se puede lanzar `java` a pelo para probar más a fondo: jpackage se lleva `bin/` del runtime
# porque quien embebe la JVM es el lanzador `bin/ViGroove`. Que la lista sea SUFICIENTE se comprueba en
# `check-modules.sh`, que sí tiene un JDK con el que arrancar la app de verdad.
MODULES="$(grep -oP '^MODULES="\K[^"]+' /tmp/squashfs-root/lib/runtime/release)"
echo "     $(echo "$MODULES" | wc -w) módulos"
for m in java.desktop jdk.unsupported jdk.crypto.ec java.net.http java.sql jdk.charsets jdk.zipfs; do
    if echo "$MODULES" | tr ' ' '\n' | grep -qx "$m"; then
        echo "     ✓ $m"
    else
        echo "     ✗ falta $m"; FAIL=1
    fi
done

echo
if [ "$FAIL" -eq 0 ]; then
    echo "=> OK: arranca y suena en un Ubuntu 22.04 sin VLC ni Java."
else
    echo "=> FALLA. Log de la app:"
    tail -30 /tmp/app.log | sed 's/^/   /'
    exit 1
fi
EOF
