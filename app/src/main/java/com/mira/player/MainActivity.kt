package com.mira.player

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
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
import com.mira.player.ui.Home
import com.mira.player.ui.Locked
import com.mira.player.ui.MiraTheme
import com.mira.player.ui.spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
  private var allowed by mutableStateOf(false)

  override fun onCreate(savedInstanceState: Bundle?) {
    enableEdgeToEdge()
    super.onCreate(savedInstanceState)
    allowed = Library.mayRead(this)
    setContent {
      val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { check() }
      val settings by App.app.settings.flow.collectAsState()
      val open by App.app.open.collectAsState()
      // Nothing of it among the recent apps either
      LaunchedEffect(settings.lock) { if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!settings.lock) }
      val pages = rememberSaveableStateHolder()
      MiraTheme {
        if (remember(settings.lock, open) { App.app.locked() }) {
          Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { Locked("Mira", spacing(), null) { App.app.open.value = true } }
        } else {
          pages.SaveableStateProvider("home") { Home(allowed) { ask.launch(Library.permissions) } }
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
    allowed = Library.mayRead(this)
    App.app.library.refresh()
  }
}
