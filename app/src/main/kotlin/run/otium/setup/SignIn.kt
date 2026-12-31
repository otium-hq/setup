package run.otium.setup

import android.Manifest
import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException
import java.net.HttpURLConnection
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

private const val CONNECT_TIMEOUT_MS = 10_000L
private const val LOOK_MS = 4_000L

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

    /** Whether the home didn't answer when setup last tried. */
    var homeAway by mutableStateOf(false)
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

    /** Signs in to the apps of `scripts`, then brings setup back. `letGo` gives up what DAVx5 hasn't sent. Blocking. */
    fun run(context: Context, scripts: Map<LoginApp, SignInScript>, letGo: Boolean = false) {
        homeAway = false
        withService(context) { service ->
            scripts.filter { (app, _) -> app != LoginApp.DAVX5 || DavAccount.madeWay(context, letGo) }.filter { (app, script) ->
                Language.inEnglish(context, script.packageName) { service.attempt(due(context, app, script)) || secondTry(context, service, app, script) }.also { signedIn ->
                    // Reason: its row changes now, not when all are done
                    if (signedIn) Logins.addSignedIn(context, setOf(app))
                    if (signedIn && app == LoginApp.BITWARDEN) Vault.finish(context) { ask, switch -> service.signIn(ask) && answered(ask.packageName, switch, service::getRootInActiveWindow, { service.performGlobalAction(GLOBAL_ACTION_BACK) }) }
                    if (signedIn || !(service.left || service.stopped)) results = results + (app to signedIn)
                }
            }.keys
        }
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

    /** What's still to do for `app`: only the rest, if an earlier try with this login got as far as DAVx5's account. */
    private fun due(context: Context, app: LoginApp, script: SignInScript): SignInScript {
        if (halfway(context, app)) return finishDav(script)
        // Reason: an account that's there now is from an older login, and must never pass for this one
        if (app != LoginApp.DAVX5 || !DavAccount.exists(context)) Logins.addStarted(context, app)
        return script
    }

    private fun halfway(context: Context, app: LoginApp) = app == LoginApp.DAVX5 && Logins.started(context, app) && DavAccount.exists(context)

    /** Not after the owner stopped setup or went elsewhere: then the app isn't stuck. */
    private fun secondTry(context: Context, service: SignInService, app: LoginApp, script: SignInScript): Boolean = when {
        service.left || service.stopped -> false

        app == LoginApp.ELEMENT -> finishElement(context, service, script)

        halfway(context, app) -> {
            Grants.endProcess(context, script.packageName)
            service.signIn(finishDav(script))
        }

        // Reason: its form never shows while it's signed in, maybe with a token a new code made useless, or it's in another language. Emptying it loses nothing: what it shows is all on the home
        app == LoginApp.PAPERLESS || app == LoginApp.BITWARDEN -> {
            startOver(context, script.packageName)
            service.signIn(script)
        }

        else -> false
    }

    /**
     * For an Element X that didn't get through its login form. True if it's signed in after all: sometimes it locks up once the home has let it in, and only a new process goes on.
     * After a new code it shows a page without a form, and only emptying it helps; the chats are all on the home. Emptied for no other reason, or the owner would lose drafts.
     */
    private fun finishElement(context: Context, service: SignInService, script: SignInScript): Boolean {
        // Reason: CLEAR_TASK, or a page it got stuck on just comes back
        val open = context.packageManager.getLaunchIntentForPackage(script.packageName)?.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK) ?: return false
        // Reason: without its home it shows the chats it has, and nobody could tell whether it's still signed in
        if (!homeAnswers(context)) return false.also { homeAway = true }
        fun goesThrough(vararg steps: Step) = service.signIn(SignInScript(script.packageName, open, steps.toList()), LOOK_MS)
        fun unlock(): Boolean {
            Grants.endProcess(context, script.packageName)
            // Reason: it locked up before it saved the sign-in, and is back at its welcome page
            if (goesThrough(Step.See("Sign in manually"))) return service.signIn(script)
            return service.signIn(SignInScript(script.packageName, open, listOf(Step.Tap("Not now"), Step.See("Chats"))))
        }
        if (goesThrough(Step.See("Chats")) || goesThrough(Step.Tap("Not now"), Step.See("Chats"))) return true
        if (!goesThrough(Step.See("Device removed"))) return unlock()
        startOver(context, script.packageName)
        // Reason: it can lock up in this sign-in too
        return service.signIn(script) || (!service.left && !service.stopped && unlock())
    }

    /** Asks without a sign-in: the home takes only a few in a row. */
    private fun homeAnswers(context: Context): Boolean {
        val home = Logins.load(context).firstOrNull { it.app == LoginApp.ELEMENT } ?: return false
        return try {
            Phone.ask("${home.url}/_matrix/client/versions").status == HttpURLConnection.HTTP_OK
        } catch (_: IOException) {
            false
        }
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

    /** Empties an app, as if just installed. Device owner only. */
    fun startOver(context: Context, packageName: String) {
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        if (!dpm.isDeviceOwnerApp(context.packageName)) return
        val done = CountDownLatch(1)
        dpm.clearApplicationUserData(ComponentName(context, AdminReceiver::class.java), packageName, Runnable::run) { _, _ -> done.countDown() }
        done.await(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        // Reason: Android takes an emptied app's permissions and language away too
        Grants.grant(context, listOf(packageName))
        Language.toEnglish(context, packageName)
    }

    /** Null if the service didn't start. Worth a second call: Android may write back an older list of services right then, without this one. */
    private fun connect(context: Context): SignInService? {
        Accessibility.restart(context, "${context.packageName}/${SignInService::class.java.name}")
        val deadline = System.currentTimeMillis() + CONNECT_TIMEOUT_MS
        while (SignInService.connected == null && System.currentTimeMillis() < deadline) Thread.sleep(100)
        return SignInService.connected
    }
}
