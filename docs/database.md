# Database

Room, shared between both platforms through `core:database`.

## Version 1, no migrations — and what that costs

`DATABASE_VERSION = 1`, `exportSchema = false`, **no migration declared anywhere**: no `addMigrations`, no
`fallbackToDestructiveMigration`. On top of that the backup restorer requires the version to match
**exactly**, so it would reject any older copy.

That makes **adding an entity an expensive change**, not a small one. It means bumping the version, writing
the migration, and updating the restorer so existing backups still load. This is the reason radio stations
live in a TSV file instead of a table — see [`radio.md`](./radio.md) — and it is worth weighing before
adding anything else.

## What is stored

`Song`, `Album`, `Artist`, `Playlist`, the maps between them (`SongPlaylistMap`, `SongArtistMap`,
`SongAlbumMap`), `SearchQuery`, `QueuedMediaItem`, `Format`, `Event` and `Lyrics`.

Ids carry their origin as a prefix: a YouTube video id for remote tracks, `local:` for files on disk,
`radio:` for stations. Several queries filter on that (`id NOT LIKE 'local:%'`), which is the recurring
cost of the scheme and the reason a fourth prefix was not added lightly.

## Backup and restore

The whole `.db` file, exported through SAF. `Database.checkpoint()` runs first so the WAL is folded into
the file — otherwise the copy is missing whatever had not been checkpointed yet.

Restoring replaces the database wholesale, so it is what you want when moving to a new phone and *not* what
you want when both devices have listening history worth keeping. For that, use history sync.

## History sync between devices

History is a set of **append-only** `Event` rows. Syncing is therefore a **union**, deduplicated by
`(songId, timestamp)`.

There is no server and no global state: each device exports a snapshot and merges the others'. That makes
the operation commutative and idempotent — merging the same file twice changes nothing, and **nothing is
ever overwritten**.

The snapshot carries only what is needed to rebuild the history elsewhere: the song's identity (to satisfy
the foreign key and to render it in history and quick picks) plus the events. **Likes, playlists and
`totalPlayTimeMs` are not synced** — this is history sync, not library sync.

`HistorySync` only moves bytes, so the backend is swappable: a local file through SAF today, a hidden
Drive `appDataFolder` if OAuth ever gets published. Unknown keys are ignored, so a snapshot from a future
version with extra fields still merges.
