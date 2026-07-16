#!/bin/bash
# Construye ViGroove-x86_64.AppImage a partir del app-image de jpackage,
# embebiendo libVLC + sus plugins + yt-dlp. Requiere haber corrido antes:
#   ./gradlew :composeApp:createDistributable
#
# Las herramientas (appimagetool, yt-dlp) se descargan solas a packaging/ si no están
# (ambas están gitignoradas: son binarios, no fuente).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APP="$ROOT/composeApp/build/compose/binaries/main/app/ViGroove"
STAGE="$ROOT/build/AppDir"
OUT="$ROOT/dist/ViGroove-x86_64.AppImage"
APPIMAGETOOL="${APPIMAGETOOL:-$ROOT/packaging/appimagetool}"
PYTHON_DIR="${PYTHON_DIR:-$ROOT/packaging/python}"

[ -d "$APP" ] || { echo "No existe el app-image ($APP). Corre createDistributable primero."; exit 1; }

# Fijado a la 1.9.1 con su hash, no a `continuous`: eso último es literalmente un blanco móvil — cambia sin
# avisar, así que el mismo commit daba AppImages distintos según el día. Y esto se descarga y se EJECUTA,
# o sea que sin verificar el hash cualquiera que controle la red decide qué construye el build.
# appimagetool no publica checksums, así que este se calculó de la release y se fija aquí.
# Para subirlo: cambiar versión y hash a la vez, y comprobar que la nueva sigue aceptando `--comp zstd`.
APPIMAGETOOL_VERSION="1.9.1"
APPIMAGETOOL_SHA256="ed4ce84f0d9caff66f50bcca6ff6f35aae54ce8135408b3fa33abfc3cb384eb0"

echo "[1/7] Herramientas..."
if [ ! -x "$APPIMAGETOOL" ]; then
    echo "     descargando appimagetool ${APPIMAGETOOL_VERSION}..."
    # OJO con el repo: `AppImage/AppImageKit` está ARCHIVADO y solo hace gzip. Este es el vivo, y hace
    # zstd. Tienen que coincidir el de aquí y el del Dockerfile.build, o el AppImage sale distinto según
    # dónde se construya.
    curl -fsSL -o "$APPIMAGETOOL" \
        "https://github.com/AppImage/appimagetool/releases/download/${APPIMAGETOOL_VERSION}/appimagetool-x86_64.AppImage"
    actual="$(sha256sum "$APPIMAGETOOL" | cut -d' ' -f1)"
    if [ "$actual" != "$APPIMAGETOOL_SHA256" ]; then
        rm -f "$APPIMAGETOOL"   # que no se quede cacheado algo que no sabemos qué es
        echo "ERROR: el sha256 de appimagetool no cuadra."
        echo "  esperado: $APPIMAGETOOL_SHA256"
        echo "  obtenido: $actual"
        exit 1
    fi
    chmod +x "$APPIMAGETOOL"
fi

echo "[2/7] Preparando AppDir..."
rm -rf "$STAGE"; mkdir -p "$STAGE/usr/lib" "$STAGE/usr/bin"
cp -a "$APP/." "$STAGE/"                       # bin/ + lib/ (JRE + app)

echo "[3/7] Metadatos (AppRun, .desktop, icono)..."
cp "$ROOT/packaging/AppRun" "$STAGE/AppRun"; chmod +x "$STAGE/AppRun"
cp "$ROOT/packaging/ViGroove.desktop" "$STAGE/ViGroove.desktop"
cp "$ROOT/composeApp/src/desktopMain/resources/vigroove.png" "$STAGE/vigroove.png"

echo "[4/7] Embebiendo libVLC + plugins..."
# Dónde vive libVLC depende de la distro: Arch lo pone en /usr/lib y Debian/Ubuntu en la ruta
# multiarch /usr/lib/x86_64-linux-gnu. Se detecta en vez de asumir, para que este mismo script sirva
# en el host Y dentro del contenedor de build (ver build-in-container.sh).
VLC_LIBDIR=""
for d in /usr/lib /usr/lib/x86_64-linux-gnu /usr/lib64; do
    if compgen -G "$d/libvlc.so*" > /dev/null; then VLC_LIBDIR="$d"; break; fi
done
[ -n "$VLC_LIBDIR" ] || { echo "ERROR: no se encontró libVLC en el sistema."; exit 1; }
[ -d "$VLC_LIBDIR/vlc/plugins" ] || { echo "ERROR: no se encontraron los plugins en $VLC_LIBDIR/vlc/plugins."; exit 1; }
echo "     libVLC encontrado en: $VLC_LIBDIR"

# SIN `|| true`: si falta libVLC, es mejor fallar que publicar un AppImage que no suena.
cp -aL "$VLC_LIBDIR"/libvlc.so* "$STAGE/usr/lib/"
cp -aL "$VLC_LIBDIR"/libvlccore.so* "$STAGE/usr/lib/"
cp -a "$VLC_LIBDIR/vlc" "$STAGE/usr/lib/vlc"   # incluye plugins/
# El caché de plugins lo genera el host para SU ruta: VLC lo rechazaría y reescanearía igual.
rm -f "$STAGE/usr/lib/vlc/plugins/plugins.dat"
[ -f "$STAGE/usr/lib/libvlc.so.5" ] || { echo "ERROR: no se embebió libVLC."; exit 1; }

# --- Poda: esto es un reproductor SOLO DE AUDIO -------------------------------------------------
# Se copian los 390 plugins de VLC y luego se quitan los que no pueden hacer falta. No es por peso
# (son 14 MB de 160), sino por dos motivos de fondo:
#   1) LICENCIAS: entre ellos van x264/x265 y dvdnav/dvdread, que son **GPL**. Sin ellos, lo que se
#      distribuye de VLC es LGPL-2.1 y el cumplimiento se simplifica muchísimo.
#   2) DEPENDENCIAS: cada plugin arrastra sus libs del sistema (libvpx, libdav1d, VA-API, X11…).
#      Menos plugins = cierre de dependencias más pequeño, que es EL bloqueante para que suene fuera
#      de Arch.
# Se podan solo categorías inequívocamente de vídeo/salida/streaming. Ante la duda, se conserva:
# `codec`, `demux`, `access`, `packetizer`, `stream_filter`, `misc`, `meta_engine`… se quedan enteros
# porque el audio los usa (p.ej. `libavcodec_plugin` decodifica audio Y vídeo).
PLUGINS="$STAGE/usr/lib/vlc/plugins"
BEFORE=$(find "$PLUGINS" -name '*.so' | wc -l)
for cat in video_output video_filter video_chroma video_splitter vdpau vaapi visualization \
           spu text_renderer stream_out mux access_output control notify gui; do
    rm -rf "$PLUGINS/$cat"
done
# Códecs de SOLO vídeo que viven en `codec/` (aquí están los GPL: x264/x265).
find "$PLUGINS/codec" -type f \( -name '*x26[45]*' -o -name '*theora*' -o -name '*vpx*' -o -name '*daala*' \
     -o -name '*schroedinger*' -o -name '*png*' -o -name '*jpeg*' -o -name '*svg*' -o -name '*aom*' \
     -o -name '*dav1d*' -o -name '*rav1e*' \) -delete 2>/dev/null || true
# DVD (GPL) — no pinta nada en un reproductor de música.
find "$PLUGINS" -type f \( -name '*dvdnav*' -o -name '*dvdread*' -o -name '*bluray*' -o -name '*vcd*' \) -delete 2>/dev/null || true

# --- Fuera FFmpeg: **-82 MB**, el mayor recorte de todos --------------------------------------------
# `libavcodec` es un decodificador de TODO, y por eso arrastra un árbol enorme de codificadores de VÍDEO
# que aquí no pintan nada: x265 (16 MB), libaom (6 MB), codec2 (15 MB), librsvg (11 MB), ICU (29 MB)…
# El propio libavcodec son otros 15.
#
# Y no hace falta: VLC trae decodificadores NATIVOS de todo lo que reproduce esta app —
#   mpg123 (MP3) · faad (AAC, que es lo que sirve YouTube) · opus (los .webm de yt-dlp) · flac · vorbis.
#
# VERIFICADO reproduciendo de verdad, sin FFmpeg, los tres formatos que importan: un MP3 local, un
# `.webm` bajado por la propia app de YouTube, y un MP4 con audio AAC. Los tres decodifican.
#
# QUÉ SE PIERDE (decisión consciente): formatos raros que solo FFmpeg cubre — WMA, ALAC, APE… Si algún
# día hay que soportarlos, se quita esta poda y el AppImage vuelve a engordar ~82 MB. Es el trade-off.
find "$PLUGINS" -name "*.so" | while read -r f; do
    objdump -p "$f" 2>/dev/null \
        | grep -qE "NEEDED.*(libavcodec|libavformat|libavutil|libswscale|libswresample)" && rm -f "$f"
done || true

AFTER=$(find "$PLUGINS" -name '*.so' | wc -l)
echo "     plugins: $BEFORE -> $AFTER (podados $((BEFORE-AFTER)) de vídeo/streaming/GPL/FFmpeg)"

# Red de seguridad: si la poda se lleva por delante lo que hace sonar el audio, mejor fallar el build
# que publicar un AppImage mudo. Son los decodificadores NATIVOS de los formatos que usa la app.
for must in "codec/libmpg123_plugin.so:MP3" "codec/libfaad_plugin.so:AAC (YouTube)" \
            "codec/libopus_plugin.so:Opus (.webm de yt-dlp)" "codec/libflac_plugin.so:FLAC" \
            "codec/libvorbis_plugin.so:Vorbis" "audio_output/libpulse_plugin.so:salida de audio" \
            "demux/libmp4_plugin.so:contenedor mp4"; do
    f="${must%%:*}"; what="${must##*:}"
    [ -f "$PLUGINS/$f" ] || { echo "ERROR: la poda se llevó $f ($what)."; exit 1; }
done
echo "     libVLC: $(ls "$STAGE/usr/lib/" | grep -c libvlc) libs"

# --- Cierre de dependencias ---------------------------------------------------------------------
# Embeber libVLC no basta: ella y sus plugins enlazan con medio sistema (libidn, gnutls, libavcodec,
# dav1d…). VERIFICADO en un Ubuntu 22.04 limpio: la app arrancaba y moría con
#   "Unable to load library 'vlc': libidn.so.12: cannot open shared object file"
# porque `libvlc.so` estaba, pero SU dependencia no. Hay que copiar el árbol entero.
#
# Se excluye lo que cualquier equipo con escritorio tiene y NO debe empaquetarse: glibc y compañía
# (empaquetarlas rompe más de lo que arregla: se mezclarían con el loader del sistema) y la pila
# gráfica/X11, que debe ser la del anfitrión para hablar con SU servidor gráfico y SUS drivers.
echo "[5/7] Cierre de dependencias de libVLC..."
EXCLUDE_RE='^(ld-linux.*|libc|libm|libdl|libpthread|librt|libutil|libnsl|libresolv|libgcc_s|libstdc\+\+|'
EXCLUDE_RE+='libX.*|libxcb.*|libGL.*|libEGL.*|libGLX.*|libGLdispatch|libdrm|libgbm|libwayland.*|'
EXCLUDE_RE+='libgio-2\.0|libglib-2\.0|libgobject-2\.0|libgmodule-2\.0|libpulse.*|libasound|libjack.*|'
EXCLUDE_RE+='libfontconfig|libfreetype|libz|libselinux|libudev|libsystemd|libdbus-1)\.so.*$'

copied=0
# Se itera hasta que no aparezcan deps nuevas: las libs copiadas tienen a su vez las suyas.
for pass in 1 2 3 4; do
    new=0
    while read -r lib path; do
        [[ "$lib" =~ $EXCLUDE_RE ]] && continue
        [ -f "$STAGE/usr/lib/$lib" ] && continue
        [ -f "$path" ] || continue
        cp -aL "$path" "$STAGE/usr/lib/$lib" 2>/dev/null && { new=$((new+1)); copied=$((copied+1)); }
    done < <(
        { ldd "$STAGE"/usr/lib/libvlc.so.5 "$STAGE"/usr/lib/libvlccore.so.9 2>/dev/null
          find "$STAGE/usr/lib/vlc/plugins" -name "*.so" -exec ldd {} \; 2>/dev/null
          find "$STAGE/usr/lib" -maxdepth 1 -name "*.so*" -exec ldd {} \; 2>/dev/null
        } | grep "=> /" | awk '{print $1, $3}' | sort -u
    )
    [ "$new" -eq 0 ] && break
done
echo "     libs embebidas: $copied (excluidas glibc y la pila gráfica: deben ser las del sistema)"

# --- Poda de huérfanas: marcado y barrido -------------------------------------------------------
# Se recorre el grafo `NEEDED` desde las raíces DE VERDAD —libVLC y los plugins que sobrevivieron a la
# poda— y se borra lo que no se alcanza.
#
# Que quede algo huérfano no es un despiste, es estructural: `ldd` imprime el cierre **transitivo
# entero**, así que por él se cuelan las dependencias privadas de las libs que EXCLUIMOS. libpcre2 entra
# porque la pide libglib, libasyncns porque la pide libpulse… y ni libglib ni libpulse se empaquetan, así
# que sus copias se quedan dentro sin que nadie las abra. Borrarlas es además lo más SEGURO: si se
# quedan, el LD_LIBRARY_PATH del AppImage puede colárselas a la libglib DEL SISTEMA y mezclar versiones.
#
# Ojo con volver a la versión anterior, que preguntaba "¿me referencia alguien?" con
# `if ! … | grep -q "NEEDED $name"`: **borraba las 103**, dejando solo libvlc*. Con `pipefail`, acertar
# el grep es indistinguible de fallar — `grep -q` corta al primer acierto, `objdump` muere de SIGPIPE
# (141), y la tubería devuelve 141 aunque el patrón estuviera. Las dos ramas del `if` daban lo mismo.
declare -A reachable=()
frontier=( "$STAGE"/usr/lib/libvlc*.so* )
while IFS= read -r p; do frontier+=( "$p" ); done < <(find "$PLUGINS" -name "*.so")
while [ "${#frontier[@]}" -gt 0 ]; do
    next=()
    while IFS= read -r name; do
        [ -n "${reachable[$name]:-}" ] && continue
        reachable[$name]=1
        # Solo se sigue hacia DENTRO del bundle: lo que resuelva contra el sistema (libglib, libpulse…)
        # no arrastra nada nuestro, que es justo lo que se quiere detectar.
        if [ -f "$STAGE/usr/lib/$name" ]; then next+=( "$STAGE/usr/lib/$name" ); fi
    done < <(objdump -p "${frontier[@]}" 2>/dev/null | awk '/NEEDED/ {print $2}' | sort -u)
    frontier=( ${next[@]+"${next[@]}"} )
done

orphans=0
for lib in "$STAGE"/usr/lib/*.so*; do
    name="$(basename "$lib")"
    # El motor se queda aunque no lo alcance nadie: vlcj lo abre por dlopen, no por NEEDED.
    case "$name" in libvlc*|libvlccore*) continue;; esac
    [ -n "${reachable[$name]:-}" ] && continue
    rm -f "$lib"; orphans=$((orphans+1))
done
echo "     huérfanas podadas: $orphans · usr/lib final: $(du -sm "$STAGE/usr/lib" | cut -f1) MB"

# --- Red de seguridad: el bundle tiene que CERRAR SOBRE SÍ MISMO --------------------------------
# Cada `NEEDED` de cada lib y cada plugin debe estar (a) dentro del AppDir, o (b) en EXCLUDE_RE, o sea
# puesto por el sistema. Cualquier otra cosa es una lib que se pide y no está, y eso NO se ve al
# construir: el AppImage se genera tan feliz y revienta en la máquina del usuario con
#   "Unable to load library 'vlc': libidn.so.12: cannot open shared object file"
# Descubrir eso costó levantar un Ubuntu limpio; este chequeo lo caza aquí. Y es el que habría pillado
# de inmediato que la poda de huérfanas se estaba llevando las 103.
missing=""
while IFS= read -r name; do
    [ -f "$STAGE/usr/lib/$name" ] && continue
    [[ "$name" =~ $EXCLUDE_RE ]] && continue
    missing+="       $name"$'\n'
done < <( { ls "$STAGE"/usr/lib/*.so*; find "$PLUGINS" -name "*.so"; } \
          | xargs objdump -p 2>/dev/null | awk '/NEEDED/ {print $2}' | sort -u )
[ -z "$missing" ] || {
    echo "ERROR: el bundle pide libs que no lleva y que el sistema no garantiza:"
    printf '%s' "$missing"
    echo "     O se embeben (quitarlas de EXCLUDE_RE), o la poda de arriba se pasó de frenada."
    exit 1
}
echo "     cierre verificado: cada NEEDED está dentro o lo pone el sistema"

echo "[6/7] Embebiendo Python + yt-dlp..."
# Va DESPUÉS del cierre de dependencias a propósito: aquel escanea `usr/lib` con `-maxdepth 1`, así que el
# árbol de Python (que cuelga de `usr/lib/python/`) ni le estorba ni acaba podado por huérfano.
"$ROOT/packaging/fetch-python.sh"
cp -a "$PYTHON_DIR" "$STAGE/usr/lib/python"

# `usr/bin/yt-dlp` es un WRAPPER, no el binario. Así `YtDlp.kt` sigue buscando lo mismo de siempre y no se
# entera de nada: para él sigue habiendo un `yt-dlp` ejecutable donde esperaba.
# Tiene que resolverse en tiempo de ejecución (`readlink -f "$0"`) porque el AppImage se monta cada vez en
# un /tmp/.mount_XXXX distinto: no hay ninguna ruta que se pueda escribir aquí.
cat > "$STAGE/usr/bin/yt-dlp" <<'WRAPPER'
#!/bin/sh
# yt-dlp con el Python EMBEBIDO, nunca el del sistema: puede no existir (ni Ubuntu 22.04 ni Debian 12
# pelados traen python3) y donde está suele ser 3.10, que yt-dlp ya marca deprecado.
HERE="$(dirname "$(readlink -f "$0")")"

# El zipapp actualizado manda sobre el que viene dentro. YouTube rompe yt-dlp cada pocas semanas y el
# AppImage es de SOLO LECTURA, así que la app se baja los nuevos aquí (ver YtDlpUpdater.kt). Sin esto,
# cada release nacería con fecha de caducidad y no habría forma de arreglarla sin republicar.
ZIPAPP="${XDG_DATA_HOME:-$HOME/.local/share}/ViGroove/yt-dlp.pyz"
[ -f "$ZIPAPP" ] || ZIPAPP="$HERE/../lib/python/yt-dlp"

exec "$HERE/../lib/python/bin/python3.13" "$ZIPAPP" "$@"
WRAPPER
chmod +x "$STAGE/usr/bin/yt-dlp"
echo "     python + yt-dlp: $(du -sm "$STAGE/usr/lib/python" | cut -f1) MB crudos"

echo "[7/7] appimagetool..."
mkdir -p "$ROOT/dist"
# Se genera a un fichero APARTE y luego se renombra encima. Escribir directo sobre el destino falla con
#   Could not open regular file for writing as destination: Text file busy
# en cuanto tienes el AppImage ANTERIOR abierto — el kernel no deja escribir un ejecutable en ejecución
# (ETXTBSY), y reconstruir mientras pruebas la versión de antes es lo más normal del mundo.
#
# `mv` no tiene ese problema: sustituye la entrada del directorio, y el proceso que ya estaba corriendo
# se queda con su inodo hasta que lo cierres. Va en el mismo sistema de ficheros, así que es atómico:
# nunca hay un AppImage a medio escribir.
OUT_TMP="$OUT.new"
rm -f "$OUT_TMP"
# `--comp zstd` explícito en vez de fiarse del defecto: así no depende de qué appimagetool se pille, y si
# alguien vuelve a poner el de AppImageKit (que solo hace gzip) esto falla en vez de publicar en silencio
# un AppImage 15 MB más gordo. `-b 1M` (el defecto de squashfs son 128K) da bloques más grandes, que
# comprimen bastante mejor: aquí valen otros ~10 MB.
ARCH=x86_64 "$APPIMAGETOOL" --no-appstream --comp zstd \
    --mksquashfs-opt -b --mksquashfs-opt 1M \
    --mksquashfs-opt -Xcompression-level --mksquashfs-opt 22 \
    "$STAGE" "$OUT_TMP"
mv -f "$OUT_TMP" "$OUT"
echo "Listo: $OUT"
ls -la "$OUT"
