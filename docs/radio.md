# Radio

Live internet radio, as its own Home tab on both desktop and Android — including Android Auto.

## Where stations come from

Two sources, and both are needed:

1. **The Radio Browser directory** (`api.radio-browser.info`) — searchable from inside the app. No key, no
   account; its server is AGPL-3.0. Its policy asks for two things and we do both: send an identifiable
   User-Agent, and report each play, which is what feeds the `clickcount` that orders every search.
2. **URLs the user pastes.** Not a fallback for tidiness — a necessity. Plenty of stations are simply not in
   the directory (of one user's 26, PuroSabor and LaMueve were missing), and the Canary catalogue is 16
   entries with duplicates in it.

Searches are **scoped to a country**. Without that the directory returns same-named stations from anywhere:
"Radio 3" comes back Polish, "7FM" Lebanese, and all of them play perfectly while being the wrong station.

Results are filtered before display. The directory has real spam: asking for the `reggaeton` tag in Spain,
4 of 6 results were one network with 300-character names stuffed with keywords. Names over 70 characters or
with 5+ separators are dropped, and one host can take at most 2 slots in a result list.

## How stations are stored

`radios.tsv`, written atomically (temp file + rename), **not Room**.

The database is at `DATABASE_VERSION = 1` with no migration declared anywhere (`exportSchema = false`, no
`addMigrations`, no `fallbackToDestructiveMigration`), and the backup restorer requires the version to match
exactly. Adding an entity would mean a migration plus touching that restorer — a lot of risk to the user's
library for a few dozen stations. A station does not fit `Song` either: no duration, no album, no artist,
and it belongs in neither playlists nor listening history.

```
id ⇥ name ⇥ streamUrl ⇥ imageUrl ⇥ tags ⇥ country ⇥ addedAt ⇥ directoryId ⇥ favorite
```

New columns go **at the end** and reading is by index with `getOrNull`, so a file written by an older
version still loads whole, missing columns falling back to their defaults. A corrupt line is dropped on its
own; the file survives.

The id is a generated UUID, not the URL: the user can edit the URL.

## Playing

The `MediaItem` / `PlayableItem` id is `radio:<url>`. The **URI is the real stream URL**, not that prefixed
id — the player infers the media type from it (`Util.inferContentType`), and behind an invented scheme it
cannot see a trailing `.m3u8`. The `radio:` prefix survives in the cache key, which is what marks a live
stream as *never cache this*.

What deliberately does not apply to a live stream:

- **No duration.** Announcing one would draw a progress bar with an ending that does not exist.
- **No seeking, at all.** A live stream's position is how long you have been connected, not where you are
  inside the song, so a seek drops you out of the live buffer and does not come back. The guard sits in the
  controller's `seekTo`, not at the four call sites (progress bar, lyrics line, arrow keys, MPRIS).
- **No listening stats and no SponsorBlock.** A station left on for two hours would flatten "my top", and
  asking for segments would send a hash of something that is not a video.
- **No caching.** A live stream has no end worth keeping.

Stations published as `.pls` or `.m3u` are not audio — they are a text file holding the real address.
They are resolved once, in the background, when the station is added. `.m3u8` is left alone: that is HLS
and it plays.

If a directory station fails, it may have **moved servers** rather than gone down, so the directory is
asked again by uuid before the normal retry policy runs. Once per station per session; a hand-pasted URL
has nobody to ask.

## Now playing, and cover art

Stations announce the current track over **ICY metadata**, and that is read directly rather than left to
the player: libVLC receives it but never exposes a usable title (`Meta.NOW_PLAYING` stays null even for a
station that sends `icy-metaint`), and ExoPlayer only emits it if the DataSource asked for it, which ours
does not. `RadioMetadata` lives in `providers:radiobrowser` so both platforms share one implementation.

It is polled every 30s rather than held open on a second connection: each poll opens, reads ~16KB and
closes. That avoids doubling bandwidth — which in a car is mobile data — and leaves the server one
connection per listener, which many of them limit by IP. Nothing is polled while paused.

**Not every station sends it.** Of four tested, three do. When there is none, the station name shows, which
is what you had before.

Cover art, in order: the track's own cover from the ICY title, then the station's image, then a coloured
square with its initial. That last one is derived from the name, so it is stable and needs no network —
which in a car is exactly what you do not want to assume.

Lyrics for a station search on **what is playing**, not the station name, and are never synchronized: with
no reference point inside the song the timestamps point anywhere. They are not cached either — a radio's id
is the station's and does not change between tracks, so one song's lyrics would stay pinned to it.

## Four bugs this feature exposed, none of them about radio

Worth keeping, because they were all invisible until something played a URL the user chose:

- **Cleartext HTTP was blocked outright.** `targetSdk` 37 with no `networkSecurityConfig`, so since API 28
  Android refuses plain HTTP. The app had only ever talked to Innertube, Deezer and LRCLIB over HTTPS, so
  nobody had noticed. `CatchingDataSourceFactory` wrapped the platform's refusal as literally "Unknown
  playback error".
- **No HLS station could ever play.** The data resolver did `dataSpec.key ?: error("A key must be set")`,
  and an HLS source requests its playlist and every segment with DataSpecs the library builds without a
  key. Four of Spain's 40 most-played stations are HLS.
- **`onEvents` skipped live streams** when publishing metadata (`duration != C.TIME_UNSET`), so the ICY
  title never reached the notification or Android Auto.
- **The player's artwork was keyed on `mediaId` alone**, which on a radio does not change between tracks,
  so the cover froze on the first one.
