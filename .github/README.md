<div align="center">

<img src="banner.svg" width="100%" alt="Lo'ak: your music, from your own server.">

A free, open-source music player for Navidrome and other (Open)Subsonic servers.<br>
On your phone, in your car, on your desktop.

[**Download**](https://loak.app/download/) · [Open the web app](https://web.loak.app) ·
[loak.app](https://loak.app) · [Release notes](https://github.com/loakapp/loak/releases)

<img src="../website/assets/img/home.webp" width="24%" alt="Home: speed dial, mixes and quick picks">
<img src="../website/assets/img/now-playing.webp" width="24%" alt="Now playing">
<img src="../website/assets/img/lyrics.webp" width="24%" alt="Synced lyrics">
<img src="../website/assets/img/theme-a.webp" width="24%" alt="Colour themes">

</div>

## What it does

- **Every screen.** Android, iPhone and iPad, Linux, macOS, Windows and the web, with
  layouts made for phones, tablets, desktops and the car.
- **Android Auto, built in.** Your library, mixes and downloads on the car's screen. On
  Android Automotive, Lo'ak runs on the car itself.
- **Pick up where you left off.** Lo'ak saves your queue to your server as you listen; open
  it on another device and carry on from the same spot.
- **Offline.** Download albums and playlists; scrobbles wait until you're back online.
- **Lyrics that follow the singer.** Synced lyrics, word by word where they have it, from
  your server or from LRCLIB and other providers you turn on.
- **Mixes and discovery.** Instant mixes from any song, album or artist. Navidrome smart
  playlists, AudioMuse-AI sonic mixes, and new albums to find through Deezer and
  ListenBrainz, downloaded by Lidarr.
- **Your colours.** Pick a palette, follow your wallpaper, or let each album take its
  artwork's colours.
- **Sound.** ReplayGain, transcoding, and an equaliser on Android.
- **Private.** No account with us. Crash reports carry no names, servers or songs, and you
  can turn them off.

Lo'ak works with [Navidrome](https://navidrome.org) (where it's tested most),
[gonic](https://github.com/sentriz/gonic), [LMS](https://github.com/epoupon/lms) and other
(Open)Subsonic servers. Some features need an OpenSubsonic server. It doesn't stream music
of its own: you need a server with your music on it.

## Download

<a href="https://loak.app/download/"><img src="download.svg" width="100%" alt="Download Lo'ak for Android, iPhone and iPad, Linux, macOS, Windows or the web"></a>

## Building

Lo'ak is Kotlin Multiplatform with Compose Multiplatform: one codebase for every platform.
You need JDK 21, the Android SDK, and a machine with more than 16 GB of RAM; iOS needs a
Mac with Apple Silicon and Xcode.

```bash
./gradlew :loakApp:assembleDebug               # Android APK
./gradlew :loakDesktop:run                     # desktop app
./gradlew :webApp:wasmJsBrowserDevelopmentRun  # web app
```

[CONTRIBUTING.md](CONTRIBUTING.md) has the rest, and what contributions are welcome.

## Privacy

Lo'ak has no account and no server of its own. Crash reports go to Sentry (EU) without
names, server addresses, file paths or song titles, and you can turn them off. Services you
connect hear from Lo'ak only once you connect them. The [privacy policy](https://loak.app/privacy/)
has the details.

## Support

Lo'ak is free, with no ads and no subscription. If it's useful to you, you can
[donate](https://depau.eu/donate/) to support its development.

## Credits

Lo'ak started as a fork of [Navic](https://github.com/ssalggnikool/Navic) and is developed
separately. It's free software under the [GNU GPL-3.0](../LICENSE).
