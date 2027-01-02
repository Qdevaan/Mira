package com.mira.player.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** Many addresses at once: pasted ones, or those that are on a [page]. */
class Many(val all: List<Loadable>, val page: String? = null) {
  /** What one most likely came for. Pages are full of pictures, but hardly anybody wants those. */
  val usual: Set<String> get() = (if (page == null) all else all.filter { it.kind != FileKind.PICTURE }.ifEmpty { all }).mapTo(HashSet()) { it.address }
}

/** One of many things that can be downloaded. */
data class Loadable(val address: String, val name: String, val kind: FileKind, val ending: String = "") {
  companion object {
    /** What the address itself says, with the [text] that leads there. [sure] is what the page shows it as. */
    fun of(address: String, text: String = "", sure: FileKind? = null): Loadable {
      val called = Offerings.decoded(Links.nameOf(address))
      val ending = Kinds.endingOf(called)?.takeIf(Kinds::known).orEmpty()
      val own = if (ending.isEmpty() && !Kinds.isProgram(called)) called else called.substringBeforeLast('.')
      // Many files are called by numbers alone. Then what is written there says more
      val name = if (text.length > 2 && (own.length < 3 || NUMBER.matches(own))) text.take(80).removeSuffix(".$ending") else own
      return Loadable(address, Offerings.clean(name), if (ending.isNotEmpty()) Kinds.of(ending) else sure ?: if (Links.isMedia(address)) FileKind.VIDEO else FileKind.OTHER, ending)
    }

    private val NUMBER = Regex("""[0-9a-fA-F_\-.]+""")

    /** What is on a page, as assets/page/all.js tells it. Links to other pages aren't files. */
    fun read(answer: String?): List<Loadable> = runCatching {
      json.decodeFromString(ListSerializer(Row.serializer()), json.decodeFromString(String.serializer(), answer!!))
    }.getOrDefault(emptyList()).mapNotNull { row ->
      val sure = when (row.what) {
        "video" -> FileKind.VIDEO
        "audio" -> FileKind.SOUND
        "image" -> FileKind.PICTURE
        "file" -> FileKind.OTHER
        else -> null
      }
      of(row.at, row.text, sure).takeIf { (sure != null || Links.isFile(row.at)) && !Pages.isClosed(row.at) }
    }.distinctBy { it.address }

    private val json = Json { ignoreUnknownKeys = true }
  }

  @Serializable
  private class Row(val at: String = "", val text: String = "", val what: String = "")
}
