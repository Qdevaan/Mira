package com.mira.player.ui

import com.mira.player.said
import com.mira.player.tr

/** What the search in the settings finds. */
internal object SettingsWords {
  /** [title] is what stands on the page, and [more] what else one may call it. */
  class Entry(val english: String, val part: Part, val more: String = "") {
    val title: String get() = tr(english)
  }

  val all = listOf(
    Entry(said("Appearance"), Part.LOOK, "theme dark black light amoled white night mode"),
    Entry(said("App language"), Part.LANGUAGE, "translate english urdu arabic hindi spanish french german اردو العربية हिन्दी español français deutsch"),
    Entry(said("Accent colour"), Part.LOOK, "accent tint pink red orange yellow lime green teal blue purple theme color"),
    Entry(said("Size"), Part.SUBTITLES, "subtitles font larger smaller big text"),
    Entry(said("Position"), Part.SUBTITLES, "subtitles position top middle bottom height move"),
    Entry(said("Wrap long lines"), Part.SUBTITLES, "subtitles break newline cut off"),
    Entry(said("Width"), Part.SUBTITLES, "subtitles margin narrow"),
    Entry(said("In the black bar"), Part.SUBTITLES, "subtitles below margins letterbox"),
    Entry(said("Colour"), Part.SUBTITLES, "subtitles color yellow white green cyan"),
    Entry(said("Outline and background"), Part.SUBTITLES, "subtitles outline border shadow background box"),
    Entry(said("Font"), Part.SUBTITLES, "subtitles font serif typewriter handwriting"),
    Entry(said("Bold"), Part.SUBTITLES, "subtitles thick"),
    Entry(said("Override styled subtitles"), Part.SUBTITLES, "ass ssa anime override"),
    Entry(said("Hide sound descriptions"), Part.SUBTITLES, "sdh hearing impaired deaf sounds"),
    Entry(said("When to show"), Part.SUBTITLES, "subtitles on off default always never forced"),
    Entry(said("Subtitle language"), Part.SUBTITLES, "language"),
    Entry(said("From OpenSubtitles.com"), Part.SUBTITLES, "online download key"),
    Entry(said("Equalizer"), Part.SOUND, "bass treble eq presets"),
    Entry(said("Clearer voices"), Part.SOUND, "dialogue speech boost"),
    Entry(said("Even volume"), Part.SOUND, "loudness normalize night compressor"),
    Entry(said("Skip silence"), Part.SOUND, "quiet"),
    Entry(said("Softer on headphones"), Part.SOUND, "crossfeed earphones"),
    Entry(said("Mono"), Part.SOUND, "stereo one ear"),
    Entry(said("Balance"), Part.SOUND, "left right"),
    Entry(said("Sound language"), Part.SOUND, "audio language dub"),
    Entry(said("Brightness"), Part.PICTURE, "darker lighter"),
    Entry(said("Contrast"), Part.PICTURE),
    Entry(said("Saturation"), Part.PICTURE, "saturation color black and white vivid"),
    Entry(said("Shadows"), Part.PICTURE, "gamma shadows"),
    Entry(said("Tint"), Part.PICTURE, "hue tint"),
    Entry(said("Sharpen"), Part.PICTURE, "upscale anime4k anime sharpness"),
    Entry(said("Eye comfort"), Part.PICTURE, "blue light night warm"),
    Entry(said("Crop black bars"), Part.PICTURE, "crop letterbox"),
    Entry(said("Ambient light"), Part.PICTURE, "ambient glow"),
    Entry(said("Smoother motion"), Part.PICTURE, "interpolation fps judder 120"),
    Entry(said("Deinterlace"), Part.PICTURE, "deinterlace interlaced combing"),
    Entry(said("Decoding"), Part.PICTURE, "hardware software acceleration codec chip"),
    Entry(said("Swipe up and down"), Part.GESTURES, "brightness volume gesture"),
    Entry(said("Swipe sideways to seek"), Part.GESTURES, "gesture"),
    Entry(said("Pinch to zoom"), Part.GESTURES, "gesture"),
    Entry(said("Double tap to skip"), Part.GESTURES, "gesture"),
    Entry(said("Double tap skips by"), Part.GESTURES, "seconds 5 10 15 30"),
    Entry(said("Press and hold to speed up"), Part.GESTURES, "speed long press faster"),
    Entry(said("Quick buttons"), Part.GESTURES, "shortcuts quick lock rotate"),
    Entry(said("Hide buttons after"), Part.GESTURES, "hide controls seconds"),
    Entry(said("Show remaining time"), Part.GESTURES, "remaining"),
    Entry(said("Clock and battery"), Part.GESTURES),
    Entry(said("Resume where I stopped"), Part.WATCHING, "resume continue position"),
    Entry(said("Speed of new videos"), Part.WATCHING, "default faster"),
    Entry(said("Rotation"), Part.WATCHING, "rotation orientation landscape portrait"),
    Entry(said("Autoplay the next episode"), Part.WATCHING, "autoplay binge"),
    Entry(said("Small window when you leave"), Part.WATCHING, "picture in picture pip float"),
    Entry(said("What did they say?"), Part.WATCHING, "subtitles skip back"),
    Entry(said("Skip intros automatically"), Part.WATCHING, "opening credits"),
    Entry(said("Posters"), Part.LIBRARY, "covers films shows"),
    Entry(said("Choose folders"), Part.LIBRARY, "hide exclude include whatsapp camera dcim personal family sections tabs"),
    Entry(said("Kids mode"), Part.LIBRARY, "children time limit pin folders parents"),
    Entry(said("Lock “Personal”"), Part.LIBRARY, "fingerprint family whatsapp camera"),
    Entry(said("Lock Mira"), Part.LIBRARY, "fingerprint password privacy"),
    Entry(said("Hidden folders and rare types"), Part.LIBRARY, "permission all files access srt subtitles vob rmvb missing nomedia scan show types"),
    Entry(said("Usual quality"), Part.LOADING, "download resolution 1080p 4k 720p hd"),
    Entry(said("Connections per download"), Part.LOADING, "speed faster"),
    Entry(said("Simultaneous downloads"), Part.LOADING, "parallel several two"),
    Entry(said("Speed limit"), Part.LOADING, "download slow bandwidth throttle"),
    Entry(said("Where they go"), Part.LOADING, "download folder location memory card sd save"),
    Entry(said("Allow mobile data"), Part.LOADING, "wifi metered cellular"),
    Entry(said("Sign out of web pages"), Part.LOADING, "cookies login instagram tiktok facebook browser privacy"),
    Entry(said("Update automatically"), Part.UPDATES, "update github upgrade"),
    Entry(said("Save a backup"), Part.BACKUP, "export"),
    Entry(said("Restore a backup"), Part.BACKUP, "restore import"),
    Entry(said("Supported formats"), Part.FORMATS, "codecs formats h265 hevc av1 dts dolby"),
    Entry(said("About Mira"), Part.ABOUT, "credits developer author licence license open source privacy permissions github version"),
  )

  /** Every word has to be in it somewhere. What is called so comes first. */
  fun find(asked: String): List<Entry> {
    val words = asked.lowercase().split(' ').filter { it.isNotBlank() }
    return all.filter { one -> words.all { it in "${one.title} ${one.english} ${one.more} ${one.part.title}".lowercase() } }.sortedByDescending { one -> words.count { it in one.title.lowercase() } }
  }
}
