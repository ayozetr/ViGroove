# Packaging ViGroove for Android

The Linux AppImage is in [`packaging-linux.md`](./packaging-linux.md) and Windows in
[`packaging-windows.md`](./packaging-windows.md). Android is the easy one — `assembleRelease` really is the
whole story — but it has its own surprises, and they are all about size.

## Build it

```bash
./gradlew -Pvigroove.enableAndroid=true :app:assembleDebug     # debug, unminified
./gradlew -Pvigroove.enableAndroid=true :app:assembleRelease   # minified, shrunk, needs signing
```

**`vigroove.enableAndroid` is not optional.** Without it `:app` and `:core:material-compat` are not in the
build at all — they are gated in `settings.gradle.kts`. Forgetting it produces "project 'app' not found",
which reads like a broken checkout and is not.

`compileSdk`/`targetSdk` 37, `minSdk` 24. `versionCode` is
derived from the version (1.2.3 becomes 10203), because Android refuses an update whose code does not grow.

## Build types

| Type | Id suffix | Minified | Signed with |
|---|---|---|---|
| `debug` | `.debug` | no | the debug keystore |
| `release` | — | yes (R8 + resource shrinking) | `ANDROID_KEYSTORE*` env vars, or the debug keystore without them |
| `nightly` | `.nightly` | inherits release | `ANDROID_NIGHTLY_KEYSTORE*` env vars |

The suffixed application ids matter: a debug and a release build **install side by side**, so testing a
change does not blow away the library you actually use.

Nightly signing comes entirely from the environment. Nothing about the keystore is in the repo, and the
config resolves to null when the variables are absent rather than failing the configuration phase.

## Where the size goes

Measured on a real debug APK, single-ABI:

| | Size |
|---|---|
| `assets/chaquopy` | 17.1 MB |
| `classes*.dex` (unminified) | ~48 MB total |
| `lib/<abi>` | 12.0 MB **per architecture** |
| `resources.arsc` | 1.7 MB |

**Chaquopy is the elephant.** It embeds a Python 3.14 runtime plus `yt-dlp` and `yt-dlp-ejs`, because
yt-dlp is the fallback when Innertube cannot resolve a stream URL. That is roughly 17 MB of assets and a
good chunk of the native libraries, and it is the price of playing tracks Innertube refuses.

## Building for one ABI

The APK ships `arm64-v8a` and `x86_64` by default — the second one only exists for emulators, and it is
another 12 MB of native libraries that no phone will ever load.

```bash
./gradlew -Pvigroove.enableAndroid=true -Pvigroove.abi=arm64-v8a :app:assembleDebug
```

Worth about 8 MB on a debug build. Use it for anything you are just handing to a person with a phone; keep
both for anything that might be run in an emulator.

## Release checklist

- **R8 is on** for release and nightly. Anything your own code reaches by reflection needs a keep rule in
  `proguard-rules.pro`. Media3's own reflective lookups do **not**: the `media3-exoplayer` AAR ships
  consumer rules that already keep `HlsMediaSource$Factory` and friends, so adding the HLS dependency
  needed no rule of ours. Verified in the AAR, not assumed.
- **The signing key is the app's identity.** Android only updates an app with an APK signed by the same key,
  so losing it means everyone has to uninstall. It lives in the repository secrets and in a copy outside it.
  Without it, `assembleRelease` signs with the debug key, which is fine for testing and never published.
- Test the release build, not just debug. Minification is exactly where reflection-shaped bugs appear, and
  the debug APK will never show them.

## CI

`android.yml` builds the debug APK, runs detekt and the tests, and also builds the **release** APK and opens
it in an emulator (`packaging/smoke-test-android.sh`), since what R8 removes by mistake only shows when it
runs. Publishing is described in [`releasing.md`](./releasing.md).
