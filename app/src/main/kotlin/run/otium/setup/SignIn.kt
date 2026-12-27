package run.otium.setup

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.concurrent.thread

private const val CONNECT_TIMEOUT_MS = 10_000L

/** Signs the owner in to their apps through the apps' own login screens. Needs WRITE_SECURE_SETTINGS. */
object SignIn {
    var running by mutableStateOf(false)
        private set

    /** Whether each app got in that the owner had signed in since setup started. */
    var results by mutableStateOf(emptyMap<LoginApp, Boolean>())
        private set

    /** The apps among `logins` setup can sign in now and hasn't yet. */
    fun possible(context: Context, logins: List<Login>): Map<LoginApp, SignInScript> = if (context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) {
        emptyMap()
    } else {
        val signedIn = Logins.signedIn(context)
        logins.filter { it.app !in signedIn }.mapNotNull { login -> signInScript(context, login)?.let { login.app to it } }.toMap()
    }

    /** Runs `scripts` in the background, then brings setup back. Call from the main thread. */
    fun start(context: Context, scripts: Map<LoginApp, SignInScript>) {
        if (running) return
        running = true
        thread(name = "sign-in") {
            val signedIn = run(context, scripts.values.toList())
            Logins.addSignedIn(context, scripts.filterValues { it.packageName in signedIn }.keys)
            results = results + scripts.mapValues { it.value.packageName in signedIn }
            context.startActivity(context.packageManager.getLaunchIntentForPackage(context.packageName))
        }
    }

    /** Runs each of `scripts`, one after the other on the screen. Blocking. Returns the packages that are signed in. */
    fun run(context: Context, scripts: List<SignInScript>): List<String> {
        running = true
        try {
            Accessibility.restart(context, "${context.packageName}/${SignInService::class.java.name}")
            val service = connect() ?: return emptyList()
            return scripts.filter(service::signIn).map { it.packageName }
        } finally {
            running = false
            SignInService.connected?.disableSelf()
        }
    }

    private fun connect(): SignInService? {
        val deadline = System.currentTimeMillis() + CONNECT_TIMEOUT_MS
        while (SignInService.connected == null && System.currentTimeMillis() < deadline) Thread.sleep(100)
        return SignInService.connected
    }
}
