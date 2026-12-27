# Packaging ViGroove for Linux

How the `.AppImage` is built, what goes inside it, and — mostly — **why**. Every non-obvious choice here
was paid for with a bug or a measurement, so this file exists to stop us re-learning the same lessons.

Sizes and measurements are from **2026-07-16** unless stated otherwise.

## Build it

```bash
./packaging/build-in-container.sh     # the only supported way. Produces dist/ViGroove-x86_64.AppImage
./packaging/smoke-test.sh             # does it run on a machine that isn't this one?
./packaging/check-modules.sh          # is the trimmed JDK module list still sufficient?
```

CI (`.github/workflows/appimage.yml`) runs all three on every push. It has to run the *verification*, not
just the build: nothing here fails at build time — the AppImage is produced happily and dies on someone
else's machine.

`build-appimage.sh` runs *inside* the container; don't call it directly on the host unless you're
debugging, because the host build is not shippable (see below).

## Why a container

**glibc is forward-compatible only.** On the Arch host everything links against **glibc 2.43**, so the
resulting AppImage runs on exactly one machine on Earth: this one. `Dockerfile.build` uses **Ubuntu 22.04
(glibc 2.35)**, which covers Debian 12+, Ubuntu 22.04+, Fedora 36+ and derivatives.

The same applies to libVLC and its dependency closure — copying them from the host doesn't help, they're
2.43 too. One problem, one place to fix it.

`check-glibc.sh` reports the highest `GLIBC_x.y` symbol required by anything in the bundle. That's the
floor. If it ever prints 2.4x, someone built on the host.

### Traps found the hard way

- **The JDK must ship `jmods`** — jlink/jpackage need them. Neither Temurin nor foojay include them
  (verified: `find /opt/jdk -name '*.jmod'` returned 0). Builds from `jdk.java.net` do. That's why the
  Dockerfile pins a `download.java.net` URL and asserts `test -d /opt/jdk/jmods`.
- **The container needs its own Gradle cache.** Sharing `~/.gradle` deadlocks with the host daemon:
  *"Timeout waiting to lock journal cache"*. It uses `build/.gradle-container`.
- **appimagetool has two upstreams.** `AppImage/AppImageKit` is **archived and gzip-only**;
  `AppImage/appimagetool` is the live one and does zstd. The Dockerfile used to pull the archived one
  while the host script pulled the live one, so the artifact differed depending on where you built it —
  and the published one was the worse of the two. Both use the live repo now.

## What goes in, and what got thrown out

AppDir is ~325 MB uncompressed → **128.6 MB** compressed (it was 193 before any of this).

| Part | Size | Notes |
|---|---|---|
| `lib/runtime` | 95 MB | the JDK (was 173 with `includeAllModules`) |
| `usr/lib/vlc` + libs | 74 MB | libVLC + plugins + dependency closure (was 156 with FFmpeg) |
| `usr/lib/python` | 81 MB | Python 3.13 + yt-dlp + curl_cffi — compresses to ~29 MB |
| `lib/app` | 74 MB | app jars; `libskiko` alone is 29 MB |

### VLC plugins: audio only

Of 351 plugins, 214 survive. Pruning isn't about weight (they're ~9 MB) — it's about two things:

1. **Licensing.** x264/x265 and dvdnav/dvdread are **GPL**. Without them, what we redistribute from VLC
   is LGPL-2.1 only, which makes compliance tractable.
2. **Dependencies.** Every plugin drags in its own system libraries, and the closure is what actually
   blocks the app from running off-Arch.

### FFmpeg: gone, −82 MB

`libavcodec` decodes everything, and therefore drags in a huge tree of **video encoders** that a music
player has no use for: x265 (16 MB), libaom (6 MB), codec2 (15 MB), librsvg (11 MB), ICU (29 MB).

It isn't needed. VLC ships **native decoders** for everything this app plays: mpg123 (MP3), faad (AAC,
which is what YouTube serves), opus (the `.webm` files yt-dlp downloads), flac, vorbis. Verified by
actually playing an MP3, a real yt-dlp `.webm`, and an AAC MP4 with FFmpeg removed.

**What we lose, knowingly:** formats only FFmpeg covers — WMA, ALAC, APE. Reverting the prune costs
~82 MB. If it's ever reverted, **FFmpeg's LGPL-2.1 must be added to `Licenses.kt`**.

`build-appimage.sh` has a safety net that fails the build if pruning takes out any decoder the app
actually needs. A silent build that produces a mute player is worse than a failed one.

### The dependency closure, and the two invariants that guard it

libVLC alone isn't enough: it and its plugins link against half the system (libidn, gnutls…). The first
clean-Ubuntu test died with `Unable to load library 'vlc': libidn.so.12: cannot open shared object file`
— `libvlc.so` was inside, its dependency wasn't.

So the build copies the whole tree, **excluding** (`EXCLUDE_RE`) glibc and the graphics/audio stack: those
must come from the host, to talk to *its* display server and *its* drivers.

Two checks guard this:

- **Orphan pruning** (mark & sweep from the real roots: libVLC + surviving plugins). Orphans are
  structural, not sloppiness: `ldd` prints the **full transitive closure**, so private dependencies of
  *excluded* libraries leak in — libpcre2 arrives because libglib wants it, libasyncns because libpulse
  does, and neither libglib nor libpulse is bundled. Deleting them is also the *safer* move: left in
  place, the AppImage's `LD_LIBRARY_PATH` could feed them to the system's libglib and mix versions.
- **Closure verification**: every `NEEDED` of every bundled library and plugin must either be inside the
  AppDir or match `EXCLUDE_RE`. Anything else is a library we ask for and don't ship — which does **not**
  fail the build, it fails on the user's machine.

> **The bug this cost.** Orphan pruning used to ask "does anything reference me?" via
> `if ! … | grep -q "NEEDED $name"`. It deleted **all 103** closure libraries and left a 158 MB AppImage
> that looked like a triumph. Cause: `set -o pipefail`. `grep -q` exits at the first match, `objdump` dies
> of SIGPIPE (141), and the pipeline returns 141 **even though the pattern matched** — so both branches of
> the `if` behaved identically. Lesson: a number that comes out too good is a bug until proven otherwise.

## The JDK runtime: `modules(...)`, not `includeAllModules`

`includeAllModules = true` was **173 MB** — nearly half the AppImage — to ship all 68 JDK modules for an
app that uses 21. The curated list in `composeApp/build.gradle.kts` brings it to **95 MB**.

**Do not regenerate this list from `suggestRuntimeModules` and call it done.** That's jdeps, i.e. static
analysis, and it only finds 5 of them; everything else here loads by reflection or `ServiceLoader`. Dropping
a module **does not break the build** — it breaks the app at runtime, on a user's machine, the day they hit
the code path.

The one that matters most: **`jdk.crypto.ec`**. No SunEC provider → no ECDHE → no talking to YouTube → no
app. `check-modules.sh` runs a real TLS handshake against youtube.com under `--limit-modules` to prove the
list holds.

`jdk.localedata` is deliberately **out**: 27 MB, the most expensive module of the lot, for nothing. The
only locale-sensitive thing in the app is `SimpleDateFormat("yyyyMMddHHmmss")` naming backup files, which
is all digits; everything else already pins `Locale.US`. **Put it back if the UI ever gets translated or
starts showing months by name.**

## Compression

zstd level 22 with 1 MB blocks (squashfs defaults to 128 KB), which is −12 MB versus gzip and decompresses
faster — and that shows up on every launch, since squashfs decompresses as it reads.

`--comp zstd` is passed explicitly rather than relying on the default, so that if someone reintroduces the
gzip-only appimagetool the build **fails** instead of quietly shipping something 15 MB fatter.

## yt-dlp

**Decided and shipped 2026-07-16: a trimmed Python 3.13 + the yt-dlp zipapp + `curl_cffi`.**
Built by `packaging/fetch-python.sh` into `packaging/python/` (gitignored, pinned versions).

The `yt-dlp_linux` standalone is a PyInstaller **onefile** — a self-extracting, already-compressed
archive. It's 38.1 MB and compresses to **37.6 MB**: a 2% gain, i.e. it is effectively incompressible dead
weight, and **26% of the whole AppImage**. A plain Python tree is ordinary files, which zstd-22 does
compress. Measured with real `mksquashfs`, same settings as the AppImage:

| Option | In the AppImage | Parity with today |
|---|---|---|
| `yt-dlp_linux` onefile | 37.6 MB | yes |
| Python 3.13 + zipapp, bare | ~21 MB | **no** — no impersonation |
| Python 3.13 + zipapp + `curl_cffi` | **28.7 MB** | yes |

**Python 3.13 specifically**, and this is not arbitrary — it's the same conclusion Yoink reached: yt-dlp's
`curl_cffi` impersonation (needed to get past anti-bot 403s) only works on a Python with compatible
`curl_cffi` wheels, and 3.14's newer OpenSSL fingerprint is itself blocked by some sites. The bare zipapp
reports `curl_cffi (unavailable)`; the onefile has it. On the system Python (3.10 on Ubuntu 22.04 — which
yt-dlp already marks **deprecated**).

Relying on the system Python is **rejected**: it isn't guaranteed to exist (neither bare Ubuntu 22.04 nor
Debian 12 ship `python3`), and where it does exist it's often already deprecated by yt-dlp.

The size win is only ~9 MB. **The real reason is the update path**: yt-dlp goes stale in weeks when
YouTube breaks it, and updating a 3 MB zipapp beats re-downloading a 39 MB binary.

`usr/bin/yt-dlp` is a **wrapper script**, not a binary, so `YtDlp.kt` keeps finding what it always
found and needs no changes. It has to resolve its own location at runtime (`readlink -f "$0"`) because the
AppImage mounts on a different `/tmp/.mount_XXXX` every time — no path can be baked in.

**QuickJS travels with it** (`lib/python/bin/qjs`, 2.8 MB, static). yt-dlp needs a JavaScript engine for YouTube's
challenge and only looks for `deno`, which hardly anyone has. Without one nothing fails outright: YouTube serves the
beginning of the song and answers 403 to the rest.

### Trimming the Python tree (124 MB → 81 MB raw)

- `lib/libpython3.13.so.1.0` (30 MB) is a **duplicate**: `bin/python3.13` is statically linked and doesn't
  need it. Only the `libpython3.so` stub does, and that goes too.
- Tcl/Tk shared libraries, `test`, `idlelib`, `tkinter`, `lib2to3`, `ensurepip`, `__pycache__`, `*.a`.
- `rich`, `pygments`, `markdown_it`, `mdurl` — pip's dependencies, not yt-dlp's.

What's left is essentially two files: the 30 MB static Python and `curl_cffi/_wrapper.abi3.so` (29.5 MB —
curl-impersonate plus BoringSSL, statically linked). There isn't much more to win.

Both link **only glibc** — OpenSSL is static inside them. So the AppRun's `LD_LIBRARY_PATH` (which points
at VLC's bundled libs) can't feed them a mismatched `libcrypto`. Worth re-checking if the Python build
ever changes.

## Pinned downloads

Everything fetched over the network is pinned to a version **and** verified against a SHA256, and none of it
tracks `latest`. Two separate reasons:

- **Reproducibility.** Building the same commit twice has to produce the same thing. `appimagetool` was on
  `continuous` — a literal moving target — so the artifact changed with the calendar, which makes any "but
  it worked before" impossible to debug.
- **Supply chain.** All of it is downloaded and then *executed*. Without a hash check, whoever controls the
  connection — or a replaced asset — decides what ends up inside the AppImage.

| What | Pinned in | Hash source |
|---|---|---|
| CPython 3.13.14 | `fetch-python.sh` | their `SHA256SUMS` |
| yt-dlp zipapp | `fetch-python.sh` | their `SHA2-256SUMS` |
| QuickJS 0.19.0 | `fetch-python.sh`, `windows/bundle.ps1` | the digest GitHub publishes |
| appimagetool 1.9.1 | `build-appimage.sh` + `Dockerfile.build` | computed by us — they publish none |
| JDK 26.0.1 | `Dockerfile.build` | their `<url>.sha256` |

Where upstream publishes checksums, **those** are the ones pinned — not ones computed from the download.
Hashing what you just downloaded and comparing it to itself verifies nothing.

To bump any of them: change the version and the hash together, and re-run with `--force`.

## Keeping yt-dlp alive

**Every release would otherwise expire.** YouTube breaks extraction every few weeks; the AppImage is
read-only, so its copy freezes and playback just stops working, with republishing as the only fix.

Settings → About → yt-dlp downloads a newer zipapp to `~/.local/share/ViGroove/yt-dlp.pyz`, and the
`usr/bin/yt-dlp` wrapper prefers it over the bundled one. **This is why the zipapp beat the 39 MB binary
even though it only saved 9 MB**: an update is 3 MB of Python, because the interpreter is already inside.

It's deliberately manual, not an update-on-launch: fetching and running new code unprompted is exactly what
an AppImage shouldn't do. Downloads are checked against yt-dlp's published `SHA2-256SUMS` — matching the
`yt-dlp` line **exactly**, because 19 entries in that file contain the string `yt-dlp` and picking the wrong
one would fail every update with a confusing checksum error. The file is written under a temporary name and
renamed, so a mid-download disconnect can't leave a truncated `.pyz` that the wrapper would then prefer over
a working one. "Revert to the bundled version" just deletes it.

## Licensing

libVLC is LGPL-2.1+, and §6 requires shipping the licence text and stating that it's used. It's satisfied
by shipping libVLC as a **shared library** (`libvlc.so`), which can be swapped for another build.

`Licenses.kt` used to list yt-dlp as just "Unlicense", which covers yt-dlp's own code **and nothing else**
— while the binary we shipped had a whole Python interpreter and a static C stack inside it. That gap
predated the Python 3.13 change; the change only made it visible. Established by reading the binary rather
than the docs: `curl_cffi/_wrapper.abi3.so` contains **libcurl/8.15.0-IMPERSONATE, BoringSSL, Brotli and
zstd**, statically linked. All of it now has an entry and a licence text.

`cffi` is deliberately the one omission: **MIT-0**, the MIT variant that explicitly waives attribution.

**If `packaging/fetch-python.sh` changes what gets embedded, this list has to be revisited.** Check the
`dist-info` directories under `site-packages` — and note they aren't named after the package
(`markdown_it` → `markdown_it_py-4.2.0.dist-info`), so a stale one can survive a prune and misrepresent
what's shipped.

## Verifying

Nothing here is trustworthy without these, because **the interesting failures don't happen at build time**:

- **`smoke-test.sh`** — boots the AppImage in a fresh Ubuntu 22.04 with **no VLC and no Java**, and reads
  `/proc/PID/maps` to confirm libVLC was loaded *from the bundle* rather than assuming it. Currently: 1101
  plugins mapped. No VM needed; Docker + xvfb is enough.
- **`check-modules.sh`** — real TLS handshake under `--limit-modules`. Note it compiles with the full JDK
  and *runs* with the trimmed list: launching a `.java` source file directly needs `jdk.compiler`, which
  isn't in the list and shouldn't be.
- **`check-glibc.sh`** — static: which distros this *should* boot on. Complements the smoke test, which is
  empirical.
