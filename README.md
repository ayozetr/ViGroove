<div align="center">
    <img src="./composeApp/src/desktopMain/resources/vigroove.png" width="128" height="128" style="display: block; margin: 0 auto"/>
    <h1>ViGroove</h1>
    <p>A music player for Linux, Windows and Android — stream from YouTube / YouTube Music or play your own files</p>
</div>

---

> [!NOTE]
> **ViGroove** is a fork of [**ViTune**](https://github.com/25huizengek1/ViTune) (itself a fork of
> [ViMusic](https://github.com/vfsfitvnm/ViMusic)) that brings the player to the **desktop** — Linux as an
> AppImage, Windows as an installer — via Compose Multiplatform, keeping ViTune's visual design. Both sides
> are developed together: the Android app is built and shipped from this same codebase, Android Auto
> included.

## Features

- Play (almost) any song or video from YouTube Music, or your own local files
- Search songs, albums, artists, videos and playlists, and discover music by mood or genre
- **Import playlists from Spotify, Apple Music, TIDAL, Deezer and Amazon Music** — paste a link and
  ViGroove matches each track on YouTube. Also imports from YouTube itself
- Fetch, display and edit lyrics, synchronized or plain
- Cache songs for offline playback, and manage playlists locally
- Equalizer, playback speed, fade between tracks, loudness normalization and a sleep timer
- Skip non-music segments with SponsorBlock
- **Live internet radio** in its own tab — search the Radio Browser directory or paste a stream URL, with
  the current track read from the stream itself
- Dynamic theming: the palette follows the artwork of what's playing, plus Material You

**On Android:** **Android Auto** support — browse the library, search and play from the car, radio included — and a home
screen **widget**.

**On Linux:** media keys and desktop panel integration through **MPRIS**, plus optional **Discord Rich
Presence** showing what you're listening to. Neither works on Windows yet — Discord's IPC there is a named
pipe rather than a Unix socket.

## Installation

### Linux (desktop)

Download the `AppImage` from the [releases page](https://github.com/ayozetr/ViGroove/releases), make it
executable with `chmod +x` and run it. To build one yourself you need Docker, and nothing else:

```bash
./packaging/build-in-container.sh     # → dist/ViGroove-x86_64.AppImage
```

It is self-contained: libVLC, yt-dlp and their runtimes travel inside it, so there is nothing to install.
It runs on Ubuntu 22.04+, Debian 12+, Fedora 36+ and derivatives.

### Windows

Download the installer from the [releases page](https://github.com/ayozetr/ViGroove/releases). It is not
signed, so SmartScreen warns about it: *More info → Run anyway*. Building one needs a Windows machine —
jpackage does not cross-compile — plus a JDK with `jmods` and VLC installed as a source of its DLLs:

```powershell
$env:JPACKAGE_JAVA_HOME = "C:\path\to\jdk"   # must contain jmods\
.\gradlew.bat :composeApp:createDistributable
.\packaging\windows\bundle.ps1                 # → composeApp\build\compose\binaries\main\installer\
```

Like the AppImage, the installer is self-contained: libVLC, its plugins, an embedded Python and yt-dlp all
travel inside it, so the machine it installs on needs none of them. See
[`docs/packaging-windows.md`](./docs/packaging-windows.md) — the pitfalls there are worth reading before
changing anything.

### Android

Download the APK from the [releases page](https://github.com/ayozetr/ViGroove/releases). It needs Android 7 or
later on a 64-bit device. To build it yourself, it is gated behind a flag so the desktop build does not need the Android SDK:

```bash
./gradlew -Pvigroove.enableAndroid=true :app:assembleDebug
```

Add `-Pvigroove.abi=arm64-v8a` for a single-ABI APK, roughly 8 MB smaller. See
[`docs/packaging-android.md`](./docs/packaging-android.md).

Once installed, every version updates itself from **Settings → About → Check for updates**.

## Building

A Gradle multi-module **Compose Multiplatform** project:

- **Desktop (Linux and Windows)** — `jvm("desktop")` target, builds without the Android SDK (the default).
  Run it with `./gradlew :composeApp:run`, which uses your system's libVLC and yt-dlp.
- **Android** — needs `vigroove.enableAndroid=true` and a configured Android SDK/NDK.

Desktop playback runs on **libVLC** (through vlcj), with **yt-dlp** resolving YouTube stream URLs. The
AppImage bundles both, plus a trimmed Python 3.13 to run yt-dlp, so it doesn't matter what the machine has
installed.

**Building a release is not `./gradlew`.** On Linux it runs in a container, because glibc is only
forward-compatible and a build from a rolling-release host would run on that host alone; on Windows it needs
an actual Windows machine. See [`docs/packaging-linux.md`](./docs/packaging-linux.md) and
[`docs/packaging-windows.md`](./docs/packaging-windows.md) for how each is assembled and, more importantly,
why.

## Documentation

[`docs/`](./docs/README.md) covers the architecture, playback, radio, lyrics, playlist imports, the local
library, Android Auto, desktop integration, theming and packaging for all three platforms — the reasoning
behind the choices that are not obvious from the code.

## Acknowledgments

- [**ViTune**](https://github.com/25huizengek1/ViTune) and
  [**ViMusic**](https://github.com/vfsfitvnm/ViMusic): the upstream projects ViGroove is based on.
- [**YouTube-Internal-Clients**](https://github.com/zerodytrash/YouTube-Internal-Clients): A Python
  script that discovers hidden YouTube API clients. Just a research project.
- [**ionicons**](https://github.com/ionic-team/ionicons): Premium hand-crafted icons built by Ionic,
  for Ionic apps and web apps everywhere.

## Disclaimer

This project and its contents are not affiliated with, funded, authorized, endorsed by, or in any
way associated with YouTube, Google LLC or any of its affiliates and subsidiaries.

Any trademark, service mark, trade name, or other intellectual property rights used in this project
are owned by the respective owners.

## License

ViGroove is licensed under the **GNU General Public License v3.0** (GPL-3.0), the same license as its
upstream projects ViTune and ViMusic. See [`LICENSE`](./LICENSE). As a derivative work, changes are
distributed under the same license, and attribution to the upstream authors is preserved above.

The AppImage and the Windows installer bundle third-party software (libVLC, yt-dlp, an embedded Python and
others), and the Android APK embeds Python and yt-dlp through Chaquopy. Each component and its license is
listed in the app under **Settings → About → Licenses**, including the LGPL relinking notice that libVLC
requires.
