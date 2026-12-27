package com.mira.player.ui

/** What the search in the settings finds. */
internal object SettingsWords {
  /** [title] is what stands on the page, and [more] what else one may call it. */
  class Entry(val title: String, val part: Part, val more: String = "")

  val all = listOf(
    Entry("Look", Part.LOOK, "theme dark black light amoled white night mode"),
    Entry("One colour", Part.LOOK, "accent tint yellow red green blue theme"),
    Entry("Size", Part.SUBTITLES, "subtitles font larger smaller big text"),
    Entry("Size and place", Part.SUBTITLES, "subtitles position top middle bottom height move"),
    Entry("Wrap long lines", Part.SUBTITLES, "subtitles break newline cut off"),
    Entry("Width", Part.SUBTITLES, "subtitles margin narrow"),
    Entry("In the black bar", Part.SUBTITLES, "subtitles below margins letterbox"),
    Entry("Colour", Part.SUBTITLES, "subtitles color yellow white green cyan"),
    Entry("Behind them", Part.SUBTITLES, "subtitles outline border shadow background box"),
    Entry("Letters", Part.SUBTITLES, "subtitles font serif typewriter handwriting"),
    Entry("Bold", Part.SUBTITLES, "subtitles thick"),
    Entry("Also change styled subtitles", Part.SUBTITLES, "ass ssa anime override"),
    Entry("Only what is said", Part.SUBTITLES, "sdh hearing impaired deaf sounds"),
    Entry("Which ones", Part.SUBTITLES, "subtitles on off default always never forced"),
    Entry("Subtitles in", Part.SUBTITLES, "language"),
    Entry("From OpenSubtitles.com", Part.SUBTITLES, "online download key"),
    Entry("Equalizer", Part.SOUND, "bass treble eq presets"),
    Entry("Clearer voices", Part.SOUND, "dialogue speech boost"),
    Entry("Even volume", Part.SOUND, "loudness normalize night compressor"),
    Entry("Skip silence", Part.SOUND, "quiet"),
    Entry("Softer on headphones", Part.SOUND, "crossfeed earphones"),
    Entry("Mono", Part.SOUND, "stereo one ear"),
    Entry("Balance", Part.SOUND, "left right"),
    Entry("Sound in", Part.SOUND, "audio language dub"),
    Entry("Brightness", Part.PICTURE, "darker lighter"),
    Entry("Contrast", Part.PICTURE),
    Entry("Strength of colours", Part.PICTURE, "saturation color black and white vivid"),
    Entry("Dark parts", Part.PICTURE, "gamma shadows"),
    Entry("Tone", Part.PICTURE, "hue tint"),
    Entry("Sharper", Part.PICTURE, "upscale anime4k anime sharpness"),
    Entry("Easy on the eyes", Part.PICTURE, "blue light night warm"),
    Entry("Cut off black bars", Part.PICTURE, "crop letterbox"),
    Entry("Light beside the picture", Part.PICTURE, "ambient glow"),
    Entry("Smoother motion", Part.PICTURE, "interpolation fps judder 120"),
    Entry("Remove fine lines", Part.PICTURE, "deinterlace interlaced combing"),
    Entry("Decoding", Part.PICTURE, "hardware software acceleration codec chip"),
    Entry("Swipe up and down", Part.GESTURES, "brightness volume gesture"),
    Entry("Swipe sideways to seek", Part.GESTURES, "gesture"),
    Entry("Pinch to zoom", Part.GESTURES, "gesture"),
    Entry("Double tap to skip", Part.GESTURES, "gesture"),
    Entry("A double tap skips", Part.GESTURES, "seconds 5 10 15 30"),
    Entry("Holding a finger down plays at", Part.GESTURES, "speed long press faster"),
    Entry("Buttons at the top", Part.GESTURES, "shortcuts quick lock rotate"),
    Entry("On the screen", Part.GESTURES, "hide controls seconds"),
    Entry("Time that is left", Part.GESTURES, "remaining"),
    Entry("Clock and battery", Part.GESTURES),
    Entry("Go on where I was", Part.WATCHING, "resume continue position"),
    Entry("Speed of new videos", Part.WATCHING, "default faster"),
    Entry("Turning the phone", Part.WATCHING, "rotation orientation landscape portrait"),
    Entry("Play the next episode by itself", Part.WATCHING, "autoplay binge"),
    Entry("Small window when you leave", Part.WATCHING, "picture in picture pip float"),
    Entry("What did they say?", Part.WATCHING, "subtitles skip back"),
    Entry("Skip intros without asking", Part.WATCHING, "opening credits"),
    Entry("Posters", Part.LIBRARY, "covers films shows"),
    Entry("Lock Mira", Part.LIBRARY, "fingerprint password privacy"),
    Entry("Show every kind of video file", Part.LIBRARY, "permission all files access srt subtitles vob rmvb missing"),
    Entry("Connections for a download", Part.LOADING, "speed faster"),
    Entry("Downloads at the same time", Part.LOADING, "parallel several two"),
    Entry("Also over mobile data", Part.LOADING, "wifi metered cellular"),
    Entry("Get new versions by itself", Part.UPDATES, "update github upgrade"),
    Entry("Key for GitHub", Part.UPDATES, "update token private"),
    Entry("Save a backup", Part.BACKUP, "export"),
    Entry("Bring one back", Part.BACKUP, "restore import"),
    Entry("What Mira can play", Part.FORMATS, "codecs formats h265 hevc av1 dts dolby"),
  )

  /** Every word has to be in it somewhere. What is called so comes first. */
  fun find(asked: String): List<Entry> {
    val words = asked.lowercase().split(' ').filter { it.isNotBlank() }
    return all.filter { one -> words.all { it in "${one.title} ${one.more} ${one.part.title}".lowercase() } }.sortedByDescending { one -> words.count { it in one.title.lowercase() } }
  }
}
