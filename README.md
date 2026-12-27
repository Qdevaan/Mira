# Mira

A video player for Android that plays nearly everything, keeps out of the way, and keeps to itself: no ads, no account, no tracking.

![A film in Mira, with the few buttons it has](docs/pictures/player.jpg)

| Watch | Personal | Settings | Gestures |
|---|---|---|---|
| ![The first page](docs/pictures/watch.jpg) | ![Videos from the camera, on a page of their own](docs/pictures/personal.jpg) | ![The settings, with the accent colours](docs/pictures/settings.jpg) | ![A drawing of what each finger does](docs/pictures/gestures.jpg) |

| Subtitles | Everything else |
|---|---|
| ![Subtitles beside the running film](docs/pictures/subtitles.jpg) | ![More: speed, sleep, sound only and the rest](docs/pictures/more.jpg) |

**[Download the latest version](../../releases/latest)** (`Mira.apk`, Android 8 or newer, 64-bit). After that the app updates itself.

## What it does

- **Plays it.** Built on mpv and FFmpeg, in hardware or software: H.264, HEVC, AV1, VP9, ProRes, DTS, TrueHD, and also old ones such as RealVideo,
  Indeo or Cinepak. HDR on screens that have it.
- **Keeps family and films apart.** Videos from the camera and from messengers are on a page of their own, which can be locked. You decide for each folder
  whether it shows up on the main pages, under "Personal", or not at all.
- **Fingers do the work.** Brightness, volume, seeking with a preview, zoom, double tap, hold to speed up. Each can be turned off where it is made.
- **Subtitles as you like them.** Size, place, colour, font, wrapping, timing; two at once for learning a language; search in what was said; from OpenSubtitles.com.
- **Subtitles for videos that have none.** The phone listens and writes them down, also translated into English. No sound leaves it.
- **Picture and sound.** Colours, shape, sharpening, equalizer, clearer voices, even volume, sound delay for Bluetooth.
- **Downloads.** Share a post from Instagram, TikTok, X, Facebook or almost any page to Mira, and save its video without a watermark. Several connections, a choice of quality and languages, and a list of everything you downloaded.
- **From elsewhere.** Links, streams, and shared folders on a PC.
- **Smaller.** Makes a copy that takes less room, with the phone's own chip, and tells beforehand how large it will be.
- **Watch together.** Two phones in the same Wi-Fi show the same moment, each with its own headphones. One leads, the other follows.
- **To another phone.** It scans a code and gets the video straight over your Wi-Fi. It needs a browser, nothing else.
- **On the TV.** Most TVs play what the phone hands them (DLNA), and the phone is the remote control.
- **Large screens.** Tablets, DeX and laptops, with keyboard, mouse and wheel.
- **Lectures.** One speed for a whole folder, and how much of the course is left.
- **Kids mode.** Only the folders you choose, for as long as you say, and only you can end it.
- **Private videos.** Behind your fingerprint, and encrypted if you like (AES-256).
- **Seven languages.** English, Arabic, French, German, Hindi, Spanish and Urdu.

Mira leaves YouTube alone, and doesn't download what is locked or encrypted. Please only save what you are allowed to keep.

## Privacy

[PRIVACY.md](PRIVACY.md) lists every address the app ever talks to, and why it asks for each permission.

## Building it

You need JDK 21 and the Android SDK.

```
./gradlew :app:assembleRelease
```

Without a `keystore.properties` the APK is unsigned. The workflow in `.github/workflows/build.yml` builds it, runs the tests, and then uses the app on an
emulated phone the way a person would, with pictures of every step. After changing a library, run it with `pin` to renew
`gradle/verification-metadata.xml`.

- `ui/Tokens.kt` holds every colour, size and corner. `TokensTest` fails if a screen goes around it.
- English stands in the code (`tr("…")`), the other languages in `app/src/main/assets/words`. `TrTest` fails if one of them misses a text.
  Corrections by people who speak them are very welcome.
- A release has the tag `v1.0.BUILD`, with the number of the run that built it, and the file `Mira.apk` from that run.

## Credits

Developed by [Qdevaan](https://github.com/Qdevaan).

| Made with | Licence |
|---|---|
| [mpv](https://mpv.io) and [FFmpeg](https://ffmpeg.org), through [mpv-android-lib](https://github.com/abdallahmehiz/mpv-android) | GPL, LGPL, MIT |
| [mpvKt](https://github.com/abdallahmehiz/mpvKt), whose way of making preview pictures Mira follows | Apache 2.0 |
| [Anime4K](https://github.com/bloc97/Anime4K) | MIT |
| [smbj](https://github.com/hierynomus/smbj) | Apache 2.0 |
| [whisper.cpp](https://github.com/ggml-org/whisper.cpp), with models of [Whisper](https://github.com/openai/whisper) by OpenAI | MIT |
| [Jetpack Compose](https://developer.android.com/compose) | Apache 2.0 |
| [Media3](https://github.com/androidx/media) | Apache 2.0 |
| [Archivo](https://github.com/Omnibus-Type/Archivo) | SIL Open Font License |
| [Figtree](https://github.com/erikdkennedy/figtree) | SIL Open Font License |
| [Solar Icons](https://www.figma.com/community/file/1166831539721848736) by 480 Design | CC BY 4.0 |
| [Simple Icons](https://simpleicons.org), for the signs of the pages under "Downloads" | CC0 |

The signs of Instagram, TikTok, X, Facebook and Reddit belong to these companies. Mira has nothing to do with them.

Posters and descriptions come from [TVmaze](https://www.tvmaze.com) and [Wikipedia](https://en.wikipedia.org) (CC BY-SA), if you turn them on.

The pictures above show [Tears of Steel](https://mango.blender.org), [Big Buck Bunny](https://peach.blender.org),
[Elephants Dream](https://orange.blender.org), [Sintel](https://durian.blender.org) and
[Caminandes](https://studio.blender.org/films/caminandes-1/) by the Blender Foundation, licensed under
[CC BY 3.0](https://creativecommons.org/licenses/by/3.0/), Elephants Dream under [CC BY 2.5](https://creativecommons.org/licenses/by/2.5/).

## Licence

[GNU General Public License, version 3](LICENSE).
