# Grooveback (listening stats)

The year's listening summary: total time, top songs, artists and albums, and a few breakdowns.

It is derived **entirely from the existing `Event` table**, scoped to the current year. No new data is
collected and no schema change was needed — which is the reason it could be added at all, given the
database has no migrations (see [`database.md`](./database.md)).

## What it shows

- Total time listened, play count, distinct songs
- Top songs, artists and albums
- **By time of day** — late night (0–5), morning (6–11), afternoon (12–19), evening (20–23)
- **By season**, by month, by device
- Longest streak in days
- **Top genres**

## Genres are inferred, not stored

YouTube does not give a genre, so it is looked up on Deezer for the top songs (two requests per track,
cached). It is an **approximation** and it runs in the background: until something resolves, the section
simply is not there rather than showing an empty box.

Results are published **incrementally**. Accumulating them and rendering at the end meant one slow lookup
timing out hid the whole section until the entire loop finished.

## Two subtleties worth keeping

**Effects are keyed on ids, not on the lists.** Room's flows re-emit whenever play counts change, handing
back a new list even when the songs are identical. Keying the image-loading effects on the whole list made
them relaunch and reset the artwork — a visible flicker on every play while the screen was open. Keying on
the ids means they only relaunch when the top actually changes.

**Radio does not count.** A station left on for two hours would flatten every top in here, so playback
stats are skipped for live streams entirely. Local files still count.

## The year boundary

The range is computed in the **system timezone**, from 1 January to 1 January. So the summary resets when
the user's year does, not when UTC's does.
