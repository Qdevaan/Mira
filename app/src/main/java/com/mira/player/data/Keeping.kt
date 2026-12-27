package com.mira.player.data

import kotlinx.serialization.Serializable

/** A place in a video that one wants to find again. */
@Serializable
data class Mark(val atMs: Long, val note: String = "")

fun List<Mark>.with(mark: Mark): List<Mark> = (filter { it.atMs != mark.atMs } + mark).sortedBy { it.atMs }

/** Puts a video into a collection, or takes it out again. An empty collection is none. */
fun Map<String, List<String>>.turned(name: String, key: String): Map<String, List<String>> {
  val inside = this[name].orEmpty()
  val new = if (key in inside) inside - key else inside + key
  return if (new.isEmpty()) this - name else this + (name to new)
}

/** All that would be lost with the phone, apart from the videos. Without the key for subtitles, because the file may be passed on. */
@Serializable
data class Backup(
  val settings: Settings = Settings(),
  val seen: Map<String, Seen> = emptyMap(),
  val intros: Map<String, Intro> = emptyMap(),
  val marks: Map<String, List<Mark>> = emptyMap(),
  val later: List<String> = emptyList(),
  val collections: Map<String, List<String>> = emptyMap(),
  val hearts: List<String> = emptyList(),
  /** Tells such a file from any other. */
  val mira: Int = 0,
) {
  fun text(): String = Kept.JSON.encodeToString(serializer(), copy(mira = 1, settings = settings.copy(subtitleKey = "")))

  companion object {
    /** Null if it is something else. */
    fun read(text: String): Backup? = runCatching { Kept.JSON.decodeFromString(serializer(), text) }.getOrNull()?.takeIf { it.mira > 0 }

    /** What was watched last counts, wherever that was. */
    fun together(here: Map<String, Seen>, there: Map<String, Seen>): Map<String, Seen> =
      here + there.filter { (key, seen) -> seen.at > (here[key]?.at ?: 0) }

    fun collections(here: Map<String, List<String>>, there: Map<String, List<String>>): Map<String, List<String>> =
      (here.keys + there.keys).associateWith { name -> (here[name].orEmpty() + there[name].orEmpty()).distinct() }

    fun marks(here: Map<String, List<Mark>>, there: Map<String, List<Mark>>): Map<String, List<Mark>> =
      (here.keys + there.keys).associateWith { key -> here[key].orEmpty().fold(there[key].orEmpty()) { all, mark -> all.with(mark) } }
  }
}
