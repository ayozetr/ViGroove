# Working on ViGroove

## Building

```bash
./gradlew :composeApp:run                                   # desktop, from source
./gradlew -Pvigroove.enableAndroid=true :app:assembleDebug   # Android APK
```

Android is gated behind `vigroove.enableAndroid`; without it, `:app` and `:core:material-compat` are not
even in the build. Add `-Pvigroove.abi=arm64-v8a` for a single-ABI APK — about 8 MB smaller, since the
native libraries weigh roughly 12 MB per architecture.

Releases are not `./gradlew`: see [`packaging-linux.md`](./packaging-linux.md) and
[`packaging-windows.md`](./packaging-windows.md).

## Linting

```bash
./gradlew -Pvigroove.enableAndroid=true detektDebug detektDesktopMainSourceSet
```

**Those are the tasks that matter.** The aggregate `detekt` in a KMP module covers neither desktop nor
`:app`, which is how the desktop code went unlinted for a long time. Each task picks up its own
`detekt-baseline-<task>.xml`, so inherited issues stay frozen while anything **new** still fails.
KSP-generated Room code is excluded by path.

`detektMain` on the provider modules currently fails on pre-existing issues. That is not your change.

Two rules that bite most often:

- **Import order**: lexicographic, with `java`, `javax`, `kotlin` and **aliases last**.
- **Unused variables**: destructuring `LocalAppearance.current` and not using every part is an error. Use
  `_` for what you skip.

## Commits

- **English, imperative mood.** "Fix the thing", not "Fixed" or "Fixes".
- **A subject line that says what changed, and a body that says why.** The body is where the reasoning
  goes — what was tried, what was ruled out, what a reader would otherwise re-derive.
- **No `Co-Authored-By` trailer.**
- Author is the GitHub noreply address.
- **Not too granular.** Documentation for a feature belongs in the same commit as the feature.

## Testing a change

There is no test suite for playback, and there cannot be a useful one: the failures that matter here are
"a track keeps playing in the background", "the queue skips two positions", "the cover is the wrong
album". A compiler does not see those.

So: build it, run it, and when it touches Android Auto or a car-specific path, say plainly that you could
not verify it rather than implying you did.

For anything that talks to a third-party service, **check against the real thing before writing the
parser.** Several bugs here came from assuming a response shape: the YouTube tab index that moved, the
`icy-metaint` that libVLC never exposes, the Deezer result that was a compilation. A `curl` first would
have caught all three.
