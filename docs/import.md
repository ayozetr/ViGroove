# Importing playlists from other services

Paste a link from **Spotify, Deezer, Apple Music, TIDAL, Amazon Music** or YouTube itself, and ViGroove
rebuilds that playlist from YouTube Music.

No account and no API key: the resolvers read public endpoints only. **Audio never comes from those
platforms** — only their metadata. Each track is then matched against YouTube Music, and that is what gets
played and saved.

## The two halves

**1. Resolve the link** (`MusicImport`). One resolver per platform, all in one file on purpose: they are
six variations of the same scrape and read better together. Every generic `catch` there is policy, not
sloppiness — these are third-party pages that change without notice, so an unexpected format is skipped and
the import continues instead of collapsing. The result is an `ImportInfo`: kind (track / album / playlist),
name, cover and a list of `ImportedTrack` (title, artists, duration, album, cover).

A source with more tracks than the pagination cap sets `truncated`, and the UI says so rather than quietly
importing half a playlist.

**2. Match each track** (`TrackMatcher`). Fuzzy similarity on title and artist, plus a duration penalty and
a forbidden-word list.

## How matching decides

Searching YouTube **Music** rather than YouTube gives structured artist and album fields, so the artist is
compared directly instead of being guessed from a channel name.

```
score = 0.45 × title + 0.35 × artist + 0.20 × duration   (+ up to 5 for a matching album)
```

Thresholds: title ≥ 60, artist ≥ 60, duration ≥ 25 — below any of them the candidate is thrown out. But the
duration threshold **relaxes as the other two get stronger**: at title and artist ≥ 90 it drops to 0.5, at
≥ 85 to 10. An official video carries an intro and an outro, and a near-perfect title-and-artist hit should
not lose to a few seconds of difference.

Album is a tie-breaker worth at most 5 points. It is what picks the album version over a compilation.

**Forbidden words** (`remix`, `live`, `acoustic`, `slowed`, `cover`, `nightcore`, `sped up`…) cost 15 points
each when the candidate has one and the source track does not — that is how a live recording stops
impersonating the studio one. They are matched **by word, not by substring**: with a plain `contains`,
"Alive" matched `live` and "Discover" matched `cover`.

`feat. X` credits are stripped before comparing titles, since the source usually lists them and YouTube
usually does not.

## What the user sees

Every track shows its match and can be re-picked by hand. The summary counts matched, to-check, repeated
and skipped. A repeated track already in the playlist is saved once, not twice.

## Gotcha worth remembering

Innertube's `authors` runs **already contain their separators**, so joining them with `", "` produces
`"A, , B"` — which then degrades `artistMatch` for every import. They are joined with `""`. The same bug
existed in five places across both platforms.
