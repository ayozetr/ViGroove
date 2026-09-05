<#
.SYNOPSIS
    Mete libVLC + sus plugins + Python + yt-dlp dentro del app-image de jpackage, en Windows.

.DESCRIPTION
    El equivalente de `build-appimage.sh`, y por el mismo motivo: jpackage empaqueta **solo la JVM y los
    jars**. Sin este paso el .exe arranca y muere sin ventana — `VlcjPlayerController` construye
    `AudioPlayerComponent()` en cuanto se abre la app, y sin `libvlc.dll` eso es un UnsatisfiedLinkError.

    Antes:  .\gradlew.bat :composeApp:createDistributable
    Luego:  .\packaging\windows\bundle.ps1

    Diferencias con Linux que NO son opcionales:
      · No hay AppRun. En Windows no se puede fijar `VLC_PLUGIN_PATH` por entorno antes de arrancar, así que
        libVLC se localiza desde el código: `VlcDiscovery` ya busca `<raíz>\vlc\libvlc.dll` — por eso las
        DLL van EXACTAMENTE ahí, y no donde parezca más bonito.
      · yt-dlp se invoca por ruta absoluta (`YtDlp.path`), que ya contempla `yt-dlp.exe` por `PATHEXT`.
#>
[CmdletBinding()]
param(
    # Instalación de VLC de donde copiar las DLL. Se usa la del sistema: es la del MISMO 3.0.x que en Linux.
    [string]$VlcDir = "C:\Program Files\VideoLAN\VLC",
    [string]$AppDir = "composeApp\build\compose\binaries\main\app\ViGroove",
    # Vacío = se LEE de `composeApp/build.gradle.kts`, que es la fuente. Así no hay dos números que
    # sincronizar a mano. Se pasa a mano solo para iterar: reinstalar la MISMA versión encima de una
    # instalación existente **no hace nada** (Windows Installer ve el mismo producto y se cierra al
    # instante, que parece un instalador roto).
    [string]$Version = ""
)

$ErrorActionPreference = "Stop"
$root = Resolve-Path (Join-Path $PSScriptRoot "..\..")
Set-Location $root

if (-not (Test-Path $AppDir)) {
    throw "No existe el app-image ($AppDir). Corre antes: .\gradlew.bat :composeApp:createDistributable"
}
if (-not (Test-Path (Join-Path $VlcDir "libvlc.dll"))) {
    throw "No se encontró libvlc.dll en $VlcDir. Instala VLC (choco install vlc) o pasa -VlcDir."
}

Write-Host "[1/4] libVLC ->  $AppDir\vlc"
# `<raíz>\vlc\` porque es donde mira `VlcDiscovery.kt`. Cambiar esta ruta rompe el arranque en Windows.
$dest = Join-Path $AppDir "vlc"
New-Item -ItemType Directory -Force -Path $dest | Out-Null
Copy-Item (Join-Path $VlcDir "libvlc.dll")     $dest -Force
Copy-Item (Join-Path $VlcDir "libvlccore.dll") $dest -Force
Copy-Item (Join-Path $VlcDir "plugins") $dest -Recurse -Force
# **Fuera la caché de plugins**, igual que en Linux (`build-appimage.sh`). `plugins.dat` guarda las rutas
# ABSOLUTAS de la máquina donde se generó (`C:\Program Files\VideoLAN\VLC\plugins`), así que al copiarla
# aquí VLC la lee, busca los plugins donde dice, no encuentra ninguno y se queda **sin decodificadores**:
# la app arranca, la interfaz va, y al dar al play sale "playback error". Sin el fichero, VLC reescanea su
# carpeta y funciona.
Remove-Item (Join-Path $dest "plugins\plugins.dat") -Force -EA SilentlyContinue

Write-Host "[2/4] Podando plugins (esto es un reproductor SOLO de audio)"
# Mismo criterio que en Linux, y por los mismos dos motivos: **licencias** (x264/x265 y dvdnav son GPL; sin
# ellos lo que se distribuye de VLC es LGPL) y **peso**. Ante la duda se CONSERVA: `codec`, `demux`,
# `access`, `audio_*`… se quedan enteros porque el audio los usa.
$plugins = Join-Path $dest "plugins"
$antes = (Get-ChildItem $plugins -Recurse -Filter *.dll).Count
foreach ($cat in @("video_output","video_filter","video_chroma","video_splitter","vdpau","visualization",
                   "spu","text_renderer","stream_out","mux","access_output","control","notify","gui")) {
    Remove-Item (Join-Path $plugins $cat) -Recurse -Force -EA SilentlyContinue
}
Get-ChildItem $plugins -Recurse -Filter *.dll |
    Where-Object { $_.Name -match "x26[45]|theora|vpx|daala|schroedinger|png|jpeg|svg|aom|dav1d|rav1e|dvdnav|dvdread|bluray|vcd" } |
    Remove-Item -Force -EA SilentlyContinue
$despues = (Get-ChildItem $plugins -Recurse -Filter *.dll).Count
Write-Host "      plugins: $antes -> $despues"

# Red de seguridad: si la poda se lleva un decodificador que la app necesita, mejor fallar aquí que publicar
# un instalador mudo. Son los mismos que se comprueban en Linux.
foreach ($must in @("codec\libmpg123_plugin.dll","codec\libfaad_plugin.dll","codec\libopus_plugin.dll",
                    "codec\libflac_plugin.dll","codec\libvorbis_plugin.dll","demux\libmp4_plugin.dll")) {
    if (-not (Test-Path (Join-Path $plugins $must))) { throw "La poda se llevó $must. Abortando." }
}

Write-Host "[3/4] Python + yt-dlp"
# Igual que en Linux: el zipapp de yt-dlp (3 MB) sobre un Python embebido, en vez del binario de 39 MB que
# es un PyInstaller ya comprimido. Aquí se usa el **embeddable** oficial de Windows, que es justo esto:
# un intérprete mínimo pensado para empotrar.
$py = Join-Path $AppDir "python"
if (-not (Test-Path (Join-Path $py "python.exe"))) {
    New-Item -ItemType Directory -Force -Path $py | Out-Null
    $ProgressPreference = "SilentlyContinue"
    $pyZip = Join-Path $env:TEMP "python-embed.zip"
    Invoke-WebRequest -UseBasicParsing -OutFile $pyZip `
        -Uri "https://www.python.org/ftp/python/3.13.14/python-3.13.14-embed-amd64.zip"
    # sha256 FIJADO (como en Linux fetch-python.sh/build-appimage.sh): esto se descarga y se EJECUTA dentro
    # del .exe distribuido; sin verificar, un MITM/asset comprometido inyecta código. También hace de tripwire
    # si alguien sube la versión sin actualizar el hash (el build falla en vez de empaquetar otra cosa).
    $pyHash = (Get-FileHash $pyZip -Algorithm SHA256).Hash.ToLower()
    if ($pyHash -ne "90b4e5b9898b72d744650524bff92377c367f44bd5fbd09e3148656c080ad907") {
        Remove-Item $pyZip -Force
        throw "El sha256 del Python embeddable no cuadra (obtenido $pyHash)."
    }
    Expand-Archive -Path $pyZip -DestinationPath $py -Force
    Remove-Item $pyZip -Force
}
# El zipapp, con su versión FIJADA (igual que `fetch-python.sh`): un build reproducible no puede depender de
# qué se publicó hoy.
$ytdlp = Join-Path $AppDir "yt-dlp.pyz"
if (-not (Test-Path $ytdlp)) {
    Invoke-WebRequest -UseBasicParsing -OutFile $ytdlp `
        -Uri "https://github.com/yt-dlp/yt-dlp/releases/download/2026.07.04/yt-dlp"
    # Mismo sha256 que fija Linux (fetch-python.sh YTDLP_SHA256): mismo fichero. Verifica cadena de suministro
    # y hace de tripwire si la versión de aquí y la de fetch-python.sh se desincronizan.
    $ytHash = (Get-FileHash $ytdlp -Algorithm SHA256).Hash.ToLower()
    if ($ytHash -ne "495be29ff4d9d4e9be7eabdfef225221e5d5282e77f2f505abc6dca80349f3fd") {
        Remove-Item $ytdlp -Force
        throw "El sha256 de yt-dlp no cuadra (obtenido $ytHash)."
    }
}
# Un `.cmd`, no un `.exe`: el bundle no trae el binario de yt-dlp (PyInstaller, 39 MB), sino el zipapp
# sobre el Python embebido — este fichero es lo que los une, igual que el wrapper del AppImage.
#
# **`YtDlp.kt` tiene que conocer este nombre.** Solo buscaba `yt-dlp.exe`, así que no encontraba nada y cada
# reproducción moría con "playback error". Ahora prueba `.exe` y `.cmd`; si se renombra esto, hay que tocar
# `binaryNames` allí.
@"
@echo off
rem yt-dlp con el Python EMBEBIDO, nunca el del sistema: puede no estar instalado.
rem El zipapp actualizado por YtDlpUpdater manda sobre el embebido (solo lectura), igual que el wrapper de
rem Linux: sin esto, el auto-update NO tenía efecto en Windows y la app quedaba rota cuando YouTube rompía
rem la version fijada, pese a decir "Updated". AppDirs.data en Windows = %APPDATA%\ViGroove.
set "ZIPAPP=%APPDATA%\ViGroove\yt-dlp.pyz"
if not exist "%ZIPAPP%" set "ZIPAPP=%~dp0yt-dlp.pyz"
"%~dp0python\python.exe" "%ZIPAPP%" %*
"@ | Set-Content -Path (Join-Path $AppDir "yt-dlp.cmd") -Encoding ASCII

Write-Host "[4/5] Comprobando el bundle"
$vlcOk = (Test-Path (Join-Path $dest "libvlc.dll")) -and (Test-Path (Join-Path $dest "libvlccore.dll"))
$cacheOk = -not (Test-Path (Join-Path $dest "plugins\plugins.dat"))
Write-Host "      sin plugins.dat: $cacheOk"
if (-not $cacheOk) { throw "Quedó plugins.dat: VLC no encontraría los plugins y no sonaría nada." }
$pyOk  = Test-Path (Join-Path $py "python.exe")
Write-Host "      libVLC:  $vlcOk"
Write-Host "      python:  $pyOk"
Write-Host "      yt-dlp:  $(Test-Path $ytdlp)"
$ficheros = (Get-ChildItem $AppDir -Recurse -File).Count
Write-Host "      tamaño:  $([math]::Round((Get-ChildItem $AppDir -Recurse | Measure-Object Length -Sum).Sum / 1MB)) MB · $ficheros ficheros"
if (-not ($vlcOk -and $pyOk)) { throw "Falta algo del bundle." }

Write-Host "[5/5] Instalador .exe con jpackage --app-image"
# **NO se usa `gradlew packageMsi`**, y esto es lo importante de todo el script: esa tarea **reconstruye el
# app-image desde cero** antes de empaquetar, así que se lleva por delante todo lo que acabamos de meter.
# Comprobado: salía un MSI de 326 ficheros / 155 MB cuando el app-image con bundle tiene 575 / 250 MB —
# faltaban exactamente los 213 de VLC y los 34 de Python, y el instalador producía una app que no suena.
#
# `--app-image` le dice a jpackage que empaquete ESTE directorio tal cual, sin regenerarlo. Es la única
# forma de que el bundle llegue al instalador.
if (-not $Version) {
    $gradle = Get-Content (Join-Path $root "composeApp\build.gradle.kts") -Raw
    if ($gradle -match 'packageVersion\s*=\s*"([^"]+)"') { $Version = $Matches[1] }
    else { throw "No se pudo leer packageVersion de composeApp/build.gradle.kts" }
}
Write-Host "      versión: $Version"

$jdk = $env:JPACKAGE_JAVA_HOME
if (-not $jdk) { throw "Falta JPACKAGE_JAVA_HOME (un JDK con jmods)." }

# jpackage necesita **WiX** para el `.msi` y lo busca en el PATH. No hace falta instalarlo: el plugin de
# Compose ya lo descarga (tarea `unzipWix`) a `build\wix311`, así que se reutiliza ese. Si no estuviera,
# basta con correr una vez `gradlew :composeApp:packageMsi` — aunque falle al final, deja WiX descargado.
$wix = Get-ChildItem (Join-Path $root "build") -Recurse -Filter "candle.exe" -EA SilentlyContinue |
    Select-Object -First 1
if (-not $wix) {
    throw "No se encontró WiX. Corre una vez `.\gradlew.bat :composeApp:packageMsi` para que lo descargue."
}
$env:PATH = $wix.DirectoryName + ";" + $env:PATH
Write-Host "      WiX: $($wix.DirectoryName)"
$out = "composeApp\build\compose\binaries\main\installer"
New-Item -ItemType Directory -Force -Path $out | Out-Null
Get-ChildItem $out -Filter *.exe -EA SilentlyContinue | Remove-Item -Force

# Solo `.exe`: es lo que espera cualquiera que se baje un programa de Windows — doble clic y se instala.
# (jpackage también sabe hacer `.msi`, el formato para desplegar en red con `msiexec`/políticas de grupo,
# pero aquí no hace falta: mismo contenido, otra envoltura.)
& "$jdk\bin\jpackage.exe" `
        --type exe `
        --app-image $AppDir `
        --name ViGroove `
        --app-version $Version `
        --dest $out `
        --icon "composeApp\src\desktopMain\resources\vigroove.ico" `
        --win-dir-chooser `
        --win-shortcut `
        --win-menu --win-menu-group ViGroove `
        --win-upgrade-uuid "8f7a3d21-6b4e-4c9a-9e15-2d0f7c3a8b64" `
        --vendor "ayozetr"
if ($LASTEXITCODE -ne 0) { throw "jpackage falló ($LASTEXITCODE)." }

$exe = Get-ChildItem $out -Filter *.exe | Select-Object -First 1
Write-Host "      $($exe.Name) · $([math]::Round($exe.Length/1MB)) MB"
Write-Host "Listo: $($exe.FullName)"
