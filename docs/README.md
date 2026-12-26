# Documentation

Kept short on purpose: what someone needs to work on this, and the reasoning behind choices that are not
obvious from the code. Debugging diaries do not belong here.

**Start here**

| File | What it covers |
|---|---|
| [`architecture.md`](./architecture.md) | Modules, the two players, linting, how to build |
| [`development.md`](./development.md) | Building, linting, commit conventions, how to test a change |

**Features**

| File | What it covers |
|---|---|
| [`playback.md`](./playback.md) | Resolving stream URLs, caching, retries, normalization, SponsorBlock |
| [`radio.md`](./radio.md) | Where stations come from, how they are stored, how live playback differs |
| [`lyrics.md`](./lyrics.md) | Provider order, sync offset, caching, why radio is a special case |
| [`import.md`](./import.md) | Importing playlists from Spotify, Deezer, Apple, TIDAL, Amazon |
| [`local-library.md`](./local-library.md) | Scanning, covers, and why voice notes are not music |
| [`stats.md`](./stats.md) | Grooveback, and how its numbers are derived |

**Platform and looks**

| File | What it covers |
|---|---|
| [`android-auto.md`](./android-auto.md) | Enabling the service, why it sometimes did not appear, car constraints |
| [`desktop-integration.md`](./desktop-integration.md) | MPRIS, Discord, keyboard shortcuts, interface scale |
| [`theming.md`](./theming.md) | Palette, darkness levels, type and shape |
| [`database.md`](./database.md) | Schema, backups, history sync between devices |
| [`packaging-linux.md`](./packaging-linux.md) | Building the Linux AppImage and what goes inside it |
| [`packaging-windows.md`](./packaging-windows.md) | The Windows installer and how it differs |
| [`packaging-android.md`](./packaging-android.md) | Build types, signing, where the size goes, single-ABI builds |
| [`releasing.md`](./releasing.md) | Publishing a version, and how the app updates itself |

When adding a file: write it in English, keep it to what a reader will act on, and prefer explaining *why*
a decision was made over restating what the code already says.
