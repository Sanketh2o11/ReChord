<p align="center">
  <a href="https://sanketh2o11.github.io/ReChord/"><img src="docs/readme-hero.webp" alt="ReChord. For the songs you come back to. Five screens: Replay, Home, Now Playing, Lyrics and Library."></a>
</p>

<h3 align="center">A YouTube Music client and local music player for Android</h3>

<p align="center">
  <a href="https://github.com/Sanketh2o11/ReChord/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/Sanketh2o11/ReChord?style=flat&amp;color=80ffda&amp;labelColor=101526"></a>
  <a href="https://github.com/Sanketh2o11/ReChord/releases"><img alt="Downloads" src="https://img.shields.io/github/downloads/Sanketh2o11/ReChord/total?style=flat&amp;color=80ffda&amp;labelColor=101526"></a>
  <a href="LICENSE"><img alt="GPL v3 license" src="https://img.shields.io/badge/license-GPLv3-ff8875?labelColor=101526"></a>
</p>

<p align="center">
  <a href="https://github.com/Sanketh2o11/ReChord/releases/download/v1.13.1/ReChord-v1.13.1.apk"><img src="docs/download.png" width="238" alt="Download ReChord 1.13.1 for Android"></a>
</p>

> [!IMPORTANT]
> ReChord is not affiliated with, endorsed by, or connected to YouTube or Google.

## About

ReChord puts YouTube Music and the songs saved on your phone in one app. Search for a song, start a radio from it, or sign in to see your own playlists and likes. The MP3s you've kept for years play right alongside them, in the same queue.

The player takes its colours from the album cover, the lyrics light up as they're sung, and Replay keeps count of what you listened to most.

## Features

### Listening
- **Lyrics that follow the song.** Many songs light up word by word. You can translate them, or share your favourite lines as a picture.
- **Smooth transitions.** Set a crossfade yourself, or let Automix listen to both songs and blend them for you.
- **Equalizer.** Seven bands, a balance slider, and separate sound quality for Wi-Fi and mobile data.
- **Offline songs.** Save songs, albums or whole playlists. Saved playlists can pick up newly added songs on their own.
- **Sleep timer.** Fades the music out instead of cutting it off.

### Your library
- **Quick playlists.** Tap **+** in a playlist to add from suggestions, songs you played recently, or search.
- **Spotify import.** Paste a link to a public playlist and ReChord finds the songs on YouTube Music.
- **Replay.** Your top songs, artists and albums by week, month or year, with cards you can share.

### Everywhere else
- **Android Auto.** Your library on the car screen, with controls made for driving.
- **Casting.** Play on a Chromecast or a Google Cast speaker.
- **Listen together.** Start a party, share the six-character code, and everyone hears the same song in time.
- **Widgets and Discord.** Three home screen widgets, and your current song on your Discord profile.
- **Your own look.** Nine app icons, three player themes and animated covers. The app speaks 19 languages.

## Download

Get the latest APK from [Releases](https://github.com/Sanketh2o11/ReChord/releases/latest). It needs Android 8.0 or later. New versions show up inside the app, so you only do this once.

<details>
<summary><b>Want a smaller download?</b></summary>

<br>

The main download works on every supported device. These are smaller, but each fits only one kind. Find them under **Assets** on the [latest release](https://github.com/Sanketh2o11/ReChord/releases/latest).

| Your device | File ending in |
| --- | --- |
| Most phones and tablets (64-bit ARM) | `_arm64-v8a.apk` |
| Older phones (32-bit ARM) | `_armeabi-v7a.apk` |
| Intel or AMD devices | `_x86_64.apk` |

</details>

<details>
<summary><b>Build it yourself</b></summary>

<br>

You need JDK 17 and an Android SDK with platforms 36 and 37, the NDK and CMake. Set `ANDROID_HOME`, or `sdk.dir` in `local.properties`.

```sh
git clone --branch rechord https://github.com/Sanketh2o11/ReChord.git
cd ReChord
bash gradlew :app:assembleDevDebug -Prechord.bundleWear=false
```

The APKs land in `app/build/outputs/apk/dev/debug/` and install next to the released app. More in the [developer notes](ADDITIONAL.md).

</details>

## Contributing

Found a bug or have an idea? [Open an issue](https://github.com/Sanketh2o11/ReChord/issues/new/choose). If you want to work on the code, read the [contributing guide](CONTRIBUTING.md) first. For security problems, see [SECURITY.md](SECURITY.md).

## Credits

ReChord is a fork of [BitChord](https://github.com/TeamBitChord/BitChord) by kushagrasinghx and contributors. The original credits are [here](docs/upstream/README.md).

## Disclaimer

ReChord hosts no music. It is an independent project made for education and personal research, and it is not affiliated with Google, YouTube Music, Spotify, Deezer or Telegram. You are responsible for following copyright law and [YouTube's Terms of Service](https://www.youtube.com/t/terms).

## License

[GNU General Public License v3.0](LICENSE)
