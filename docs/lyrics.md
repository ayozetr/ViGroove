# Lyrics

Synchronized (LRC) or plain, fetched automatically, editable by hand, and cached in the database.

## Where they come from, in order

1. **The file itself**, for local tracks. A sibling `Song.lrc` beats an embedded tag: `.lrc` carries
   timestamps, while the tag (USLT) is usually the plain version. **Never cached in the database** — the
   file is the source of truth, so editing it is picked up straight away.
2. **The database cache**, but only if it holds real content. A blank lyric does not count as cached.
3. **LRCLIB**, asked twice: once for the synced version and once for the plain one.
4. **KuGou**, last resort only. Its lyrics may be either kind, so which one it is gets decided by trying to
   parse it as LRC.

Every provider has its own timeout, so one hanging request does not block the next one.

**Both versions are downloaded, not just whichever turns up first.** Without that the "show synced / show
plain" toggle has nothing to switch between — which is exactly why it could not be ported at first.

A lyric that was *not found* is **not** stored. That way it gets looked up again next time, and appears if
someone publishes it later.

## Sync offset

A lyric can run ahead of or behind the audio, so each one stores a `startTime` offset that shifts the whole
thing. It is edited from the lyrics menu and saved per song.

## Radio

Lyrics for a live stream search on **what is playing** (parsed out of the ICY title), not the station name —
asking LRCLIB for the lyrics of "Rock FM" returns nothing, ever.

They are **never synchronized** there, and never cached:

- A live stream's position is how long you have been connected, not where you are inside the song, so the
  timestamps point anywhere. Worse, tapping a line used to seek — which drops you out of the live buffer
  for good.
- A station's id does not change between tracks, so caching would pin one song's lyrics to the station and
  show them over everything that played afterwards.

See [`radio.md`](./radio.md).

## Editing

Lyrics can be edited in place, re-downloaded ignoring the cache, or picked from a list of LRCLIB candidates
when the automatic choice is wrong. Manual edits are stored like any other lyric, so they survive.
