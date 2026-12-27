package com.mira.player.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed

/** Fingerprint, face, or the way the phone itself is unlocked. Null if the phone has no lock at all. */
@Composable
private fun rememberUnlock(title: String, onOk: () -> Unit): (() -> Unit)? {
  val context = LocalContext.current
  val keyguard = context.getSystemService(KeyguardManager::class.java)
  val old = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (it.resultCode == Activity.RESULT_OK) onOk() }
  if (!keyguard.isDeviceSecure) return null
  return {
    if (Build.VERSION.SDK_INT >= 30) {
      prompt(context, title, onOk)
    } else {
      @Suppress("DEPRECATION")
      keyguard.createConfirmDeviceCredentialIntent(title, null)?.let(old::launch)
    }
  }
}

@RequiresApi(30)
private fun prompt(context: Context, title: String, onOk: () -> Unit) {
  BiometricPrompt.Builder(context)
    .setTitle(title)
    .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
    .build()
    .authenticate(
      CancellationSignal(), context.mainExecutor,
      object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOk()
      },
    )
}

/** Stands where the private videos are, or the whole app, until one shows who one is. */
@Composable
fun Locked(title: String, padding: PaddingValues, onBack: (() -> Unit)?, onOk: () -> Unit) {
  val context = LocalContext.current
  val unlock = rememberUnlock(title, onOk)
  val life = LocalLifecycleOwner.current.lifecycle
  LaunchedEffect(Unit) {
    // Android answers nobody who asks from behind another app
    life.withResumed { }
    unlock?.invoke()
  }
  Column(Modifier.fillMaxSize().padding(padding)) {
    if (onBack != null) PageTitle(title, onBack)
    Column(
      Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
      Icon(Icons.Rounded.Lock, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
      if (unlock != null) {
        Button(unlock, Modifier.height(50.dp)) { Text("Unlock") }
      } else {
        Text(
          "Your phone needs a screen lock first, such as a PIN or a fingerprint.",
          Modifier.widthIn(max = 340.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        Button({ runCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) } }) { Text("Set one") }
      }
    }
  }
}
