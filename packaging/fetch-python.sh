#!/usr/bin/env bash
#
# Prepara el Python 3.13 + yt-dlp que embebe el AppImage, en packaging/python/ (gitignorado).
#
#   ./packaging/fetch-python.sh          # no hace nada si ya está
#   ./packaging/fetch-python.sh --force  # rehacerlo desde cero
#
# POR QUÉ NO EL BINARIO `yt-dlp_linux` DE SIEMPRE: es un PyInstaller **onefile**, o sea un autoextraíble ya
# comprimido. Son 38,1 MB que con zstd-22 se quedan en 37,6 — un 2%: peso muerto incompresible, y el 26%
# del AppImage. Un árbol de Python son ficheros normales y sí comprime: 87 MB crudos → **28,7 MB**
# (medido con mksquashfs, mismos ajustes que el AppImage). Casi 9 MB menos.
#
# Pero lo que de verdad se compra no es el peso: es que **yt-dlp caduca en semanas** cuando YouTube lo
# rompe, y así actualizarlo es reemplazar un zipapp de 3 MB en vez de bajar 39.
#
# POR QUÉ 3.13 Y NO EL PYTHON DEL SISTEMA: el del sistema no está garantizado (ni Ubuntu 22.04 ni Debian 12
# pelados traen `python3`) y donde está suele ser 3.10, que yt-dlp ya marca **deprecado**. Y 3.13 en
# concreto porque el `curl_cffi` de yt-dlp —el impersonation que esquiva los 403 anti-bot— solo va con
# wheels compatibles, y el OpenSSL de 3.14 está bloqueado en algunos sitios. Es la misma conclusión a la
# que llegó Yoink por su cuenta.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="$ROOT/packaging/python"

# Todo FIJADO con su sha256, y ninguno a "latest". Dos motivos distintos:
#   - Reproducibilidad: construir dos veces el mismo commit tiene que dar lo mismo. Con `latest`, el
#     artefacto cambiaba según el día, y eso hace indepurable cualquier "pues antes funcionaba".
#   - Cadena de suministro: esto se descarga por la red y **se ejecuta**. Sin comprobar el hash, quien
#     controle la conexión (o un asset reemplazado) mete lo que quiera dentro del AppImage.
#
# Los hashes de Python y yt-dlp son los que publican ELLOS (`SHA256SUMS` / `SHA2-256SUMS`), no calculados
# aquí: si se calculan de lo que uno se acaba de bajar, se está verificando que lo bajado es lo bajado.
#
# Para subir versiones: cambiar el número, coger el hash de SU fichero de sumas, y correr con --force.
PY_RELEASE="20260623"
PY_VERSION="3.13.14"
PY_URL="https://github.com/astral-sh/python-build-standalone/releases/download/${PY_RELEASE}/cpython-${PY_VERSION}%2B${PY_RELEASE}-x86_64-unknown-linux-gnu-install_only_stripped.tar.gz"
PY_SHA256="459ed79967acc207bef2ff5124dac35d74d5108528e37b15395d14e2922f2c92"

# yt-dlp caduca en semanas cuando YouTube lo rompe, así que este pin es solo la SEMILLA: la app se baja
# zipapps nuevos a ~/.local/share/ViGroove (ver YtDlpUpdater.kt) y el wrapper los prefiere. Aquí se fija
# porque el build tiene que ser reproducible, no porque esta versión vaya a durar.
YTDLP_VERSION="2026.12.12"
YTDLP_URL="https://github.com/yt-dlp/yt-dlp/releases/download/${YTDLP_VERSION}/yt-dlp"
YTDLP_SHA256="64dc23fcd1838b1c085d20b4e60c63add7d8847f93348f58f28dc91ddf9a07cf"

# curl_cffi va atada a la versión de yt-dlp: cada yt-dlp solo acepta un rango y con otra se queda sin
# impersonation. Sin fijar, el build se rompió solo cuando salió la 0.17 (2026.07.04 llegaba a la 0.15).
# El rango está en `yt_dlp/networking/_curlcffi.py`, dentro del zipapp.
#
# Los hashes son los que publica PyPI de cada wheel (Linux x86_64, CPython 3.13). Las de Windows están en
# `windows/bundle.ps1`: subir las dos a la vez.
PY_REQUIREMENTS="\
curl_cffi==0.17.1 --hash=sha256:1772943383feef3e9d3234c0f7955a7a03de8ccf4b9d765a61d03fa3918bd232
cffi==2.1.1 --hash=sha256:a931079504ecc49efed7744c476a5c343a92fabf66dec2db95edb1b2fdc770e2
certifi==2026.11.20 --hash=sha256:7422df25243767b9877031a2248cb14d09ddac9beee846f4cef3d5c9191d488f
pycparser==3.0 --hash=sha256:b727414169a36b7d524c1c3e31839a521725078d7b2ff038656844266160a992"

# QuickJS resuelve el reto de JavaScript de YouTube. Sin él (y casi nadie tiene deno, que es lo único que busca yt-dlp)
# YouTube solo da el principio de muchas canciones. El hash es el que publica GitHub del archivo.
QJS_VERSION="0.19.0"
QJS_URL="https://github.com/quickjs-ng/quickjs/releases/download/v${QJS_VERSION}/qjs-linux-x86_64"
QJS_SHA256="a3ccc5e977de30b9441a9100fa07479f2e307330d9df6cd62dec0ea7e14393cb"

# Falla ANTES de usar nada: si el hash no cuadra, no se sabe QUÉ se ha bajado, así que no se toca.
verify() {
    local file="$1" expected="$2" what="$3"
    local actual; actual="$(sha256sum "$file" | cut -d" " -f1)"
    [ "$actual" = "$expected" ] && return 0
    echo "ERROR: el sha256 de $what no cuadra. No se usa."
    echo "  esperado: $expected"
    echo "  obtenido: $actual"
    echo "  Si has subido la versión a propósito, actualiza el hash en este script."
    exit 1
}

[ "${1:-}" = "--force" ] && rm -rf "$DEST"
if [ -d "$DEST" ]; then
    [ -x "$DEST/bin/qjs" ] || { echo "ERROR: packaging/python es de antes de incluir QuickJS: usa --force."; exit 1; }
    echo "python: ya está en packaging/python (--force para rehacerlo)"
    exit 0
fi

TMP="$(mktemp -d)"; trap 'rm -rf "$TMP"' EXIT

echo "[1/4] Bajando CPython ${PY_VERSION} (python-build-standalone)..."
curl -fsSL "$PY_URL" -o "$TMP/py.tgz"
verify "$TMP/py.tgz" "$PY_SHA256" "CPython ${PY_VERSION}"
mkdir -p "$TMP/py"
tar -xzf "$TMP/py.tgz" -C "$TMP/py" --strip-components=1
echo "      crudo: $(du -sm "$TMP/py" | cut -f1) MB · sha256 OK"

echo "[2/4] Bajando el zipapp de yt-dlp ${YTDLP_VERSION} (3 MB, no el binario de 39) y QuickJS ${QJS_VERSION}..."
curl -fsSL "$YTDLP_URL" -o "$TMP/py/yt-dlp"
verify "$TMP/py/yt-dlp" "$YTDLP_SHA256" "yt-dlp ${YTDLP_VERSION}"
chmod +x "$TMP/py/yt-dlp"
curl -fsSL "$QJS_URL" -o "$TMP/py/bin/qjs"
verify "$TMP/py/bin/qjs" "$QJS_SHA256" "QuickJS ${QJS_VERSION}"
chmod +x "$TMP/py/bin/qjs"

echo "[3/4] Instalando curl_cffi..."
# Con el python DEL ÁRBOL, no con el del sistema: así baja la wheel de SU versión y ABI.
# Sin esto, yt-dlp responde `curl_cffi (unavailable)` y se queda SIN impersonation — o sea, peor que el
# binario de siempre. Es el motivo de que la versión de Python importe.
echo "$PY_REQUIREMENTS" > "$TMP/requirements.txt"
"$TMP/py/bin/python3.13" -m ensurepip --default-pip > /dev/null 2>&1
"$TMP/py/bin/python3.13" -m pip install --quiet --no-cache-dir --no-compile \
    --only-binary :all: --require-hashes -r "$TMP/requirements.txt"

echo "[4/4] Podando (lo que no hace falta para ejecutar yt-dlp)..."
cd "$TMP/py"
# `bin/python3.13` es ESTÁTICO: no enlaza libpython (verificado con ldd), así que la .so de 30 MB es un
# duplicado íntegro. Solo la usa el stub `libpython3.so`, que se va con ella.
rm -f  lib/libpython3.13.so.1.0 lib/libpython3.so
rm -rf lib/python3.13/{test,idlelib,tkinter,lib2to3,ensurepip,turtledemo} lib/python3.13/config-* include share
rm -f  lib/libtcl*.so lib/libtk*.so
rm -rf lib/tcl8* lib/tk8* lib/tcl9* lib/tk9* lib/itcl* lib/thread*
rm -f  lib/python3.13/lib-dynload/_tkinter*.so lib/python3.13/lib-dynload/_dbm*.so
# rich/pygments/markdown_it/mdurl los arrastra **pip**, no yt-dlp ni curl_cffi. pip ya cumplió su función.
# Ojo con los `dist-info`: NO se llaman como el paquete (markdown_it → `markdown_it_py-4.2.0.dist-info`),
# así que se borran por separado o se quedan huérfanos — y un dist-info suelto miente sobre lo que se
# distribuye, que es justo lo que consulta la revisión de licencias.
rm -rf lib/python3.13/site-packages/{pip,rich,pygments,markdown_it,mdurl}
rm -rf lib/python3.13/site-packages/{pip,rich,pygments,markdown_it,markdown_it_py,mdurl}-*.dist-info
find . -name "__pycache__" -type d -prune -exec rm -rf {} + 2>/dev/null || true
find . -name "*.a" -delete 2>/dev/null || true

# Red de seguridad: si la poda se lleva el impersonation, el AppImage sale peor que con el binario de
# antes y encima sin avisar. Mejor fallar aquí. (`|| true`: sin red esto no concluye nada.)
if ! ./bin/python3.13 ./yt-dlp --list-impersonate-targets 2>/dev/null | grep -q "curl_cffi$"; then
    echo "ERROR: yt-dlp se quedó sin impersonation (curl_cffi). Sin él, esto no aporta nada sobre yt-dlp_linux."
    ./bin/python3.13 ./yt-dlp --list-impersonate-targets 2>&1 | head -5
    exit 1
fi

mkdir -p "$(dirname "$DEST")"
mv "$TMP/py" "$DEST"
echo "Listo: packaging/python · $(du -sm "$DEST" | cut -f1) MB crudos (~29 MB ya dentro del AppImage)"
