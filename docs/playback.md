# Playback

How a track goes from an id to sound, and everything the two platforms do differently along the way.

## Resolving a stream URL

A song's id is a YouTube video id. Getting a playable URL out of it is the part that breaks most often,
because YouTube changes it.

- **Desktop**: `yt-dlp -f bestaudio -g`, run as a process. It has a **timeout**, and stderr is drained into
  the same pipe — without that, a chatty yt-dlp filled the buffer, blocked, and an unbounded `waitFor()`
  left the thread hanging forever with no error at all. Reading happens in a future so it can be bounded:
  at 30 s the process is killed.
- **Android**: Innertube first (`Innertube.player`), yt-dlp as fallback, both inside a
  `ResolvingDataSource`. The returned id is checked against the requested one — a mismatch throws
  `VideoIdMismatchException` rather than quietly playing a different song.

Resolved URLs are cached (`UriCache`) because they are expensive and short-lived. Signed YouTube URLs
**expire**, which is why a failure retries with a freshly resolved URL before giving up.

## Retry policy (desktop)

One policy for every failure, whatever caused it:

1. If the track is remote and retries remain, resolve a **fresh** URL and **resume where it was**. Not from
   zero: a network blip at 2:30 used to restart the song.
2. Otherwise, if "skip on error" is on, move to the next track.
3. Otherwise, show the error.

Radio has a step before all of that — see [`radio.md`](./radio.md).

## Caching (Android)

ExoPlayer caches to disk with an LRU evictor, size configurable (including unlimited). What is **not**
cached:

- local files, which are already on disk;
- **live streams**, which have no end worth keeping;
- any `DataSpec` without a key — those are HLS playlist and segment requests, and `CacheDataSource` would
  fall back to keying on the URI and fill the disk with fragments nobody replays.

Remote tracks are fetched in **512 KB chunks** with a `Range` header instead of one long request.

`RangeHandlerDataSourceFactory` retries without the range when a server answers 416 or EOF — some do not
handle ranges the way the request assumes.

**Downloads are not cache.** They share the `SimpleCache`, but `KeepDownloadsEvictor` neither deletes them nor
counts them towards the limit; `Downloads` knows which ones they are from media3's own index. The folder is in
`noBackupFilesDir`, because Android empties `cacheDir` whenever it needs room. The one from older versions is moved
there with a rename, before the cache is opened.

## Keeping yt-dlp alive (Android)

Once a day, and from **Settings → Other**, `YtDlp` asks PyPI for a newer yt-dlp. It checks the SHA-256, unpacks it
together with the exact `yt-dlp-ejs` it asks for, and `download.py` puts that folder ahead of the bundled one. It is
pure Python, so nothing is installed. If it does not import, it is deleted and the bundled one is used.

**YouTube's challenge is worked out once per player, not once per song.** Parsing the player takes QuickJS over ten
seconds on a phone. yt-dlp can keep the result but leaves that off, so `download.py` turns it on, deletes the old ones
and prepares it when the app opens. It uses a private attribute of yt-dlp: if that ever goes, songs are only slower.
Being this quick, it has to wait for `available_at`: before that moment YouTube answers 403.

**A song starts with one address and goes on with another.** The `visionos` client needs neither the player nor to wait,
so `start` in `download.py` has the audio in about a second, but YouTube answers 403 to it after the first minute or so.
`QuickStarts` plays the first 512 KB from there while `download` finds the address of all of it. Both are the same file;
if one day they are not, what was kept is thrown away instead of mixing them.

**Ask for at most 10 MB at a time, always with a `Range`.** Otherwise YouTube serves the audio at about 35 KB/s, which
made downloads take minutes. `ChunkedDataSourceFactory` splits the requests.

## Volume normalization

Per-track gain applied through `LoudnessEnhancer`, on top of a configurable base gain. A track whose
measured loudness is extreme is reported and left **un-normalized**, because applying the correction would
be worse than not applying it.

`BassBoost` and `PresetReverb` sit alongside it. All three are native effects and all three are released in
`onDestroy` — individually, because a single `runCatching` around the whole teardown meant the first
failure skipped everything after it.

## SponsorBlock

Segments are fetched by hash (the video id is never sent whole) and skipped during playback. The
`PoiHighlight` category is used to jump to the highlight rather than to skip anything.

Not applied to radio: asking for segments would mean sending a hash of something that is not a video.

## Fade

Desktop fades a track out and the next one in, over a configurable window (0 s = off). It is a **fade, not
a crossfade**: one libVLC player cannot have two tracks sounding at once. Overlapping would need two
players — analysed, feasible, and not done. Android has no fade at all yet.

Live streams are excluded from the fade: there is no end to fade towards.
