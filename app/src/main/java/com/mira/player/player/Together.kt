package com.mira.player.player

import android.net.Uri
import android.os.SystemClock
import com.mira.player.App
import com.mira.player.data.Doorway
import com.mira.player.data.Follow
import com.mira.player.data.Kept
import com.mira.player.data.Lead
import com.mira.player.data.Link
import com.mira.player.data.Near
import com.mira.player.data.Video
import com.mira.player.data.Web
import com.mira.player.tr
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The same video on several devices at the same moment, each with its own headphones. One of them leads and hands over the video, and the
 * others ask it every second where it is. All of it stays in the Wi-Fi. [scope] has to be the main thread's.
 */
class Together(private val app: App, private val player: Player, private val scope: CoroutineScope) {
  sealed interface State {
    /** The others find it at [page]. */
    data class Leads(val page: String, val others: Int) : State

    /** [lost] when the other one doesn't answer any more. */
    data class Follows(val lost: Boolean) : State
  }

  private val _state = MutableStateFlow<State?>(null)
  val state = _state.asStateFlow()

  private var doorway: Doorway? = null
  private var job: Job? = null

  /** Where this phone was, and when: the player only says it now and then. */
  @Volatile private var known = 0L to 0L

  init {
    player.positionMs.onEach { known = it to SystemClock.elapsedRealtime() }.launchIn(scope)
  }

  private fun now(): Long {
    val (at, since) = known
    if (player.paused.value || player.waiting.value) return at
    return at + ((SystemClock.elapsedRealtime() - since).coerceIn(0, 1_000) * player.speed.value).toLong()
  }

  // The one that leads

  /** When each of the others last asked. */
  private val others = ConcurrentHashMap<String, Long>()

  /** False if this phone isn't in a network. */
  suspend fun lead(): Boolean {
    end()
    val host = withContext(Dispatchers.IO) { Near.host() } ?: return false
    val new = Doorway(
      patienceMs = 5_000, everyone = true, secretBytes = 6,
      heads = { path -> listOf("Content-Type: " + Near.kindOf(Uri.decode(path.substringBefore('?')))) },
      answers = { path ->
        when (path.substringBefore('?')) {
          "/" -> Doorway.Answer("text/html; charset=utf-8", page())
          NOW -> {
            others[path.substringAfter("me=", "")] = SystemClock.elapsedRealtime()
            Doorway.Answer("application/json", Kept.JSON.encodeToString(Lead.serializer(), told()))
          }
          else -> null
        }
      },
    ) { path ->
      val video = shared()?.takeIf { pathOf(it) == path.substringBefore('?') } ?: throw IOException("no such video")
      Near.bits(app, video)
    }
    doorway = new
    val page = withContext(Dispatchers.IO) { new.address("/", host) }
    others.clear()
    _state.value = State.Leads(page, 0)
    job = scope.launch {
      var alone = 0
      while (alone < FORGOTTEN) {
        delay(1_000)
        val still = SystemClock.elapsedRealtime() - 4_000
        others.values.removeAll { it < still }
        _state.value = State.Leads(page, others.size)
        // Nobody is there and nothing plays, so somebody forgot to end it
        if (others.isEmpty() && player.paused.value) alone++ else alone = 0
      }
      end()
    }
    return true
  }

  /** What is private stays here, and what comes from the internet isn't this phone's to give. */
  private fun shared(): Video? = player.video.value?.takeIf(::mayShare)

  private fun told(): Lead {
    val video = shared() ?: return Lead()
    return Lead(pathOf(video), now(), player.paused.value || player.waiting.value || !player.loaded.value, player.speed.value)
  }

  /** Without an app it works in a browser too, if that knows the format. */
  private fun page(): String {
    val video = shared()
    val name = video?.let(::pathOf).orEmpty()
    fun safe(text: String) = Near.safe(text)
    return """<!DOCTYPE html>
<html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>${safe(video?.title ?: "Mira")}</title><style>
body{margin:0;min-height:100vh;display:grid;place-content:center;gap:16px;padding:24px;box-sizing:border-box;background:#000;color:#f2f1ef;font:16px/24px system-ui,sans-serif}
h1{margin:0;font-size:20px;line-height:24px;overflow-wrap:anywhere}p{margin:0;color:#ababab}video{width:100%;max-height:80vh}
a,button{display:block;border:0;padding:12px 24px;border-radius:16px;text-align:center;font:inherit;font-weight:600;text-decoration:none;background:#242424;color:#f2f1ef}.first{background:#f2f1ef;color:#141414}[hidden]{display:none}
</style></head><body><h1>${safe(video?.title.orEmpty())}</h1><p>${safe(tr("You see the same as the other phone, at the same moment."))}</p><p id="cant" hidden>${safe(tr("This browser can't play the video. Mira can."))}</p>
<a id="mira" class="first" href="#" hidden>${safe(tr("Watch in Mira"))}</a><button id="here">${safe(tr("Watch in this browser"))}</button><video id="v" playsinline hidden></video>
<script>
var v=document.getElementById('v'),m=document.getElementById('mira'),h=document.getElementById('here'),path='',me=Math.random().toString(36).slice(2);
if(/Android/.test(navigator.userAgent)){m.hidden=false;m.href='intent://'+location.host+location.pathname+'$name$WITH'.slice(1)+'#Intent;scheme=http;type=video/*;package=com.mira.player;end'}else h.className='first';
function ask(){var t=Date.now();fetch('.$NOW?me='+me).then(function(r){return r.json()}).then(function(n){
if(!n.path){v.pause();return}
if(n.path!=path){path=n.path;v.src='.'+path}
var to=(n.atMs+(n.paused?0:(Date.now()-t)/2*n.speed))/1000,off=to-v.currentTime;
if(n.paused){v.pause();if(Math.abs(off)>.25)v.currentTime=to}else{if(v.paused&&!v.ended)v.play();if(Math.abs(off)>2.5)v.currentTime=to;v.playbackRate=n.speed*(Math.abs(off)>.12&&Math.abs(off)<=2.5?(off>0?1.05:.95):1)}
}).catch(function(){v.pause()})}
v.onerror=function(){document.getElementById('cant').hidden=false};
h.onclick=function(){h.hidden=true;m.hidden=true;v.hidden=false;ask();setInterval(ask,1000)};
</script></body></html>"""
  }

  // The one that follows

  /** Whether an address belongs to somebody who leads. */
  fun isLed(address: String) = address.endsWith(WITH) && Follow.isNear(address)

  fun follow(address: String) {
    end()
    val base = address.removeSuffix(WITH).substringBeforeLast('/')
    var playing = "/" + address.removeSuffix(WITH).substringAfterLast('/')
    // Not among the recent links: tomorrow nobody is there any more
    player.play(Link(address).video(), fromStart = true)
    _state.value = State.Follows(lost = false)
    val me = UUID.randomUUID().toString().take(8)
    job = scope.launch {
      var silent = 0
      while (true) {
        // Something else was opened
        if (player.video.value?.address != base + playing + WITH || silent > FORGOTTEN) break
        val asked = SystemClock.elapsedRealtime()
        val lead = withContext(Dispatchers.IO) { runCatching { Kept.JSON.decodeFromString(Lead.serializer(), Web.text("$base$NOW?me=$me").second) }.getOrNull() }
        // The answer was on its way for half of that
        val late = (SystemClock.elapsedRealtime() - asked) / 2
        if (lead == null) {
          if (++silent == 4) {
            player.setPaused(true)
            player.nudge(null)
            _state.value = State.Follows(lost = true)
          }
        } else {
          if (silent >= 4) _state.value = State.Follows(lost = false)
          silent = 0
          val path = lead.path
          if (path != null && path != playing) {
            playing = path
            player.play(Link(base + path + WITH).video(), fromStart = true)
          } else if (path == null) {
            player.setPaused(true)
          } else if (player.loaded.value) {
            keepUp(if (lead.paused) lead else lead.copy(atMs = lead.atMs + (late * lead.speed).toLong()))
          }
        }
        delay(1_000)
      }
      _state.value = null
      player.nudge(null)
    }
  }

  private fun keepUp(lead: Lead) {
    // Until it has caught its breath, every jump would only make it later
    if (player.waiting.value) return
    val how = Follow.of(lead, now(), player.durationMs.value)
    how.seekToMs?.let(player::seekTo)
    if (player.paused.value != how.paused) player.setPaused(how.paused)
    player.nudge(how.speed)
  }

  fun end() {
    val followed = _state.value is State.Follows
    job?.cancel()
    job = null
    doorway?.let { old -> scope.launch(Dispatchers.IO) { old.shut() } }
    doorway = null
    _state.value = null
    if (followed) player.nudge(null)
  }

  companion object {
    private const val NOW = "/now"
    private const val WITH = "?with"

    /** So many seconds without anybody at the other end. */
    private const val FORGOTTEN = 600

    fun mayShare(video: Video) = !video.hidden && (video.far || !video.streamed)

    private fun pathOf(video: Video) = "/" + Uri.encode(video.name).replace("'", "%27")
  }
}
