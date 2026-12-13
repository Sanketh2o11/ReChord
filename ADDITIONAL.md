# ReChord developer notes

Start with the [Android build instructions](README.md#build-from-source). Use `rechord` for contributions. To build from the source of a published version, check out its release tag instead. The Android build uses CMake 3.22.1.

## Where to look

- [Android app](app/src/main/) · Playback service, audio output, device integrations and settings.
- [Shared UI](sharedUi/src/) · Compose screens, the player and shared artwork.
- [Shared code](shared/src/) · Models and logic shared across platforms.
- [Lyrics translation](docs/LYRICS_TRANSLATION.md) · Timing and translation details.
- [Listen Together server](backend/README.md) · Session protocol and server setup.

## App identity

The Android release package is `io.github.sanketh2o11.rechord`. Internal Kotlin namespaces and some Gradle property names retain their original spelling for upstream compatibility. They are not the installed package name.

For artwork changes, check both Android and shared Compose resources. Run `python3 tools/check_rechord.py` from the repository root, then inspect the affected screens on Android.
