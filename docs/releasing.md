# Releasing and updating

## Publishing a version

1. Set `vigroove.version` in `gradle.properties`. Every platform reads it from there.
2. Merge that to `master` and wait for CI.
3. Tag it: `git tag v1.2.3 && git push origin v1.2.3`.

`release.yml` does the rest: it builds and tests the three platforms and publishes only if all of them pass.
It stops if the tag does not match the version, or if the APK is not signed with ViGroove's key.

It needs two repository secrets, `ANDROID_KEYSTORE_BASE64` and `ANDROID_KEYSTORE_PASSWORD`.

## How the app updates itself

**Settings → About → Check for updates** asks GitHub for the releases, picks the newest one that is not a
draft or a pre-release and has a file for this platform, downloads it and installs it. The shared part is
`Updater` in `:providers:github`; each platform only says which file is its own and how to install it.

| | File | Installing |
|---|---|---|
| Linux | `*-x86_64.AppImage` | replaces the running AppImage in one move and offers to restart |
| Windows | `*.exe` | opens the installer and closes the app, which cannot be replaced while open |
| Android | `*.apk` | hands it to Android, which checks the signature and asks the user |

**The names are a contract**: versions already installed look for them, so renaming a file leaves those
versions without updates.

The download is checked against the SHA-256 that GitHub computes for each file, and discarded if it does not
match or there is none.

Where there is nothing to replace (running from source, an AppImage in a read-only folder, a debug APK) the
app only links to the release page.
