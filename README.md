# Mira

A simple video player for Android that plays nearly everything.

- Built on [mpv](https://mpv.io) and [FFmpeg](https://ffmpeg.org), through
  [mpv-android-lib](https://github.com/abdallahmehiz/mpv-android) (MIT).
- The preview pictures follow the approach of [mpvKt](https://github.com/abdallahmehiz/mpvKt) (Apache-2.0).
- Posters and what they are about come from [TVmaze](https://www.tvmaze.com) (CC BY-SA) and
  [Wikipedia](https://en.wikipedia.org) (texts CC BY-SA). They are off until turned on.
- The font is [Archivo](https://github.com/Omnibus-Type/Archivo) (SIL Open Font License), the icons are
  [Material Symbols](https://fonts.google.com/icons) (Apache-2.0).
- Licensed under the GNU General Public License, version 3: see [LICENSE](LICENSE).

How it looks is decided in one file, `ui/Tokens.kt`. `docs/ui-audit.md` says what was wrong before.

New versions reach the phone by themselves: the app looks at the releases of this project (`Settings > Updates`). A release has the tag
`v1.0.BUILD`, with the number of the run on GitHub that built it, and the file `Mira.apk` from that run. While the project is private, the app needs a key
that may read its contents, once.

The app speaks English, Arabic, French, German, Hindi, Spanish and Urdu. English stands in the code (`tr("…")`), the others in
`app/src/main/assets/words`. A test fails if one of them misses a text.

Private videos can be encrypted (AES-256, see `data/Closing.kt`). Without the phone's key or the recovery code nobody can open them.
