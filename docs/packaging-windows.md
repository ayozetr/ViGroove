# Packaging ViGroove for Windows

The Linux side is in [`packaging-linux.md`](./packaging-linux.md); this covers what is different on Windows and why.
Read that one first — the reasoning behind the plugin pruning, the embedded Python and the module list is
the same here, and it isn't repeated.

## The short version

```powershell
$env:JPACKAGE_JAVA_HOME = "C:\vigroove\jdk"   # a JDK **with jmods**
.\gradlew.bat :composeApp:createDistributable
.\packaging\windows\bundle.ps1                 # bundles the runtime *and* builds the .msi
```

The `.exe` lands in `composeApp\build\compose\binaries\main\installer\`. Verified: 575 files, 251 MB —
the same as the app image it was made from.

`.exe` and not `.msi`: it is what anyone downloading a Windows program expects — double-click and it
installs. jpackage can emit `.msi` too (the format admins deploy over a network with `msiexec` or group
policy), but that is the same payload in a different wrapper, so it isn't built.

## Do **not** finish with `gradlew packageMsi`

This is the one trap worth knowing about. `packageMsi` **rebuilds the app image from scratch** before
packaging, which throws away everything `bundle.ps1` just put in. It fails silently: you get a valid
installer, it installs, and the app dies on launch because there is no libVLC.

Measured, not guessed — the first attempt produced an `.msi` of **326 files / 155 MB** from an app image of
**575 files / 250 MB**. Missing: exactly the 213 VLC files and the 34 Python ones.

So `bundle.ps1` calls `jpackage --app-image` itself, which packages the directory as-is. It also puts WiX
on the PATH from `build\wix311`, where the Compose plugin already downloads it — no separate install.

## Reinstalling the same version does nothing

If ViGroove is already installed, running an installer built from the **same `app-version`** opens and
closes instantly. That is Windows Installer behaving correctly — same product code, same version, nothing
to do — but while iterating it looks exactly like a broken installer.

Uninstall first:

```powershell
$app = Get-ItemProperty HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\* |
    Where-Object { $_.DisplayName -like "*ViGroove*" } | Select-Object -First 1
Start-Process msiexec.exe -ArgumentList "/x $($app.PSChildName) /qn /norestart" -Wait
```

Or pass a different version to `bundle.ps1 -Version 1.0.1`. Bumping the version is also what makes a real
release install *over* the previous one — that plus the fixed `upgradeUuid` is what marks it an upgrade
rather than a second, parallel install.

## Why it can't be cross-compiled

`jpackage` produces a native launcher and **does not cross-compile**, and `compose.desktop.currentOs`
resolves Skiko's native bits for the *host* — building on Linux yields `skiko-awt-runtime-linux-x64`. So a
Windows build needs Windows. There is no way around it in code.

## What the machine needs

| | Why |
|---|---|
| **JDK 26 with `jmods`** | jlink/jpackage refuse to build a runtime without them. Temurin and foojay strip them; [jdk.java.net](https://jdk.java.net/) builds keep them (69 modules). Point `JPACKAGE_JAVA_HOME` at it. |
| **VLC installed** | only as a *source* of `libvlc.dll`, `libvlccore.dll` and the plugin tree; `bundle.ps1` copies them in. The end user does not need VLC. |
| Git, and that's it | no MSVC, no Rust — this is a JVM build. |

## The three things that differ from Linux

**1. There is no `AppRun`.** On Linux a shell script sets `LD_LIBRARY_PATH` and `VLC_PLUGIN_PATH` before the
JVM starts. A jpackage `.exe` runs no script, and **Java cannot `setenv` its own process**, so the
environment is not available as a mechanism. libVLC has to be found from inside the code instead:
`VlcDiscovery` sets `jna.library.path` to the bundled directory before discovery, and looks for
`<root>\vlc\libvlc.dll`.

**That path is a contract**: `bundle.ps1` puts the DLLs exactly there because that is where the code looks.
Moving one without the other breaks startup, and it breaks it in the worst way — see below.

**2. The failure mode is silent.** Without `libvlc.dll`, `AudioPlayerComponent()` throws
`UnsatisfiedLinkError` inside `VlcjPlayerController`'s `init`, which used to kill the process **before any
window appeared**: double-click, nothing happens, no message. The controller is now built inside a
`runCatching` and a plain error window explains what's missing. Deliberately themeless — the less that
window depends on, the likelier it is to render at all.

**3. The installer needs a stable `upgradeUuid`.** It is what tells Windows that a later install is *this app,
updated*, rather than a different one. Change it and installs pile up side by side. Never regenerate it.

## The icon

jpackage on Windows **rejects PNG**. `vigroove.ico` is generated from the same `vigroove.png`:

```bash
magick vigroove.png -define icon:auto-resize=256,128,64,48,32,16 vigroove.ico
```

Six sizes because Explorer picks per context (16 for the tree, 256 for large tiles); a single-size `.ico`
gets scaled and looks muddy.

## What is *not* solved yet

- **Code signing.** An unsigned installer means SmartScreen warnings, also when the app downloads its own
  update. A certificate costs money per year.
- **Size.** No dependency-closure pruning happens here: the plugin prune is ported, but Windows DLLs bring
  their own dependencies and nothing walks them.

## Verifying

`packaging/windows/smoke-test.ps1` installs an older version, installs the new one on top, checks that
only one is left and that the app loads *its own* libVLC. CI runs it on every pull request
(`windows.yml`). It uninstalls ViGroove when it finishes, so it is not for your own machine.
