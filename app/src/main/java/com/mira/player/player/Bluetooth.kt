package com.mira.player.player

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

private val THROUGH_THE_AIR = setOf(
  AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
  // Known by their numbers, because the names are newer than some phones
  26, 27, 30,
)

/** Whether headphones or a speaker are connected by Bluetooth. */
fun Context.bluetooth(): Flow<Boolean> = callbackFlow {
  val sound = getSystemService(AudioManager::class.java)
  fun look() {
    trySend(sound.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in THROUGH_THE_AIR })
  }
  val changed = object : AudioDeviceCallback() {
    override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = look()
    override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = look()
  }
  look()
  sound.registerAudioDeviceCallback(changed, Handler(Looper.getMainLooper()))
  awaitClose { sound.unregisterAudioDeviceCallback(changed) }
}
