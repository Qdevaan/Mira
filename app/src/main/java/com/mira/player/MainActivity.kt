package com.mira.player

import android.content.Intent
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import com.mira.player.ui.Home
import com.mira.player.ui.KidsHome
import com.mira.player.ui.Locked
import com.mira.player.ui.Film
import com.mira.player.ui.Glides
import com.mira.player.ui.MiraTheme
import com.mira.player.ui.appPage
import com.mira.player.ui.colours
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
      val bright by produceState(false, film) {
        film?.let { Film.tonesOf(this@MainActivity, it) }
        value = Film.lightAbove(film)
      }
      // While a film's picture lies under the clock, that picture decides
      val lit = if (covered) bright else !palette.dark
      LaunchedEffect(palette.dark, lit) {
        fun bar(light: Boolean) = if (light) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT) else SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bar(lit), bar(!palette.dark))
      }
      Glides(palette) { shown -> MiraTheme(shown) {
        if (settings.kids.on) {
          Box(Modifier.fillMaxSize().background(colours.background)) { KidsHome() }
        } else if (remember(settings.lock, open) { App.app.locked() }) {
          Box(Modifier.fillMaxSize().background(colours.background)) { Locked("Mira", spacing(), null) { App.app.open.value = true } }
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
    if (intent.action != Intent.ACTION_SEND) return
    val link = intent.getStringExtra(Intent.EXTRA_TEXT)?.let(Links::find)
    if (link != null) App.app.wanted.value = link else Toast.makeText(this, tr("There is no link in what you shared"), Toast.LENGTH_LONG).show()
  }

  override fun onStart() {
    super.onStart()
    check()
  }

  private fun check() {
    if (Library.mayRead(this)) allowed = Allowed.YES else if (allowed == Allowed.YES) allowed = Allowed.NOT_ASKED
    App.app.library.refresh()
  }

  companion object {
    /** Opens the page with the links and downloads. */
    const val LINKS = "links"
    private const val TV = "tv"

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
