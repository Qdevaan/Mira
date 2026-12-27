package com.mira.player.data

import com.mira.player.ui.Thumbs
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.mira.player.App
import com.mira.player.tr
import com.mira.player.ui.size
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Gives one video to devices in the same network: another phone, a tablet, a computer. They need no app for it, only a browser.
 * It goes straight from here to there. Each time there is a new secret in the address, and it ends when one leaves the page.
 */
class Near(private val context: Context) {
  /** [page] is for people, [file] for players. */
  class Given(val video: Video, val page: String, val file: String)

  private var doorway: Doorway? = null

  /** How far the other one has come, as a part of the whole. */
  val part = MutableStateFlow(0f)

  /** Null without a network that others could be in. */
  fun give(video: Video): Given? {
    end()
    val sent = AtomicLong()
    val host = host() ?: return null
    // An apostrophe would end the text it stands in on the page
    val name = "/" + Uri.encode(video.name).replace("'", "%27")
    val new = Doorway(
      patienceMs = 5_000, everyone = true, secretBytes = 6,
      heads = { path ->
        val save = if (path.endsWith(SAVE)) listOf("Content-Disposition: attachment; filename*=UTF-8''" + Uri.encode(video.name)) else emptyList()
        listOf("Content-Type: " + kindOf(video.name), "transferMode.dlna.org: Streaming", "contentFeatures.dlna.org: " + Tv.FEATURES) + save
      },
      answers = { path -> if (path == "/") Doorway.Answer("text/html; charset=utf-8", page(video, name, Thumbs.forPage(context, video))) else null },
    ) { path ->
      if (Uri.decode(path.substringBefore('?')) != "/" + video.name) throw IOException("no such video")
      val bits = bits(context, video)
      // Who only plays it jumps around in it. That says nothing about how much is there
      if (path.endsWith(SAVE)) Counted(bits) { more -> part.value = (sent.addAndGet(more.toLong()).toFloat() / video.size.coerceAtLeast(1)).coerceAtMost(1f) } else bits
    }
    doorway = new
    return Given(video, new.address("/", host), new.address(name, host))
  }

  fun end() {
    doorway?.shut()
    doorway = null
    part.value = 0f
  }

  private class Counted(private val bits: Bits, private val told: (Int) -> Unit) : Bits by bits {
    override fun read(into: ByteBuffer, from: Long): Int = bits.read(into, from).also { if (it > 0) told(it) }
  }

  companion object {
    private const val SAVE = "?save"

    fun bits(context: Context, video: Video): Bits = App.app.pcs.file(video.uri)
      ?: ParcelFileDescriptor.AutoCloseInputStream(context.contentResolver.openFileDescriptor(video.uri, "r") ?: throw IOException("gone")).channel.bits()

    /** What browsers and televisions call it. */
    fun kindOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
      "mp4", "m4v" -> "video/mp4"
      "mkv" -> "video/x-matroska"
      "webm" -> "video/webm"
      "mov" -> "video/quicktime"
      "avi" -> "video/x-msvideo"
      "ts", "m2ts", "mts" -> "video/mp2t"
      "mpg", "mpeg", "vob" -> "video/mpeg"
      "wmv" -> "video/x-ms-wmv"
      "flv" -> "video/x-flv"
      "3gp" -> "video/3gpp"
      else -> "video/*"
    }

    /** Where others in the Wi-Fi find this phone, or in its own hotspot. */
    fun host(): String? = runCatching {
      NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback && !it.isPointToPoint }.flatMap { net ->
        net.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }.map { net.name to it.hostAddress }
      }.filter { (name, _) -> rank(name) != null }.minByOrNull { (name, _) -> rank(name)!! }?.second
    }.getOrNull()

    /** The mobile network also gives addresses that look like those of a Wi-Fi, but nobody else is in there. */
    private fun rank(name: String): Int? = when {
      listOf("rmnet", "ccmni", "pdp", "tun", "dummy", "v4-").any(name::startsWith) -> null
      "wlan" in name || name.startsWith("ap") -> 0
      name.startsWith("eth") || name.startsWith("usb") || name.startsWith("rndis") -> 1
      else -> 2
    }

    /** The look of the pages that others open in their browser: the same greys, one column, and nothing that goes beyond its edges. */
    internal const val DRESS = "body{margin:0;min-height:100vh;display:grid;grid-template-columns:minmax(0,480px);place-content:center;gap:16px;padding:24px;box-sizing:border-box;background:#000;color:#f0f0f0;font:16px/24px system-ui,sans-serif}" +
      "h1{margin:0;font-size:20px;line-height:24px;overflow-wrap:anywhere}p{margin:0;color:#ababab}img{display:block;width:100%;height:auto;max-height:40vh;object-fit:cover;border-radius:12px}video{width:100%;max-height:80vh}" +
      "a,button{display:block;border:0;padding:12px 24px;border-radius:16px;text-align:center;font:inherit;font-size:min(16px,4.5vw);font-weight:600;white-space:nowrap;text-decoration:none;background:#242424;color:#f0f0f0}" +
      ".first{background:#f0f0f0;color:#141414}:focus-visible{outline:2px solid #f0f0f0;outline-offset:3px}[hidden]{display:none}"

    internal fun safe(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** What the other one sees. The link for Mira is one that Android gives to it, if it is there. */
    private fun page(video: Video, name: String, picture: String): String = """<!DOCTYPE html>
<html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>${safe(video.title)}</title><style>$DRESS</style></head><body>$picture<h1>${safe(video.title)}</h1><p>${safe(size(video.size))}</p>
<a class="first" href=".$name$SAVE" download>${safe(tr("Save on this device"))}</a><a id="mira" href=".$name" hidden>${safe(tr("Play in Mira"))}</a>
<script>if(/Android/.test(navigator.userAgent)){var a=document.getElementById('mira');a.hidden=false;a.href='intent://'+location.host+location.pathname+'$name'.slice(1)+'#Intent;scheme=http;type=video/*;package=com.mira.player;end'}</script>
</body></html>"""
  }
}
