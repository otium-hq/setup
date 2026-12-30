package run.otium.setup

import android.app.Activity
import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleStartEffect

/** The home's login, to type on a laptop, and each app's below it: `rows`. Shown after a fingerprint or the PIN, until the owner leaves setup. */
@Composable
fun LockedLogins(logins: List<Login>, rows: @Composable () -> Unit) {
    val activity = LocalActivity.current ?: return
    var open by remember { mutableStateOf(false) }
    if (!activity.getSystemService(KeyguardManager::class.java).isDeviceSecure) return Text(stringResource(R.string.login_needs_pin))
    if (!open) {
        TextButton({ unlock(activity) { open = true } }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.show_login)) }
        return
    }
    LifecycleStartEffect(Unit) { onStopOrDispose { open = false } }
    // Reason: or the password stays readable in the list of recent apps
    DisposableEffect(Unit) {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    // Reason: from all logins: `logins` leaves out apps that aren't installed
    homeLogin(Logins.load(activity))?.let { login ->
        Text(stringResource(R.string.home_login), style = MaterialTheme.typography.titleMedium)
        Text("${stringResource(R.string.user_name)}: ${login.user}")
        // Reason: an invisible break after each hyphen, or a word gets cut in two. Not selectable, or the breaks would be copied; the rows below copy it clean
        Text(login.secret.replace("-", "-\u200B"), style = MaterialTheme.typography.titleLarge)
    }
    rows()
}

/** Android's own prompt. `then` runs only if it's the owner. */
private fun unlock(activity: Activity, then: () -> Unit) {
    BiometricPrompt.Builder(activity)
        .setTitle(activity.getString(R.string.show_login))
        .setAllowedAuthenticators(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL)
        .build()
        .authenticate(
            CancellationSignal(),
            activity.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = then()
            },
        )
}
