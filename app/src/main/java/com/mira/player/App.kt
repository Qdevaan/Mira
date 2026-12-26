package com.mira.player

import android.app.Application
import com.mira.player.data.Kept
import com.mira.player.data.Library
import com.mira.player.data.Seen
import com.mira.player.data.Settings
import com.mira.player.player.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

class App : Application() {
  override fun onCreate() {
    super.onCreate()
    app = this
  }

  private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  val settings by lazy { Kept(filesDir.resolve("settings.json"), Settings.serializer(), Settings(), background) }
  val seen by lazy {
    Kept(filesDir.resolve("seen.json"), MapSerializer(String.serializer(), Seen.serializer()), emptyMap(), background)
  }
  val library by lazy { Library(this, background) }

  /** Starting the engine takes a moment, so it is made when it is first needed and then kept. */
  val player by lazy { Player(this) }

  companion object {
    lateinit var app: App
      private set
  }
}
