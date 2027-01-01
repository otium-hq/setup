package run.otium.setup

import android.Manifest
import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.concurrent.thread

private const val TAG = "SignIn"
private const val CONNECT_TIMEOUT_MS = 10_000L

/** Signs the owner in to their apps through the apps' own login screens. Needs WRITE_SECURE_SETTINGS. */
object SignIn {
    var running by mutableStateOf(false)
        private set

    /** The package being signed in right now. */
    var current by mutableStateOf<String?>(null)
        private set

    /** Whether each app got in that the owner had signed in since setup started. */
    var results by mutableStateOf(emptyMap<LoginApp, Boolean>())
        private set

    /** Whether the owner went off to something else, like a call, before setup was done. */
    @Volatile
    var left = false
        private set

    /** The apps among `logins` setup can sign in now and hasn't yet. */
    fun possible(context: Context, logins: List<Login>): Map<LoginApp, SignInScript> = if (context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) {
        emptyMap()
    } else {
        val signedIn = Logins.signedIn(context)
        logins.filter { it.app !in signedIn }.mapNotNull { login -> signInScript(context, login)?.let { login.app to it } }.toMap()
    }

    /** Runs `scripts` in the background, then brings setup back and signs Mercury in. Call from the main thread. */
    fun start(context: Context, scripts: Map<LoginApp, SignInScript>, letGo: Boolean = false) {
        if (running) return
        running = true
        thread(name = "sign-in") { run(context, scripts, letGo).also { MercuryApp.start(context) } }
    }

    /** Signs in to the apps of `scripts`, then brings setup back. `letGo` gives up what DAVx5 hasn't sent, and empties the [SecondTry.MUTE] ones. Blocking. */
    fun run(context: Context, scripts: Map<LoginApp, SignInScript>, letGo: Boolean = false) {
        if (scripts.isEmpty()) return
        SecondTry.homeAway = false
        SecondTry.ownKey = false
        withService(context) { service ->
            scripts.filter { (app, _) -> app != LoginApp.DAVX5 || DavAccount.madeWay(context, letGo) }.filter { (app, script) ->
                if (letGo && app in SecondTry.MUTE) Grants.startOver(context, script.packageName)
                val start = SystemClock.elapsedRealtime()
                fun getIn(): Boolean {
                    val first = service.attempt(SecondTry.due(context, app, script))
                    return (first || SecondTry.run(context, service, app, script)).also {
                        // Reason: tells afterwards on which phones an app locks up, and for how long the owner had to wait
                        Log.i(TAG, "${script.packageName}: signed in=$it, at the first try=$first, ${(SystemClock.elapsedRealtime() - start) / 1000} s")
                    }
                }
                Language.inEnglish(context, script.packageName) {
                    if (app == LoginApp.IMMICH) Photos.sendHome(context, ::getIn) { service.signIn(it) } else getIn()
                }.also { signedIn ->
                    // Reason: its row changes now, not when all are done
                    if (signedIn) Logins.addSignedIn(context, setOf(app))
                    if (app == LoginApp.BITWARDEN) Vault.finish(context) { ask, switch -> service.signIn(ask) && answered(ask.packageName, switch, service::getRootInActiveWindow, { service.performGlobalAction(GLOBAL_ACTION_BACK) }) }
                    if (signedIn || !(service.left || service.stopped)) results = results + (app to signedIn)
                }
            }.keys
        }
    }

    /** The apps the owner is signed in to. A page that asks this follows [results]. */
    fun done(context: Context): Set<LoginApp> = Logins.signedIn(context) + results.filterValues { it }.keys

    /** The owner says they signed in to `app` themself. A first boot that only waited for that ends now. Call from the main thread. */
    fun byHand(context: Context, app: LoginApp) {
        Logins.addSignedIn(context, setOf(app))
        results = results + (app to true)
        if (Logins.left(context).isEmpty()) Joining.signMeIn(context, emptyMap())
    }

    /** Starts again what the owner left. Call from the main thread, once they opened setup. */
    fun resume(context: Context) {
        if (!left) return
        back()
        Joining.signMeIn(context, possible(context, Logins.load(context)))
    }

    /** The owner is in setup again, maybe with a new code: what an earlier run got done says nothing about this one. */
    fun back() {
        left = false
        results = emptyMap()
    }

    /** Runs each of `scripts`, one after the other on the screen. Blocking. Returns the packages that are signed in. */
    fun run(context: Context, scripts: List<SignInScript>): List<String> = withService(context) { service -> scripts.filter { service.attempt(it) }.map { it.packageName } }.orEmpty()

    /** Opens an app behind the cover for `forMs`. Blocking. False if setup's helper didn't start. */
    fun open(context: Context, packageName: String, forMs: Long): Boolean {
        val app = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        return withService(context) { service -> if (service.attempt(SignInScript(packageName, app, emptyList()))) Thread.sleep(forMs) } != null
    }

    private fun SignInService.attempt(script: SignInScript): Boolean {
        current = script.packageName
        return signIn(script)
    }

    private fun <T> withService(context: Context, work: (SignInService) -> T): T? {
        running = true
        try {
            val service = connect(context) ?: connect(context) ?: return null
            return work(service).also {
                left = service.left
                // Reason: never in front of whatever the owner left for
                if (!left) service.comeBack()
            }
        } finally {
            Grants.hideErrorWindows(context, false)
            current = null
            running = false
            SignInService.connected?.finish()
        }
    }

    /** Null if the service didn't start. Worth a second call: Android may write back an older list of services right then, without this one. */
    private fun connect(context: Context): SignInService? {
        Accessibility.restart(context, "${context.packageName}/${SignInService::class.java.name}")
        val deadline = System.currentTimeMillis() + CONNECT_TIMEOUT_MS
        while (SignInService.connected == null && System.currentTimeMillis() < deadline) Thread.sleep(100)
        return SignInService.connected
    }
}
