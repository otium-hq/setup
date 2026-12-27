package run.otium.setup

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

private const val TAG = "MercuryApp"
private const val RETRY_MS = 20_000L

/** The Mercury app on this phone: gets its sign-in through its managed configuration. Device owner only. */
object MercuryApp {
    const val PACKAGE = "run.otium.mercury"

    // Mercury's managed-config keys
    private const val URL = "matrix_url"
    private const val USER = "matrix_user"
    private const val TOKEN = "matrix_token"

    private const val PREFS = "mercury"
    private const val DEVICE = "device"

    enum class State { TRYING, SIGNED_IN, REFUSED }

    /** Null while it isn't Mercury's turn. */
    var state by mutableStateOf<State?>(null)
        private set

    private val working = AtomicBoolean()

    /** Signs Mercury in, in the background, if that's due, and keeps trying. Safe to call every time setup comes to the front. */
    fun start(context: Context) {
        if (!working.compareAndSet(false, true)) return
        thread(name = "mercury") {
            try {
                while (!tried(context)) Thread.sleep(RETRY_MS)
            } finally {
                working.set(false)
            }
        }
    }

    /** False if the home gave no answer, or wants us to come back later: it takes only a few sign-ins in a row. */
    private fun tried(context: Context): Boolean = try {
        state = when (signIn(context)) {
            true -> State.SIGNED_IN
            false -> State.REFUSED
            null -> null
        }
        true
    } catch (later: IOException) {
        Log.i(TAG, "can't sign Mercury in now: ${later.message}")
        state = State.TRYING
        false
    }

    /** Blocking. Null if it isn't Mercury's turn: he isn't installed, or Element isn't signed in. False if the home refuses the password. */
    fun signIn(context: Context): Boolean? {
        Phone.installedVersion(context, PACKAGE) ?: return null
        // Reason: Mercury greets the owner as soon as any device is signed in, and that has to be Element
        if (LoginApp.ELEMENT !in Logins.signedIn(context)) return null
        val owner = Logins.load(context).firstOrNull { it.app == LoginApp.ELEMENT } ?: return null
        Grants.grant(context, listOf(PACKAGE))
        val current = load(context)
        val login = Mercury(device(context), Phone::ask).signIn(owner, current) ?: return false
        if (login != current) save(context, login)
        return true
    }

    private fun load(context: Context): MercuryLogin? {
        val config = dpm(context).getApplicationRestrictions(admin(context), PACKAGE)
        return MercuryLogin(config.getString(URL) ?: return null, config.getString(USER) ?: return null, config.getString(TOKEN) ?: return null)
    }

    private fun save(context: Context, login: MercuryLogin) {
        val config = Bundle().apply {
            putString(URL, login.url)
            putString(USER, login.user)
            putString(TOKEN, login.token)
        }
        dpm(context).setApplicationRestrictions(admin(context), PACKAGE, config)
    }

    /** This phone's name for Mercury's Matrix device, made on first use. */
    private fun device(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(DEVICE, null)?.let { return it }
        val device = "MERCURY-${UUID.randomUUID()}"
        check(prefs.edit().putString(DEVICE, device).commit()) { "couldn't save Mercury's device" }
        return device
    }

    private fun dpm(context: Context) = context.getSystemService(DevicePolicyManager::class.java)

    private fun admin(context: Context) = ComponentName(context, AdminReceiver::class.java)
}
