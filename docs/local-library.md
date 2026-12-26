# Local library

Music from disk, in the "Local" Home tab, alongside anything streamed.

## Identity

A local track is a `Song` with `id = "local:<absolute path>"`. That prefix is how the rest of the app knows
not to ask YouTube about it, and it is why several queries carry `id NOT LIKE 'local:%'`.

The path *is* the identity, so moving a file makes it a new entry — deliberate, since matching by content
would mean hashing every file on every scan.

## Scanning

Desktop walks a chosen folder; tags are read with jaudiotagger (title, artist, duration, embedded cover),
falling back to the filename when there is no title.

Two things learned the hard way:

- **Write in batches, inside a transaction.** Song-by-song meant two writes each, every one in its own
  coroutine — scanning a large folder launched thousands of coroutines fighting over the database and
  finished "whenever". Batching also bounds memory and lets the tab fill in as it scans.
- **On Android the library only ever grew.** `musicFilesAsFlow` inserted and never deleted, so files
  removed from disk stayed in the tab forever.

## Covers

In order: the cover embedded in the tag, then a sibling image file next to the track, then — optionally,
and behind a setting — Deezer.

That setting exists because looking a cover up means telling Deezer what you are listening to. It is a
privacy trade-off, so it is visible and it is the user's to make. Same reasoning as the radio's live cover
lookup.

## Voice notes are not music

WhatsApp audio is `.opus`, which is a perfectly legitimate music format — YouTube Music uses it. So
**dropping `.opus` from the scanner is not the answer**: it would exclude real music. What distinguishes
them is where they come from and what they are called.

Two signals, either one is enough:

- **The filename**, which these apps generate to a fixed pattern (`PTT-20260905-WA0001.opus` — push to
  talk; also `AUD-…-WA…`, `voice_…`, `audio_YYYY-MM-DD`, `signal-…`).
- **The folder**, when the path is known — but only unambiguous messaging folders. "Recordings" and the
  like are deliberately *not* on that list, because that is exactly where someone keeps their own music.

`VoiceNotes` lives in `core:data` so both platforms filter identically.
