# Open Headunit, music and lyrics version

A personal version of **[Open Headunit](https://github.com/andreknieriem/open-headunit)** by Andre Rinas and its
contributors. Their app turns an Android headunit, tablet or phone into an Android Auto receiver. This version adds
music features for slow headunits on wireless Android Auto.

**[Download the newest version](https://github.com/YHang777/open-headunit/releases/latest)**

![The full-screen styles 3D album, Record and 3D crawl, drawn by the app with a made-up song](docs/lyrics.png)
![The full-screen styles Poster, Glass, Aurora, Cinema, Sunlight, Floating, Rain and Big words, drawn by the app with a made-up song](docs/lyrics-scenes.jpg)

- **Smooth mode** for slow headunits: the video goes straight to the display instead of through the graphics chip
- **Music buffer** against stutter on weak Wi-Fi
- **Timed lyrics** over the album picture. The buttons on them:

  | Button | Tap | Hold |
  |---|---|---|
  | Note, bottom right | Hide or show the lyrics; in full screen, change their size | Change their size |
  | Star, bottom left | Change the animation | |
  | Corners | Full screen on or off | |
  | Arrows, bottom left in full screen | Lyrics later («) or earlier (») by a quarter of a second; kept for this song, and the last songs set this way tell where new ones start | |

- **Full-screen lyrics** with previous, play/pause and next. A tap elsewhere or Back leaves. **It covers the map, so use it when parked or leave it to a passenger.**
- **Styles for the full screen:** Poster, Glass, Aurora, Cinema, Sunlight, Floating, Rain, Big words, 3D album, Record and 3D crawl. The first eight are made out of the song's own picture. In Big words the largest word is a window onto it.
- **Styles for the song card too:** Slide, Karaoke, Karaoke zoom and Off. All of them are also under **Lyrics Animation** in the settings.
- **The phone's exact battery level** as a number in a small battery, placed in a free spot of Android Auto's bar

## Set up

You need a headunit that already works with Open Headunit, and wireless Android Auto.
The lyrics expect the song card on the left, where a wide screen has it with **Right-hand drive** set.

1. **On the headunit**, install the `OpenHeadunit_….apk` from the [releases](https://github.com/YHang777/open-headunit/releases/latest).
   It has the same app ID as the original but another signature, so the original has to be uninstalled first, which
   clears its settings. Later versions of this one install over each other.
2. **On the phone**, install [Headunit Link](https://github.com/YHang777/headunit-link/releases/latest) 1.6 or newer and
   open it once.
3. In Open Headunit's settings, turn on **Lyrics**. If music stutters, raise **Music Buffer**; play and pause then
   react a little later.

For connecting the phone in the first place, see the original's
[guide](https://github.com/andreknieriem/open-headunit#how-to-use) and [wiki](https://github.com/andreknieriem/open-headunit/wiki).

## How the lyrics work

The phone finds them with its own internet and sends the headunit only the finished words, so the headunit needs no
internet and has little to do. Without Headunit Link, a headunit with internet searches by itself, which is slower.
Lyrics found once are kept on the headunit.

They come from [LRCLIB](https://lrclib.net), NetEase Cloud Music and Kugou, which are sent the song's title and
artist. Some songs have none. *Timing may be off* means that only a recording of another length was found.

## Is Android Auto slow?

- **Smooth Mode**, under Video in the settings, is on *Automatic*: it keeps your resolution and frame rate, and lowers
  them at the next connection only if the headunit's video decoder says or shows that it is too slow: first to 720p,
  then to 30 fps. *Lightest* asks for 720p and 30 fps at once. None of them changes the sound.
  On old MediaTek chips such as MT8163 and AC8227L, *Automatic* starts at 720p with 60 fps; *Full picture* keeps 1080p.
- The first time, it asks whether you see the Android Auto screen. If the picture is black, tap *Switch renderer*.
- A resolution above that of the screen only costs power.
- Turn **Lyrics** off for a moment to see whether they are the cause.
- Check that the phone has Headunit Link 1.7 or newer.
- The lightest styles are Off, Glass, 3D album and 3D crawl. The others keep moving and cost a little more.

## Problems

- **Lyrics run early or late, by another amount in each song:** Android Auto tells the song's position in whole seconds only.
  Headunit Link 1.7 tells it exactly, once you tap **Allow** under *Lyrics in time with the song* in that app. What is then
  left is mostly the delay of the car's Bluetooth, the same for every song: set it once with the arrows.
- **Music pauses by itself**, for example when the phone's screen goes on or off: some units' Bluetooth player does that.
  **Keep music playing** (on by default) starts it again after about a second, unless someone touched the unit. To pause on
  the phone itself, pause a second time when the music comes back.
- With **Audio Sink** off, the phone plays the music, usually over the unit's Bluetooth. **Media audio** must then be on in
  the phone's Bluetooth settings, and Music Buffer has no effect.

Tell [this repository](https://github.com/YHang777/open-headunit/issues) about the features above, not the original
project, which does not have them. What changed in the original is in its [changelog](CHANGELOG.md).

## Build

```bash
./gradlew :app:assembleGithubDebug
./gradlew :app:testGithubDebugUnitTest
```

## Credits and license

- [Open Headunit](https://github.com/andreknieriem/open-headunit) by Andre Rinas and contributors, which nearly all of
  this app is
- [headunit](https://github.com/mikereidis/headunit) by Michael Reid, which that is based on
- [LIVI](https://github.com/f-io/LIVI) by Lasse Heitgres, for CarPlay

Licensed under the [GNU AGPL v3](LICENSE), like the original.

Android and Android Auto are trademarks of Google LLC; Apple and CarPlay are trademarks of Apple Inc. This project is
not affiliated with or endorsed by either, nor by the lyrics sites.
