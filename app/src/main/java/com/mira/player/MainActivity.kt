package com.mira.player

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.mira.player.data.Library
import com.mira.player.ui.Home
import com.mira.player.ui.MiraTheme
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
      MiraTheme { Home(allowed) { ask.launch(Library.permissions) } }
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
