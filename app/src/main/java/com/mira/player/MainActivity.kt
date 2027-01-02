package com.mira.player

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.mira.player.data.Library
import com.mira.player.data.Links
import com.mira.player.data.Video
import com.mira.player.ui.Allowed
import com.mira.player.ui.Film
import com.mira.player.ui.Glides
import com.mira.player.ui.Home
import com.mira.player.ui.KidsHome
import com.mira.player.ui.Locked
import com.mira.player.ui.MiraTheme
import com.mira.player.ui.Motion
import com.mira.player.ui.Notices
import com.mira.player.ui.appPage
import com.mira.player.ui.asFastAsTheScreen
import com.mira.player.ui.fluid
import com.mira.player.ui.lit
import com.mira.player.ui.rememberLight
import com.mira.player.ui.rememberPalette
import com.mira.player.ui.spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
  private var allowed by mutableStateOf(Allowed.NOT_ASKED)

  override fun onCreate(savedInstanceState: Bundle?) {
    enableEdgeToEdge()
    super.onCreate(savedInstanceState)
    // First opened by what installed it, and then by its sign, Android would put a second one on top of the video that plays
    if (!isTaskRoot && intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) return finish()
    // The black page with the sign on it goes softly, whatever colour the first page has
    if (Build.VERSION.SDK_INT >= 31) splashScreen.setOnExitAnimationListener { splash ->
      splash.iconView?.animate()?.scaleX(LARGER)?.scaleY(LARGER)?.setDuration(Motion.NORMAL.toLong())
      splash.animate().alpha(0f).setDuration(Motion.NORMAL.toLong()).withEndAction(splash::remove)
    }
    asFastAsTheScreen()
    check()
    if (savedInstanceState == null) wanted(intent)
    setContent {
      var askedAt by remember { mutableLongStateOf(0) }
      var couldAgain by remember { mutableStateOf(false) }
      val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        check()
        // Android asks twice at most. After that, only its settings help
        // It answers at once then, without showing a question. One that was only closed can be asked again
        val shown = SystemClock.elapsedRealtime() - askedAt > 700
        val again = shouldShowRequestPermissionRationale(Library.permissions.first())
        if (allowed != Allowed.YES) allowed = if (again || (shown && !couldAgain)) Allowed.NOT_ASKED else Allowed.REFUSED
      }
      val settings by App.app.settings.flow.collectAsStateWithLifecycle()
      val open by App.app.open.collectAsStateWithLifecycle()
      // Nothing of it among the recent apps either
      LaunchedEffect(settings.lock) { if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!settings.lock) }
      val pages = rememberSaveableStateHolder()
      val film by Film.shown.collectAsStateWithLifecycle()
      val palette = rememberPalette(film)
      // Dark signs at the edges on light, and light ones on dark, whatever the phone itself is set to
      val covered by Film.covered.collectAsStateWithLifecycle()
      // A film's picture under the clock is shaded there, so that white signs can be read on any of them
      val lit = !covered && !palette.dark
      LaunchedEffect(palette.dark, lit) {
        fun bar(light: Boolean) = if (light) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT) else SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bar(lit), bar(!palette.dark))
      }
      val light = rememberLight(film, palette.dark)
      Glides(palette) { shown -> MiraTheme(shown, light) {
        if (settings.kids.on) {
          Box(Modifier.fillMaxSize().fluid().lit()) { KidsHome() }
        } else if (remember(settings.lock, open) { App.app.locked() }) {
          Box(Modifier.fillMaxSize().lit()) { Locked("Mira", spacing(), null) { App.app.open.value = true } }
        } else {
          pages.SaveableStateProvider("home") { Home(allowed) {
            if (allowed == Allowed.REFUSED) runCatching { startActivity(appPage(packageName)) } else {
              askedAt = SystemClock.elapsedRealtime()
              couldAgain = shouldShowRequestPermissionRationale(Library.permissions.first())
              ask.launch(Library.permissions)
            }
          } }
        }
      } }
    }
    // Once the first screen stands, so that the first video opens without a wait
    lifecycleScope.launch(Dispatchers.Default) {
      delay(1_500)
      App.app.player
      delay(2_000)
      App.app.updating.lookBySelf()
      // Goes on with encrypting, if the app was closed in the middle of it
      App.app.vault.refresh()
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    wanted(intent)
  }

  /** A link to download, from another app or from the player. */
  private fun wanted(intent: Intent) {
    if (intent.getBooleanExtra(TV, false)) App.app.tv.wanted.value = true
    if (intent.getBooleanExtra(LINKS, false)) App.app.wanted.value = ""
    if (intent.getBooleanExtra(SEARCH, false)) App.app.searching.value = true
    if (intent.action != Intent.ACTION_SEND) return
    val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
    // Several links at once are all taken
    if (Links.many(text).isNotEmpty()) App.app.wanted.value = text else Notices.wrong(tr("There is no link in what you shared"))
  }

  override fun onStart() {
    super.onStart()
    check()
  }

  private fun check() {
    if (Library.mayRead(this)) allowed = Allowed.YES else if (allowed == Allowed.YES) allowed = Allowed.NOT_ASKED
    App.app.library.refresh()
    App.app.library.lookOnce()
  }

  companion object {
    /** Opens the page with the links and downloads. */
    const val LINKS = "links"

    /** Opens the search. */
    const val SEARCH = "search"
    private const val TV = "tv"

    /** So much the sign on the first black page grows while it goes. */
    private const val LARGER = 1.12f

    /** Opens the remote control, or looks for a TV for this [video]. */
    fun tv(context: Context, video: Video? = null): Intent {
      if (video != null) App.app.tv.ask(video)
      return Intent(context, MainActivity::class.java).putExtra(TV, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }

    /** Shows what of the video at this address can be downloaded. */
    fun load(context: Context, address: String): Intent =
      Intent(context, MainActivity::class.java).setAction(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, address).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
  }
}
