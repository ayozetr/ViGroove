# Architecture

ViGroove is ViTune ported to the desktop, with the Android app kept alive alongside it. Both run from one
codebase; what differs is the audio engine and the platform glue.

## The two players

|  | Desktop | Android |
|---|---|---|
| Playback | libVLC via vlcj | ExoPlayer / Media3 |
| Stream URLs | yt-dlp | Innertube, falling back to yt-dlp |
| System integration | MPRIS | MediaSession, notification, Android Auto |
| Entry point | `composeApp` | `:app` |

There is no shared player interface, and that is deliberate: the two engines disagree about almost
everything that matters (how a live stream reports its length, whether a seek on one is even legal, what a
"prepared" player is). `PlayerController` is the desktop's own abstraction over vlcj, not a cross-platform
one.

## Modules

- **`core:data`** — plain models and shared logic, KMP (`desktop` + `android` targets). No framework
  dependencies, which is why things like the radio TSV parser live here.
- **`core:database`** — Room, KMP. At `DATABASE_VERSION = 1` **with no migrations declared**; the backup
  restorer requires an exact version match. Adding an entity is not a small change.
- **`core:ui`** — theme, palette, dimensions.
- **`compose:*`** — small Compose utilities (`persist`, `preferences`, `reordering`, `routing`).
- **`providers:*`** — one per external service (`innertube`, `deezer`, `lrclib`, `kugou`, `piped`,
  `sponsorblock`, `radiobrowser`, `translate`, `github`). Plain Kotlin/JVM, consumed by **both** apps. Code
  that both platforms need and that only depends on the JVM belongs here — that is how `RadioMetadata`
  ended up in `providers:radiobrowser` instead of being written twice.
- **`core:musicimport`** — importing playlists from Spotify, Deezer, Apple Music, TIDAL, Amazon Music.

Android is gated behind `vigroove.enableAndroid`; `:app` and `:core:material-compat` only exist when it is
set. Build Android with `-Pvigroove.enableAndroid=true`.

## Linting

detekt runs per source set, not just on the aggregate task: `detektDesktopMainSourceSet` and `detektDebug`
are the ones that matter. The aggregate `detekt` in a KMP module covers neither desktop nor `:app`.
Inherited issues are frozen in per-task baselines, so anything **new** still fails. KSP-generated Room code
is excluded by path.

## Building

- Desktop AppImage: [`packaging-linux.md`](./packaging-linux.md)
- Windows installer: [`packaging-windows.md`](./packaging-windows.md)
- Android APK: `./gradlew -Pvigroove.enableAndroid=true :app:assembleDebug`. Add
  `-Pvigroove.abi=arm64-v8a` to build a single ABI — roughly 8 MB smaller, since the native libraries are
  about 12 MB per architecture.
