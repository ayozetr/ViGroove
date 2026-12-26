<#
.SYNOPSIS
    Instala una versión anterior, la actualiza con el instalador nuevo y comprueba que la app arranca.

.DESCRIPTION
    Es el camino que sigue la app al actualizarse sola. Pide permisos de administrador y **desinstala** ViGroove
    al acabar: es para una máquina de pruebas.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$Previous,
    [Parameter(Mandatory)][string]$Installer
)
$ErrorActionPreference = "Stop"

function Get-Installed {
    @(Get-ItemProperty HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\* -EA SilentlyContinue |
        Where-Object { $_.PSObject.Properties["DisplayName"] -and $_.DisplayName -eq "ViGroove" })
}
function Install($exe) {
    Write-Host "Instalando $exe"
    $process = Start-Process $exe -ArgumentList "/qn", "/norestart" -PassThru
    if (-not $process.WaitForExit(240000)) { $process.Kill(); throw "El instalador no termina: $exe" }
    if ($process.ExitCode -notin 0, 3010) { throw "El instalador ha fallado ($($process.ExitCode)): $exe" }
}

Install $Previous
$antes = Get-Installed
if ($antes.Count -ne 1) { throw "La versión anterior no ha quedado instalada." }
Install $Installer
$despues = Get-Installed
if ($despues.Count -ne 1) { throw "Hay $($despues.Count) instalaciones: la nueva no ha sustituido a la anterior." }
Write-Host "  $($antes[0].DisplayVersion) -> $($despues[0].DisplayVersion)"
if ($antes[0].DisplayVersion -eq $despues[0].DisplayVersion) { throw "La versión no ha cambiado." }

# Sin libVLC la app enseña una ventana de error y sigue viva, así que se mira que la DLL cargada sea la nuestra.
$carpeta = Join-Path $env:ProgramFiles "ViGroove"
Start-Process (Join-Path $carpeta "ViGroove.exe")
$cargada = $false
foreach ($i in 1..60) {
    Start-Sleep 1
    $modulos = Get-Process ViGroove -EA SilentlyContinue | ForEach-Object { $_.Modules.FileName }
    if ($modulos -contains (Join-Path $carpeta "vlc\libvlccore.dll")) { $cargada = $true; break }
}
Start-Sleep 5
$viva = [bool](Get-Process ViGroove -EA SilentlyContinue)
Get-Process ViGroove -EA SilentlyContinue | Stop-Process -Force
Start-Process msiexec.exe -ArgumentList "/x", $despues[0].PSChildName, "/qn", "/norestart" -Wait
if (-not $cargada) { throw "La app no ha cargado el libVLC que lleva dentro." }
if (-not $viva) { throw "La app se ha cerrado sola." }
Write-Host "  La app arranca con su propio libVLC"
