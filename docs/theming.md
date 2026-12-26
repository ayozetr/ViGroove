# Theming

The palette is derived, not hard-coded: one accent colour drives everything else.

## Where the accent comes from

`ColorSource`:

- **`Default`** — the app's own accent.
- **`Dynamic`** — extracted from the artwork of whatever is playing. This is ViMusic's signature look and
  the default here.
- **`MaterialYou`** — the system's accent (Android 12+). Falls back to the default where unavailable.

Anything that fails falls back to `Default` rather than to something undefined, so there is no state where
the app has no palette.

## Light, dark and the two darker darks

`ColorMode` is `System` / `Light` / `Dark`. On top of that, `Darkness` picks *how* dark:

- **`Normal`** — the ordinary dark theme.
- **`AMOLED`** — backgrounds pulled down towards black and saturation capped, so an OLED panel actually
  switches pixels off.
- **`PureBlack`** — all the way.

The darkness setting changes saturation limits too, not just lightness: a fully saturated accent on a black
background reads as vibrating, so `AMOLED` caps it lower than `Normal` does.

## Reading it

`LocalAppearance` provides four things at once, and destructuring it is the idiom across the codebase:

```kotlin
val (colorPalette, typography, thumbnailShapeCorners, thumbnailShape) = LocalAppearance.current
```

Take only what you use — a leftover `colorPalette` is an unused-variable error under detekt.

## Type and shape

`BuiltInFontFamily`: Poppins (default), Roboto, Montserrat, Nunito, Rubik, or the system font. On desktop
the Google Fonts options only appear when they can actually be fetched.

`ThumbnailRoundness` goes from `None` to `Heaviest` (0–18 dp) and every thumbnail in the app reads its
`shape` from there, which is why corners stay consistent between the player, lists and grids.

`applyFontPadding` is **Android-only** and deliberately not offered on desktop: `includeFontPadding` is a
quirk of Android's text rendering that has no equivalent there.

## Ripple and shimmer

Both are re-provided from the app's own palette rather than left at Material's defaults, at the root of the
composition and after `ViGrooveTheme` has provided `LocalAppearance` — they derive from it.
