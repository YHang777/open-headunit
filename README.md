# Open Headunit, music and lyrics version

A personal version of **[Open Headunit](https://github.com/andreknieriem/open-headunit)** by Andre Rinas and its
contributors. Their app turns an Android headunit, tablet or phone into an Android Auto receiver. This version adds
music features for slow headunits on wireless Android Auto.

**[Download the newest version](https://github.com/YHang777/open-headunit/releases/latest)**

![The full-screen styles 3D album, Record and 3D crawl, drawn by the app with a made-up song](docs/lyrics.png)

- **Smooth mode** for slow headunits: the video goes straight to the display instead of through the graphics chip
- **Music buffer** against stutter on weak Wi-Fi
- **Timed lyrics** over the album picture. The buttons on them:

  | Button | Tap | Hold |
  |---|---|---|
  | Note, bottom right | Hide or show the lyrics; in full screen, change their size | Change their size |
  | Star, bottom left | Change the animation | |
  | Corners | Full screen on or off | |
  | Arrows, bottom left in full screen | Lyrics later («) or earlier (») by a quarter of a second; kept for every song | |

- **Full-screen lyrics** with previous, play/pause and next. A tap elsewhere or Back leaves. **It covers the map, so use it when parked or leave it to a passenger.**
- **Animations:** Slide, Fade, Zoom in, Zoom out, Pop, Slow zoom, Karaoke, Karaoke zoom, and for the full screen 3D album, Record and 3D crawl. Also under **Lyrics Animation** in the settings.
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
- In the performance overlay, **Picture delay** shows where the picture is held up: *arriving* late from the phone, in the
  *video chip*, or, with long *Wi-Fi silent* or *reply* times, on the Wi-Fi.
- Turn **Lyrics** off for a moment to see whether they are the cause.
- Check that the phone has Headunit Link 1.6 or newer.
- The lightest animations are Off, 3D album and 3D crawl. Karaoke and Record keep moving and cost a little more.

## Problems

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
