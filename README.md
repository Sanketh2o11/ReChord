![ReChord — For the songs you come back to.](docs/rechord-banner.png)

<p align="center">
  <a href="https://github.com/Sanketh2o11/ReChord/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/Sanketh2o11/ReChord?style=flat&amp;color=80ffda&amp;labelColor=101526"></a>
  <a href="https://github.com/Sanketh2o11/ReChord/releases"><img alt="Release downloads" src="https://img.shields.io/github/downloads/Sanketh2o11/ReChord/total?style=flat&amp;color=80ffda&amp;labelColor=101526"></a>
  <img alt="Android 8.0 or later" src="https://img.shields.io/badge/Android-8.0%2B-80ffda?labelColor=101526">
  <a href="LICENSE"><img alt="GPL v3" src="https://img.shields.io/badge/license-GPLv3-ff8875?labelColor=101526"></a>
</p>

# ReChord

An open-source music player for Android.

Play YouTube Music and the songs on your phone in one queue. Follow synced lyrics, take a playlist offline or listen in the car with Android Auto.

[Explore ReChord](https://sanketh2o11.github.io/ReChord/)

<p align="center">
  <a href="https://github.com/Sanketh2o11/ReChord/releases/download/v1.12/ReChord-v1.12.apk"><img src="docs/download.png" width="238" alt="Download ReChord 1.12 for Android (universal APK)"></a><br>
  <sub>Universal APK · Android 8.0+ · <a href="https://github.com/Sanketh2o11/ReChord/releases/latest">Smaller APKs</a> · <a href="https://github.com/Sanketh2o11/ReChord/releases">Release notes</a></sub>
</p>

## Screenshots

<p align="center">
  <a href="docs/screenshots/home.png"><img src="docs/screenshots/home.png" width="31%" alt="Home and music recommendations"></a>
  <a href="docs/screenshots/player.png"><img src="docs/screenshots/player.png" width="31%" alt="Now playing"></a>
  <a href="docs/screenshots/lyrics.png"><img src="docs/screenshots/lyrics.png" width="31%" alt="Synced lyrics"></a>
</p>

<details>
<summary>Library and listening stats</summary>

<p align="center">
  <a href="docs/screenshots/library.png"><img src="docs/screenshots/library.png" width="40%" alt="Music library"></a>
  <a href="docs/screenshots/replay.png"><img src="docs/screenshots/replay.png" width="40%" alt="Replay listening statistics"></a>
</p>

</details>

*Captured on Android with sample music and listening history. Tap a screenshot to enlarge it.*

## Features

- **Discover music.** Browse mixes, start a radio station from a song, or search for an artist.
- **Save a favorite (from 1.12).** Tap the heart in the player to add a song to **Liked Music**. Tap **Change** in the confirmation to choose playlists without leaving the player.
- **Build your library.** Organize playlists, play local files and save music for offline listening.
- **Follow the lyrics.** Read along with synced lyrics and translations when available.
- **Tune playback.** Adjust the equalizer, crossfade between tracks and control playback from a home screen widget.
- **Look back with Replay.** See which songs and artists you played most and how long you listened.

## Install or update

ReChord requires **Android 8.0 or later**. Open the [latest release](https://github.com/Sanketh2o11/ReChord/releases/latest) and expand **Assets**. Download just one APK. The phone APK does not include a Wear OS companion.

The **Download** button above gives you the universal APK for ARM64, 32-bit ARM and x86_64. The smaller downloads each work on one processor type.

| Your device | Look for a filename ending in |
| --- | --- |
| Any supported device | A version number followed by `.apk` (universal) |
| 64-bit ARM phone or tablet | `_arm64-v8a.apk` |
| 32-bit ARM phone or tablet | `_armeabi-v7a.apk` |
| 64-bit Intel or AMD Android device | `_x86_64.apk` |

**First install.** Open the APK and tap **Install**. If Android asks, allow your browser or file manager to install apps from this source. You can turn that permission off afterward.

**Updating ReChord.** The in-app updater looks for a matching APK first, then tries the universal file. For a manual update, open the newer APK and tap **Update**. Keep the existing app installed to preserve your data.

If installation fails, check your Android version and the APK you chose. If you [report an installation problem](https://github.com/Sanketh2o11/ReChord/issues/new/choose), include your device model, Android version, APK filename and the exact error message.

## Build from source

<details>
<summary>Build a development APK alongside the release</summary>

Use JDK 17 and an Android SDK with platforms 36 and 37, the NDK and CMake. Set `ANDROID_HOME` to your SDK directory or configure `sdk.dir` in `local.properties`.

```sh
git clone --branch rechord https://github.com/Sanketh2o11/ReChord.git
cd ReChord
bash gradlew :app:assembleDevDebug -Pbitchord.bundleWear=false
```

Find the APKs in `app/build/outputs/apk/dev/debug/`. The development flavor has a separate app ID and does not replace the signed release. See [developer notes](ADDITIONAL.md) for the project layout.

</details>

## Help and contributions

[Report a bug or suggest a feature](https://github.com/Sanketh2o11/ReChord/issues/new/choose) · [Contributing](CONTRIBUTING.md) · [Security](SECURITY.md)

## Disclaimer

ReChord is an independent project for educational purposes and personal research. It does not host music and is not affiliated with Google, YouTube Music, Deezer or Telegram. Follow applicable copyright laws and the terms of the services you use, including [YouTube’s Terms of Service](https://www.youtube.com/t/terms).

## Credits and license

Based on [BitChord](https://github.com/kushagrasinghx/BitChord) by kushagrasinghx and contributors. [Original credits and notices](docs/upstream/README.md) · [GNU GPL v3](LICENSE)
