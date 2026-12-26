package com.mira.player

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.mira.player.data.Intro
import com.mira.player.data.Kept
import com.mira.player.data.Library
import com.mira.player.data.Seen
import com.mira.player.data.Settings
import com.mira.player.data.Vault
import com.mira.player.player.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

class App : Application() {
  override fun onCreate() {
    super.onCreate()
    app = this
    registerActivityLifecycleCallbacks(Leaving { unlocked.value = false })
  }

  private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  val settings by lazy { Kept(filesDir.resolve("settings.json"), Settings.serializer(), Settings(), background) }
  val seen by lazy {
    Kept(filesDir.resolve("seen.json"), MapSerializer(String.serializer(), Seen.serializer()), emptyMap(), background)
  }
  val library by lazy { Library(this, background) }

  /** For each show, by [com.mira.player.data.Show.keyOf]. */
  val intros by lazy {
    Kept(filesDir.resolve("intros.json"), MapSerializer(String.serializer(), Intro.serializer()), emptyMap(), background)
  }
  val vault by lazy { Vault(this, library, background) }

  /** Whether the private videos may be seen. Only until one leaves the app. */
  val unlocked = MutableStateFlow(false)

  /** Starting the engine takes a moment, so it is made when it is first needed and then kept. */
  val player by lazy { Player(this) }

  companion object {
    lateinit var app: App
      private set
  }
}

/** Tells when none of the app's screens can be seen any more. */
private class Leaving(private val left: () -> Unit) : Application.ActivityLifecycleCallbacks {
  private var seen = 0

  override fun onActivityStarted(activity: Activity) {
    seen++
  }

  override fun onActivityStopped(activity: Activity) {
    seen--
    // Turning the phone makes the screen anew. That isn't leaving
    if (seen == 0 && !activity.isChangingConfigurations) left()
  }

  override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
  override fun onActivityResumed(activity: Activity) = Unit
  override fun onActivityPaused(activity: Activity) = Unit
  override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
  override fun onActivityDestroyed(activity: Activity) = Unit
}
