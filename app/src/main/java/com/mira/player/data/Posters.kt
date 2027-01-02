package com.mira.player.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.mira.player.App
import com.mira.player.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** What is known of a film or a show. Without a [file] nothing was found. */
@Serializable
data class Poster(
  /** The name of the picture in the app's own folder. */
  val file: String? = null,
  /** Such as "2008, Drama, Crime". */
  val about: String = "",
  val text: String = "",
  /** Whom to thank for it, and their page. */
  val from: String = "",
  val page: String = "",
  /** When it was looked for, in ms since 1970. */
  val at: Long = 0,
  /** Someone said that it is the wrong one. */
  val unwanted: Boolean = false,
)

/** One answer to the question for a name. */
data class Found(val id: Long, val title: String, val about: String, val text: String, val picture: String?, val page: String)

/** Asks TVmaze about shows and Wikipedia about films, one after the other, and keeps what they say. Only once it is turned on. */
class Posters(private val context: Context, library: Library, settings: Kept<Settings>, scope: CoroutineScope) {
  private val kept = Kept(context.filesDir.resolve("posters.json"), MapSerializer(String.serializer(), Poster.serializer()), emptyMap(), scope)
  val all: StateFlow<Map<String, Poster>> = kept.flow
  private val folder = context.filesDir.resolve("posters")

  init {
    scope.launch(Dispatchers.IO) {
      // What is personal is nobody else's business
      combine(settings.flow.map { it.posters to it.places }.distinctUntilChanged(), library.videos.filterNotNull()) { (on, places), videos ->
        if (on) Places.sort(videos, places)[Spot.MAIN].orEmpty() else emptyList()
      }
        .collectLatest { videos ->
          while (!look(videos)) delay(OFFLINE_MS)
        }
    }
  }

  fun fileOf(poster: Poster?): File? = poster?.takeIf { !it.unwanted }?.file?.let(folder::resolve)

  fun wrong(key: String) = kept.change { all -> all[key]?.let { all + (key to Poster(at = System.currentTimeMillis(), unwanted = true)) } ?: all }

  /** False if the internet or one of them doesn't answer. */
  private suspend fun look(videos: List<Video>): Boolean {
    val now = System.currentTimeMillis()
    fun isNew(key: String) = kept.now[key].let { it == null || (it.file == null && !it.unwanted && now - it.at > LATER_MS) }
    val shows = Shows.of(videos).filter { isNew(keyOf(it)) }
    val films = videos.filter(::isFilm).distinctBy(::keyOf).filter { isNew(keyOf(it)) }
    for (show in shows) if (!learn(keyOf(show), "TVmaze") { showNamed(show.title) }) return false
    for (film in films) if (!learn(keyOf(film), "Wikipedia") { filmNamed(film.tidy) }) return false
    return true
  }

  private suspend fun learn(key: String, from: String, ask: suspend () -> Found?): Boolean {
    // Nobody needs them while the app can't be seen
    App.app.inFront.first { it }
    val poster = try {
      val found = ask()
      val file = found?.picture?.let { keep(it, key) }
      if (found == null || file == null) Poster(at = System.currentTimeMillis()) else Poster(file, found.about, found.text, from, found.page, System.currentTimeMillis())
    } catch (gone: IOException) {
      Log.w(TAG, "no answer from $from", gone)
      return false
    } catch (stopped: CancellationException) {
      throw stopped
    } catch (odd: RuntimeException) {
      // An answer that makes no sense is none
      Log.w(TAG, "a strange answer from $from", odd)
      Poster(at = System.currentTimeMillis())
    }
    kept.change { it + (key to poster) }
    // They are free for everyone, so nobody should ask too fast
    delay(PAUSE_MS)
    return true
  }

  private suspend fun showNamed(title: String): Found? {
    val found = shows(get("https://api.tvmaze.com/search/shows?q=" + URLEncoder.encode(title, "UTF-8")).decodeToString())
    return pick(title, found) { show ->
      delay(PAUSE_MS)
      names(get("https://api.tvmaze.com/shows/${show.id}/akas").decodeToString())
    }
  }

  private fun filmNamed(tidy: Tidy): Found? = film(tidy, get("https://en.wikipedia.org/w/api.php?" + question(tidy)).decodeToString())

  /** Small enough for a phone, however large theirs is. */
  private fun keep(address: String, key: String): String? {
    if (!address.startsWith("https://")) return null
    val bytes = get(address)
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
    if (size.outWidth <= 0) return null
    var part = 1
    while (size.outWidth / (part * 2) >= WIDE) part *= 2
    val large = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = part }) ?: return null
    val fitting = if (large.width <= WIDE) large else Bitmap.createScaledBitmap(large, WIDE, large.height * WIDE / large.width, true)
    folder.mkdirs()
    val name = Integer.toHexString(key.hashCode()) + ".jpg"
    val new = folder.resolve("$name.new")
    new.outputStream().use { fitting.compress(Bitmap.CompressFormat.JPEG, 88, it) }
    return name.takeIf { new.renameTo(folder.resolve(name)) }
  }

  private fun get(address: String): ByteArray {
    val connection = URL(address).openConnection() as HttpURLConnection
    return try {
      connection.connectTimeout = WAIT
      connection.readTimeout = WAIT
      connection.setRequestProperty("User-Agent", "Mira/${BuildConfig.VERSION_NAME} (Android video player)")
      when (val code = connection.responseCode) {
        200 -> connection.inputStream.use { stream ->
          val bytes = stream.readNBytesOrFewer(LARGEST)
          if (bytes.size >= LARGEST) ByteArray(0) else bytes
        }
        404 -> ByteArray(0)
        else -> throw IOException("${URL(address).host} says $code")
      }
    } finally {
      connection.disconnect()
    }
  }

  companion object {
    private const val TAG = "Mira"
    private const val WAIT = 15_000
    private const val WIDE = 500
    private const val LARGEST = 12 * 1024 * 1024
    private const val PAUSE_MS = 1_200L
    private const val OFFLINE_MS = 10 * 60_000L

    /** A new show may be known in two weeks. */
    private const val LATER_MS = 14 * 24 * 60 * 60_000L
    private const val FILM_MS = 40 * 60_000L

    fun keyOf(show: Show) = "show:" + show.key
    fun keyOf(film: Video) = "film:" + Show.keyOf(film.tidy.title) + "|" + (film.tidy.year ?: "")

    /** Long, and named as films are. What one filmed oneself is nobody else's business. */
    fun isFilm(video: Video): Boolean = !video.hidden && !video.tidy.isEpisode && video.durationMs >= FILM_MS &&
      Show.keyOf(video.tidy.title).isNotEmpty() && (video.tidy.year != null || Names.isRelease(video.name))

    private fun java.io.InputStream.readNBytesOrFewer(most: Int): ByteArray {
      val all = java.io.ByteArrayOutputStream()
      val piece = ByteArray(16 * 1024)
      while (all.size() < most) {
        val count = read(piece, 0, minOf(piece.size, most - all.size()))
        if (count < 0) break
        all.write(piece, 0, count)
      }
      return all.toByteArray()
    }

    // What they answer

    private fun JsonObject.text(name: String) = this[name]?.jsonPrimitive?.contentOrNull.orEmpty()
    private fun read(answer: String): JsonElement? = if (answer.isBlank()) null else Json.parseToJsonElement(answer)

    internal fun plain(html: String): String = html.replace(Regex("<[^>]*>"), "").replace("&nbsp;", " ").replace("&quot;", "\"").replace("&#39;", "'")
      .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").replace(Regex("\\s+"), " ").trim()

    fun shows(answer: String): List<Found> = read(answer)?.jsonArray.orEmpty().mapNotNull { entry ->
      val show = entry.jsonObject["show"] as? JsonObject ?: return@mapNotNull null
      val genres = (show["genres"] ?: return@mapNotNull null).jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull }
      Found(
        id = show["id"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: return@mapNotNull null,
        title = show.text("name"),
        about = (listOf(show.text("premiered").take(4)) + genres.take(3)).filter { it.isNotBlank() }.joinToString(", "),
        text = plain(show.text("summary")),
        picture = (show["image"] as? JsonObject)?.text("original")?.ifEmpty { null },
        page = show.text("url"),
      )
    }

    /** What a show is called elsewhere. */
    fun names(answer: String): List<String> = read(answer)?.jsonArray.orEmpty().map { it.jsonObject.text("name") }

    /** "The Office" and "Office" are the same name here. */
    private fun bare(title: String) = Show.keyOf(title.trim().replace(Regex("^(?i)the\\s+(?=\\S)"), ""))

    /** A wrong poster is worse than none, so the name has to be the same, here or in another country. */
    suspend fun pick(title: String, found: List<Found>, elsewhere: suspend (Found) -> List<String>): Found? {
      found.firstOrNull { Show.keyOf(it.title) == Show.keyOf(title) }?.let { return it }
      found.firstOrNull { bare(it.title) == bare(title) }?.let { return it }
      for (show in found.take(4)) if (elsewhere(show).any { bare(it) == bare(title) }) return show
      // Often only the first half of a long name is used
      return found.firstOrNull { ':' in it.title && bare(it.title.substringBefore(':')) == bare(title) }
    }

    fun question(film: Tidy): String = listOf(
      "action" to "query", "format" to "json", "formatversion" to "2", "redirects" to "1",
      "generator" to "search", "gsrsearch" to listOfNotNull(film.title, film.year, "film").joinToString(" "), "gsrlimit" to "4",
      "prop" to "pageimages|description|extracts|info", "inprop" to "url", "piprop" to "thumbnail", "pithumbsize" to "$WIDE", "pilicense" to "any",
      "exintro" to "1", "explaintext" to "1", "exsentences" to "3", "exlimit" to "4",
    ).joinToString("&") { (name, value) -> "$name=${URLEncoder.encode(value, "UTF-8")}" }

    private val NO_FILM = Regex("""(?i)\b(soundtrack|album|song|novel|book|series|franchise|character|video game|disambiguation|accolades|topics|music|list|actor|actress)\b""")
    private val FILM = Regex("""(?i)\b(films?|movies?|documentary|comedy|drama|thriller|anime)\b""")

    /** The page of the film itself, from the right year, with an upright picture. */
    fun film(tidy: Tidy, answer: String): Found? {
      val pages = (read(answer)?.jsonObject?.get("query") as? JsonObject)?.get("pages")?.jsonArray.orEmpty().map { it.jsonObject }.sortedBy { it["index"]?.jsonPrimitive?.intOrNull ?: 99 }
      val wanted = Show.keyOf(tidy.title)
      val fitting = pages.filter { page ->
        val description = page.text("description")
        val extract = page.text("extract")
        !NO_FILM.containsMatchIn(page.text("title").substringAfter('(', "")) && !NO_FILM.containsMatchIn(description) && FILM.containsMatchIn("$description $extract") &&
          (tidy.year == null || tidy.year.toString() in "${page.text("title")} $description $extract")
      }
      val page = fitting.firstOrNull { Show.keyOf(it.text("title").substringBefore(" (")) == wanted }
        // "Se7en" is only mentioned on the page of "Seven"
        ?: pages.firstOrNull()?.takeIf { it in fitting && tidy.year != null && wanted.length >= 4 && wanted in Show.keyOf(it.text("extract")) }
        ?: return null
      val picture = page["thumbnail"] as? JsonObject
      val wide = picture?.get("width")?.jsonPrimitive?.intOrNull ?: 0
      val high = picture?.get("height")?.jsonPrimitive?.intOrNull ?: 0
      return Found(
        id = 0, title = page.text("title"), about = page.text("description"), text = page.text("extract"),
        picture = picture?.text("source")?.takeIf { it.isNotEmpty() && high > wide * 1.15 }, page = page.text("fullurl"),
      )
    }
  }
}
