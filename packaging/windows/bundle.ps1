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
    # Vacío = se LEE de `gradle.properties`, que es la fuente. Así no hay dos números que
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

Write-Host "[1/5] libVLC ->  $AppDir\vlc"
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

Write-Host "[2/5] Podando plugins (esto es un reproductor SOLO de audio)"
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

Write-Host "[3/5] Python + yt-dlp"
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
# curl_cffi (el impersonation que esquiva los 403 anti-bot) y lo que necesita. Son las mismas versiones que en
# `fetch-python.sh`, con los sha256 que publica PyPI de las wheels de Windows: subir las dos a la vez.
$site = Join-Path $py "Lib\site-packages"
if (-not (Test-Path (Join-Path $site "curl_cffi"))) {
    New-Item -ItemType Directory -Force -Path $site | Out-Null
    $ProgressPreference = "SilentlyContinue"
    $wheels = @(
        @{ Path = "8f/b0/ace1d6fc05e822b854f9fb0a4a1ce5105f0bad1c19e34653f79bec096ea7/curl_cffi-0.17.1-cp310-abi3-win_amd64.whl"
           Sha256 = "ee47c4c8ae6a5e5893f99008648a6f1cc744ba5d8a42526395597775de589dd6" },
        @{ Path = "60/a6/8b149b2c3f2e11aaa1618ef64500b45f50f22c57a977a4dff1aff1f91042/cffi-2.1.1-cp313-cp313-win_amd64.whl"
           Sha256 = "1aa5645c30469b09530c4ebca77ebf8f17618293c58f8549cb1a543a50236e7d" },
        @{ Path = "6d/39/5eec3296860b94ac20bb8ed807725b88f6adfab3f343df592afd975f5f86/certifi-2026.11.20-py3-none-any.whl"
           Sha256 = "7422df25243767b9877031a2248cb14d09ddac9beee846f4cef3d5c9191d488f" },
        @{ Path = "0c/c3/44f3fbbfa403ea2a7c779186dc20772604442dde72947e7d01069cbe98e3/pycparser-3.0-py3-none-any.whl"
           Sha256 = "b727414169a36b7d524c1c3e31839a521725078d7b2ff038656844266160a992" }
    )
    foreach ($wheel in $wheels) {
        # Una wheel es un zip, pero `Expand-Archive` solo acepta la extensión `.zip`.
        $wheelZip = Join-Path $env:TEMP "vigroove-wheel.zip"
        Invoke-WebRequest -UseBasicParsing -OutFile $wheelZip -Uri "https://files.pythonhosted.org/packages/$($wheel.Path)"
        $wheelHash = (Get-FileHash $wheelZip -Algorithm SHA256).Hash.ToLower()
        if ($wheelHash -ne $wheel.Sha256) {
            Remove-Item $wheelZip -Force
            throw "El sha256 de $($wheel.Path) no cuadra (obtenido $wheelHash)."
        }
        Expand-Archive -Path $wheelZip -DestinationPath $site -Force
        Remove-Item $wheelZip -Force
    }
}
# El embeddable solo mira las rutas de este fichero: sin la última línea, ni ve `site-packages`.
Set-Content -Path (Join-Path $py "python313._pth") -Encoding ASCII -Value @("python313.zip", ".", "Lib\site-packages")

# El zipapp, con su versión FIJADA (igual que `fetch-python.sh`): un build reproducible no puede depender de
# qué se publicó hoy.
$ytdlp = Join-Path $AppDir "yt-dlp.pyz"
if (-not (Test-Path $ytdlp)) {
    Invoke-WebRequest -UseBasicParsing -OutFile $ytdlp `
        -Uri "https://github.com/yt-dlp/yt-dlp/releases/download/2026.12.12/yt-dlp"
    # Mismo sha256 que fija Linux (fetch-python.sh YTDLP_SHA256): mismo fichero. Verifica cadena de suministro
    # y hace de tripwire si la versión de aquí y la de fetch-python.sh se desincronizan.
    $ytHash = (Get-FileHash $ytdlp -Algorithm SHA256).Hash.ToLower()
    if ($ytHash -ne "64dc23fcd1838b1c085d20b4e60c63add7d8847f93348f58f28dc91ddf9a07cf") {
        Remove-Item $ytdlp -Force
        throw "El sha256 de yt-dlp no cuadra (obtenido $ytHash)."
    }
}
# QuickJS, para el reto de JavaScript de YouTube: la misma versión que en `fetch-python.sh`.
$qjs = Join-Path $py "qjs.exe"
if (-not (Test-Path $qjs)) {
    Invoke-WebRequest -UseBasicParsing -OutFile $qjs `
        -Uri "https://github.com/quickjs-ng/quickjs/releases/download/v0.19.0/qjs-windows-x86_64.exe"
    $qjsHash = (Get-FileHash $qjs -Algorithm SHA256).Hash.ToLower()
    if ($qjsHash -ne "b1315b129faab4fd7fa466946289f33446917476e86cbb5ad523124318e6628c") {
        Remove-Item $qjs -Force
        throw "El sha256 de QuickJS no cuadra (obtenido $qjsHash)."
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
# Si yt-dlp no acepta el curl_cffi instalado no falla: sigue sin él, y los 403 aparecen ya en casa del usuario.
# Las filas que sirven acaban en `curl_cffi`; las que no, en `curl_cffi (unavailable)`.
$targets = & (Join-Path $py "python.exe") $ytdlp --list-impersonate-targets
if (-not ($targets -match 'curl_cffi\s*$')) { throw "yt-dlp no puede usar curl_cffi: se quedaria sin impersonation." }
Write-Host "      curl_cffi: True"
# El mismo arranque que hace la app (YtDlpServer.kt). Sin peticiones, carga yt-dlp y sale.
$scripts = Join-Path $env:TEMP "vigroove-python"
New-Item -ItemType Directory -Force -Path $scripts | Out-Null
Copy-Item "composeApp\src\desktopMain\resources\python\server.py", "app\src\main\python\download.py" $scripts -Force
"" | Set-Content (Join-Path $scripts "vacio.txt") -NoNewline
$server = Start-Process (Join-Path $py "python.exe") -PassThru -NoNewWindow -Wait `
    -RedirectStandardInput (Join-Path $scripts "vacio.txt") `
    -ArgumentList "`"$(Join-Path $scripts 'server.py')`"", '""', "`"$(Resolve-Path $ytdlp)`"", "`"$(Resolve-Path $qjs)`"", "`"$scripts`""
if ($server.ExitCode -ne 0) { throw "server.py no arranca con el Python del paquete ($($server.ExitCode))." }
$suma = & $qjs -e "console.log(1 + 1)"
if ($suma -ne "2") { throw "QuickJS no funciona." }
Write-Host "      server.py y QuickJS: True"

Write-Host "[5/5] Instalador .exe con jpackage --app-image"
# **NO se usa `gradlew packageMsi`**, y esto es lo importante de todo el script: esa tarea **reconstruye el
# app-image desde cero** antes de empaquetar, así que se lleva por delante todo lo que acabamos de meter.
# Comprobado: salía un MSI de 326 ficheros / 155 MB cuando el app-image con bundle tiene 575 / 250 MB —
# faltaban exactamente los 213 de VLC y los 34 de Python, y el instalador producía una app que no suena.
#
# `--app-image` le dice a jpackage que empaquete ESTE directorio tal cual, sin regenerarlo. Es la única
# forma de que el bundle llegue al instalador.
if (-not $Version) {
    $properties = Get-Content (Join-Path $root "gradle.properties") -Raw
    if ($properties -match '(?m)^vigroove\.version=(\S+)') { $Version = $Matches[1] }
    else { throw "No se pudo leer vigroove.version de gradle.properties" }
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
