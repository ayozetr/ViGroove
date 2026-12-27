# Android Auto

The car talks to `PlayerMediaBrowserService`, which browses the library and hands over the session token
from `PlayerService`.

## Turning it on

The service ships `android:enabled="false"` and is enabled from **Settings → Other**. The toggle applies
the change in `onCheckedChange` and then re-reads the state from `PackageManager` rather than assuming the
system obeyed.

It used to hang off a `SnapshotMutationPolicy` whose `equivalent()` called `setComponentEnabledSetting` as
a side effect — inherited from ViMusic. `equivalent()` is a *comparison* function: Compose calls it when it
likes, as often as it likes, or not at all. So flipping the switch could enable nothing, or re-enable the
service at some arbitrary later moment. That is the kind of bug that shows up as "sometimes it appears in
the car".

## Why it sometimes did not appear

The token race, now fixed: the service used to bind to `PlayerService` **inside `onGetRoot`**, but the
token can only be set once the binding arrives, which is asynchronous. Android Auto asked, found a service
with no token, and gave up. The bind is now requested in `onCreate`, `onGetRoot` only retries if unbound,
and `notifyChildrenChanged(ROOT)` fires on connect so the car asks again.

`sessionToken` accepts exactly one assignment — a second one throws `IllegalStateException` — so it is
guarded.

If it still happens, it is worth ruling out what is not ours:

- Aggressive background process killing (Funtouch on a VIVO Y72 5G is a known offender). If the process is
  dead, the car cannot bind. Remove the battery restriction and pin the app in recents.
- Android Auto **caches its list of media apps**, which is exactly why turning the car screen off and on
  sometimes fixes it.
- Failing that: logcat filtered on `com.google.android.projection.gearhead` while connecting.

## What it browses

Playlists, albums, followed artists, favourites, offline, top and local songs all **open**, and the first row plays
the whole list, so there is still a one-tap way in. `MediaIdResolver` turns an id back into a queue:

- `playlists/3` is the list itself. It is still playable: the car keeps ids from one session to the next, and
  those from before lists could be opened look like this.
- `playlists/3/abc` is a song in it. The whole list is queued, starting there.
- `playlists/3/@play` and `playlists/3/@shuffle` are the first rows.

Artists live inside **Albums** and not at the root, because the car shows four tabs at most.

## Searching

By voice ("play X on ViGroove") the first result plays, followed by its radio. The magnifying glass lists what YouTube
Music finds, or what the library has when there is no connection; those ids are `search/<video>`, because the song may
not be in the library. The magnifying glass is why the service extends `MediaBrowserServiceCompat`: the platform's own
`MediaBrowserService` cannot search.

## Things the car needs that a phone forgives

- **Media ids must not carry a URL.** `onPlayFromMediaId` splits the id on `/`, and a URL is full of them.
  Radio stations are addressed in the browser by their UUID for this reason.
- **Artwork has to be sized.** Covers are rescaled to 512 px; the car will not do it for you and a raw
  thumbnail looks worse there than anywhere else.
- **A live stream must publish metadata without a duration.** `onEvents` originally only published when
  `duration != C.TIME_UNSET`, which meant a radio's title never reached the car at all. Live streams
  publish with duration `-1`.
- **The queue window is bounded.** Covers for the visible window are resolved in the background and the
  queue is only re-published when something actually changed, otherwise it re-triggers itself forever.
