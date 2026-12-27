package com.mira.player

import android.graphics.Color
import android.os.Build
import android.os.Bundle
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.mira.player.data.Library
import com.mira.player.ui.Allowed
import com.mira.player.ui.Home
import com.mira.player.ui.Locked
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
    setContent {
      val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        check()
        // Android asks twice at most. After that, only its settings help
        if (allowed != Allowed.YES && !shouldShowRequestPermissionRationale(Library.permissions.first())) allowed = Allowed.REFUSED
      }
      val settings by App.app.settings.flow.collectAsState()
      val open by App.app.open.collectAsState()
      // Nothing of it among the recent apps either
      LaunchedEffect(settings.lock) { if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!settings.lock) }
      val pages = rememberSaveableStateHolder()
      val palette = rememberPalette()
      // Dark signs at the edges on light, and light ones on dark, whatever the phone itself is set to
      LaunchedEffect(palette.dark) {
        val bars = if (palette.dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
      }
      MiraTheme(palette) {
        if (remember(settings.lock, open) { App.app.locked() }) {
          Box(Modifier.fillMaxSize().background(colours.background)) { Locked("Mira", spacing(), null) { App.app.open.value = true } }
        } else {
          pages.SaveableStateProvider("home") { Home(allowed) {
            if (allowed == Allowed.REFUSED) runCatching { startActivity(appPage(packageName)) } else ask.launch(Library.permissions)
          } }
        }
      }
    }
    // Once the first screen stands, so that the first video opens without a wait
    lifecycleScope.launch(Dispatchers.Default) {
      delay(1_500)
      App.app.player
    }
  }

  override fun onStart() {
    super.onStart()
    check()
  }

  private fun check() {
    if (Library.mayRead(this)) allowed = Allowed.YES else if (allowed == Allowed.YES) allowed = Allowed.NOT_ASKED
    App.app.library.refresh()
  }
}
