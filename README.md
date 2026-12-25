<p align="center">
  <a href="https://sanketh2o11.github.io/ReChord/"><img src="docs/readme-hero.webp" alt="ReChord. For the songs you come back to. Five screens: Replay, Home, Now Playing, Lyrics and Library."></a>
</p>

<h3 align="center">YouTube Music and the songs on your phone, in one queue.</h3>

<p align="center">
  <a href="https://github.com/Sanketh2o11/ReChord/releases/download/v1.13/ReChord-v1.13.apk"><img src="docs/download.png" width="238" alt="Download ReChord 1.13 for Android"></a><br>
  <sub>Android 8.0 or later · Free and open source</sub>
</p>

<p align="center">
  <a href="https://github.com/Sanketh2o11/ReChord/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/Sanketh2o11/ReChord?style=flat&amp;color=80ffda&amp;labelColor=101526"></a>
  <a href="https://github.com/Sanketh2o11/ReChord/releases"><img alt="Downloads" src="https://img.shields.io/github/downloads/Sanketh2o11/ReChord/total?style=flat&amp;color=80ffda&amp;labelColor=101526"></a>
  <a href="LICENSE"><img alt="GPL v3 license" src="https://img.shields.io/badge/license-GPLv3-ff8875?labelColor=101526"></a>
</p>

<p align="center">
  <a href="#features"><b>Features</b></a> ·
  <a href="#install"><b>Install</b></a> ·
  <a href="https://github.com/Sanketh2o11/ReChord/releases/latest"><b>What’s new</b></a> ·
  <a href="https://sanketh2o11.github.io/ReChord/"><b>Website</b></a> ·
  <a href="#help"><b>Help</b></a>
</p>

---

## Features

<table>
<tr>
<td width="50%" valign="top">

#### Listen

- YouTube Music and your own files together
- Synced lyrics you can translate
- Crossfade, Automix and an equalizer
- Songs saved for offline

</td>
<td width="50%" valign="top">

#### Collect

- Tap **+** to fill a playlist from suggestions, recent plays or search
- Like a song right from the mini player
- Bring in a public Spotify playlist with its link
- See your top songs and artists in Replay

</td>
</tr>
<tr>
<td width="50%" valign="top">

#### Take it along

- Android Auto in the car
- Chromecast and Google Cast speakers
- A lock screen player and home screen widgets
- Listen together with friends, using a party code

</td>
<td width="50%" valign="top">

#### Make it yours

- Nine app icons
- Discord status, Last.fm and ListenBrainz
- Separate sound quality for Wi-Fi and mobile data
- 19 languages

</td>
</tr>
</table>

## Install

1. **[Download ReChord](https://github.com/Sanketh2o11/ReChord/releases/download/v1.13/ReChord-v1.13.apk)** on your Android phone or tablet.
2. Open the file and tap **Install**. If Android asks, allow your browser to install apps.
3. For later versions, update from inside the app. Don’t uninstall first, or you’ll lose your data.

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
bash gradlew :app:assembleDevDebug -Pbitchord.bundleWear=false
```

The APKs land in `app/build/outputs/apk/dev/debug/` and install next to the released app. More in the [developer notes](ADDITIONAL.md).

</details>

## Help

Something not working, or an idea to share? [Open an issue](https://github.com/Sanketh2o11/ReChord/issues/new/choose). If ReChord won’t install, include your phone model, Android version, the file you chose and the exact error.

Want to pitch in? Start with the [contributing guide](CONTRIBUTING.md). For security problems, see [SECURITY.md](SECURITY.md).

---

<p align="center">
  <sub>Based on <a href="https://github.com/TeamBitChord/BitChord">BitChord</a> by kushagrasinghx and contributors · <a href="docs/upstream/README.md">Original credits</a> · <a href="LICENSE">GNU GPL v3</a></sub>
</p>

<p align="center">
  <sub>ReChord is an independent project for education and personal research. It hosts no music and is not affiliated with Google, YouTube Music, Spotify, Deezer or Telegram. Follow copyright law and the terms of the services you use, including <a href="https://www.youtube.com/t/terms">YouTube’s Terms of Service</a>.</sub>
</p>
