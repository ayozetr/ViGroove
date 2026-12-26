# Desktop integration

What makes ViGroove behave like a desktop app rather than an Android one that happens to run in a window.

## MPRIS (Linux)

Exposes `org.mpris.MediaPlayer2` and `…MediaPlayer2.Player` on D-Bus under the bus name
`org.mpris.MediaPlayer2.vigroove`, so media keys and the KDE/GNOME panel widgets control playback and show
the current track.

Everything is wrapped in `runCatching`: with no session bus, or if D-Bus misbehaves, the app carries on
without it.

Two things MPRIS demands that are easy to miss:

- **`Position` does not emit `PropertiesChanged`.** After a seek you must emit `Seeked` explicitly, or the
  panel widget keeps counting from wherever it was.
- **Metadata has to be republished on every track change**, including artwork, or the panel shows the
  previous song indefinitely.

## Discord Rich Presence

Written against Discord's local IPC directly, no library. It publishes the current track as a **Listening**
activity with cover art, title, artist and a progress bar.

The **protocol is identical on every platform** — `[opcode int32 LE][length int32 LE][JSON UTF-8]` — and
only the transport differs:

- **Linux/macOS**: a Unix socket at `$XDG_RUNTIME_DIR/discord-ipc-N`, including the Flatpak and Snap paths.
- **Windows**: the named pipe `\\.\pipe\discord-ipc-N`. Not a different Discord API — the same IPC over
  another kind of pipe, and in Java a named pipe opens like a file (`RandomAccessFile` in `"rw"` mode).

It tolerates Discord not being there: retries every 15 s, reconnects if the pipe breaks.

This is why the README says Discord presence is Linux-only *so far* — the transport is the work, not the
protocol.

## Keyboard shortcuts

- `Space` play/pause · `Ctrl+→` / `Ctrl+←` next/previous
- `→` / `←` seek 5 s (`Shift` makes it 30 s)
- `↑` / `↓` volume ±5 · `M` mute (remembers the previous volume)
- `Ctrl+F` search · `L` like · `S` shuffle the queue · `Ctrl+Q` quit
- `Ctrl` `+` / `-` scale the interface · `Ctrl+0` back to native size

**None of them fire while a text field has focus.** Without that guard, typing "salsa" into the search box
muted, liked and shuffled the queue on the way. `Ctrl+F` is the exception: it carries a modifier, so it
cannot be confused with typing.

They live in `onPreviewKeyEvent` (the descending phase) so they get ahead of whatever control has focus —
otherwise a focused "next" button eats `Space` as a click.

## Interface scale

The desktop app **does not inherit the system's scaling**. Java takes its scale from `sun.java2d.uiScale`
or `GDK_SCALE`, and under Wayland nobody sets those, so it stays at 1 no matter what the desktop is
configured to. On a high-resolution screen everything comes out tiny.

Settings → Appearance → Interface size, or `Ctrl` `+`/`-`. It scales the **density**, not the font size, so
icons, padding, covers and text grow together instead of leaving large letters inside small controls.
`fontScale` is left alone so the system's accessibility setting still applies.

It is a number rather than an automatic mode because the screen's physical size does not reach the
application reliably, and guessing it wrong is worse than letting it be chosen. `Ctrl+0` exists because
scaling up too far otherwise leaves the settings unreadable with no way back.
