# Mira

A video player for Android. It plays nearly everything, downloads nearly anything, and keeps to itself: no ads, no account, no tracking.

![A film in Mira, with the few buttons it has](docs/pictures/player.jpg)

| Home | Library | Downloads | Settings |
|---|---|---|---|
| ![The film you were watching fills the first page, and its colours light the rest](docs/pictures/home.jpg) | ![Every film with a poster of its own](docs/pictures/library.jpg) | ![Several files on their way at once](docs/pictures/downloads.jpg) | ![The look: dark, light or black, and the colours](docs/pictures/settings.jpg) |

| In the light | A show | What you can do with a video | Upright |
|---|---|---|---|
| ![The same first page by day](docs/pictures/light.jpg) | ![The episodes of a show, and where you are](docs/pictures/show.jpg) | ![Favourite, later, on a TV, share, rename and the rest](docs/pictures/options.jpg) | ![The player with the phone held upright](docs/pictures/upright.jpg) |

**[Download the latest version](../../releases/latest)** (`Mira.apk`, Android 8 or newer, 64-bit). After that the app updates itself.

## What it does

- **Plays it.** Built on mpv and FFmpeg, in hardware or software: H.264, HEVC, AV1, VP9, ProRes, DTS, TrueHD, and also old ones such as RealVideo,
  Indeo or Cinepak. HDR on screens that have it.
- **Finds it.** Every folder on the phone and the memory card. With your permission also hidden folders, and kinds of files that Android doesn't count as videos.
- **Downloads it.** Videos, music, pictures, documents, apps: share or paste a link, and Mira fetches it over several connections. Many at once or one after
  another, paused and picked up where they were, at an hour you choose, as fast as you allow, only over Wi-Fi if you like. It can also list every file a page
  links to, and you pick. Videos come in the quality and with the languages you choose, and without a watermark.
- **Keeps family and films apart.** Videos from the camera and from messengers are on a page of their own, which can be locked. You decide for each folder
  whether it shows up on the main pages, under "Personal", or not at all.
- **Fingers do the work.** Brightness, volume, seeking with a preview, zoom, double tap, hold to speed up. Each can be turned off where it is made.
- **Subtitles as you like them.** Size, place, colour, font, wrapping, timing; two at once for learning a language; search in what was said; from OpenSubtitles.com.
- **Subtitles for videos that have none.** The phone listens and writes them down, also translated into English. No sound leaves it.
- **Picture and sound.** Colours, shape, sharpening, equalizer, clearer voices, even volume, sound delay for Bluetooth.
- **Tidies up.** Another name for a file, a bin with a way back, copies that take less room, or only the sound of a video.
- **From elsewhere.** Links, streams, and shared folders on a PC.
- **Watch together.** Two phones in the same Wi-Fi show the same moment, each with its own headphones. One leads, the other follows.
- **To another phone.** It scans a code and gets the video straight over your Wi-Fi. It needs a browser, nothing else.
- **On the TV.** Most TVs play what the phone hands them (DLNA), and the phone is the remote control.
- **Large screens.** Tablets, DeX and laptops, with keyboard, mouse and wheel.
- **Lectures.** One speed for a whole folder, and how much of the course is left.
- **Kids mode.** Only the folders you choose, for as long as you say, and only you can end it.
- **Private videos.** Behind your fingerprint, and encrypted if you like (AES-256).
- **Seven languages.** English, Arabic, French, German, Hindi, Spanish and Urdu.

Mira leaves YouTube alone, and doesn't download what is locked, encrypted or live. Please only save what you are allowed to keep.

## Its look

The film you watched last lights the whole app: one soft light on the page, and one colour for what matters. Everything else is grey. Films without a
poster get one, made from a picture in the film. It comes dark, light or black, and in twelve colours if you would rather choose yourself.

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
| [Hugeicons](https://github.com/hugeicons/hugeicons) | MIT |
| [Inter](https://github.com/rsms/inter) | SIL Open Font License |
| The letters of the posters: [nine fonts](app/src/main/assets/licences/Fonts-OFL.txt) | SIL Open Font License |
| The photograph on the first page, by [Greg Rakozy](https://unsplash.com/photos/oMpAz-DN-9I) | Unsplash licence |

The signs of Instagram, TikTok, X, Facebook and Reddit belong to these companies. Mira has nothing to do with them.

Posters and descriptions come from [TVmaze](https://www.tvmaze.com) and [Wikipedia](https://en.wikipedia.org) (CC BY-SA), if you turn them on.

The films in the pictures above don't exist. Each is made of a photograph that somebody gave away on [Unsplash](https://unsplash.com);
their names are in [gallery.txt](.github/scripts/gallery.txt).

## Licence

[GNU General Public License, version 3](LICENSE).
