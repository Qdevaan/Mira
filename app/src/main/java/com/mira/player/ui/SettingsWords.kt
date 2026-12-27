package com.mira.player.ui

/** What the search in the settings finds. */
internal object SettingsWords {
  /** [title] is what stands on the page, and [more] what else one may call it. */
  class Entry(val title: String, val part: Part, val more: String = "")

  val all = listOf(
    Entry("Appearance", Part.LOOK, "theme dark black light amoled white night mode"),
    Entry("Accent colour", Part.LOOK, "accent tint yellow red green blue theme"),
    Entry("Size", Part.SUBTITLES, "subtitles font larger smaller big text"),
    Entry("Size and position", Part.SUBTITLES, "subtitles position top middle bottom height move"),
    Entry("Wrap long lines", Part.SUBTITLES, "subtitles break newline cut off"),
    Entry("Width", Part.SUBTITLES, "subtitles margin narrow"),
    Entry("In the black bar", Part.SUBTITLES, "subtitles below margins letterbox"),
    Entry("Colour", Part.SUBTITLES, "subtitles color yellow white green cyan"),
    Entry("Outline and background", Part.SUBTITLES, "subtitles outline border shadow background box"),
    Entry("Font", Part.SUBTITLES, "subtitles font serif typewriter handwriting"),
    Entry("Bold", Part.SUBTITLES, "subtitles thick"),
    Entry("Override styled subtitles", Part.SUBTITLES, "ass ssa anime override"),
    Entry("Hide sound descriptions", Part.SUBTITLES, "sdh hearing impaired deaf sounds"),
    Entry("When to show", Part.SUBTITLES, "subtitles on off default always never forced"),
    Entry("Subtitle language", Part.SUBTITLES, "language"),
    Entry("From OpenSubtitles.com", Part.SUBTITLES, "online download key"),
    Entry("Equalizer", Part.SOUND, "bass treble eq presets"),
    Entry("Clearer voices", Part.SOUND, "dialogue speech boost"),
    Entry("Even volume", Part.SOUND, "loudness normalize night compressor"),
    Entry("Skip silence", Part.SOUND, "quiet"),
    Entry("Softer on headphones", Part.SOUND, "crossfeed earphones"),
    Entry("Mono", Part.SOUND, "stereo one ear"),
    Entry("Balance", Part.SOUND, "left right"),
    Entry("Sound language", Part.SOUND, "audio language dub"),
    Entry("Brightness", Part.PICTURE, "darker lighter"),
    Entry("Contrast", Part.PICTURE),
    Entry("Saturation", Part.PICTURE, "saturation color black and white vivid"),
    Entry("Shadows", Part.PICTURE, "gamma shadows"),
    Entry("Tint", Part.PICTURE, "hue tint"),
    Entry("Sharpen", Part.PICTURE, "upscale anime4k anime sharpness"),
    Entry("Eye comfort", Part.PICTURE, "blue light night warm"),
    Entry("Crop black bars", Part.PICTURE, "crop letterbox"),
    Entry("Ambient light", Part.PICTURE, "ambient glow"),
    Entry("Smoother motion", Part.PICTURE, "interpolation fps judder 120"),
    Entry("Deinterlace", Part.PICTURE, "deinterlace interlaced combing"),
    Entry("Decoding", Part.PICTURE, "hardware software acceleration codec chip"),
    Entry("Swipe up and down", Part.GESTURES, "brightness volume gesture"),
    Entry("Swipe sideways to seek", Part.GESTURES, "gesture"),
    Entry("Pinch to zoom", Part.GESTURES, "gesture"),
    Entry("Double tap to skip", Part.GESTURES, "gesture"),
    Entry("Double tap skips by", Part.GESTURES, "seconds 5 10 15 30"),
    Entry("Press and hold to speed up", Part.GESTURES, "speed long press faster"),
    Entry("Quick buttons", Part.GESTURES, "shortcuts quick lock rotate"),
    Entry("Hide buttons after", Part.GESTURES, "hide controls seconds"),
    Entry("Show remaining time", Part.GESTURES, "remaining"),
    Entry("Clock and battery", Part.GESTURES),
    Entry("Resume where I stopped", Part.WATCHING, "resume continue position"),
    Entry("Speed of new videos", Part.WATCHING, "default faster"),
    Entry("Rotation", Part.WATCHING, "rotation orientation landscape portrait"),
    Entry("Autoplay the next episode", Part.WATCHING, "autoplay binge"),
    Entry("Small window when you leave", Part.WATCHING, "picture in picture pip float"),
    Entry("What did they say?", Part.WATCHING, "subtitles skip back"),
    Entry("Skip intros automatically", Part.WATCHING, "opening credits"),
    Entry("Posters", Part.LIBRARY, "covers films shows"),
    Entry("Lock Mira", Part.LIBRARY, "fingerprint password privacy"),
    Entry("Show all types of video files", Part.LIBRARY, "permission all files access srt subtitles vob rmvb missing"),
    Entry("Connections per download", Part.LOADING, "speed faster"),
    Entry("Simultaneous downloads", Part.LOADING, "parallel several two"),
    Entry("Allow mobile data", Part.LOADING, "wifi metered cellular"),
    Entry("Update automatically", Part.UPDATES, "update github upgrade"),
    Entry("Key for GitHub", Part.UPDATES, "update token private"),
    Entry("Save a backup", Part.BACKUP, "export"),
    Entry("Restore a backup", Part.BACKUP, "restore import"),
    Entry("Supported formats", Part.FORMATS, "codecs formats h265 hevc av1 dts dolby"),
  )

  /** Every word has to be in it somewhere. What is called so comes first. */
  fun find(asked: String): List<Entry> {
    val words = asked.lowercase().split(' ').filter { it.isNotBlank() }
    return all.filter { one -> words.all { it in "${one.title} ${one.more} ${one.part.title}".lowercase() } }.sortedByDescending { one -> words.count { it in one.title.lowercase() } }
  }
}
