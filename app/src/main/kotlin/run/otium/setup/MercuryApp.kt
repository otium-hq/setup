package run.otium.setup

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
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
private const val HELLO_POLL_MS = 3_000L

// Reason: together five minutes, for a slow home; after that, the next time setup opens
private const val SETTLE_MS = 5_000L
private const val SETTLE_TRIES = 60

/** The Mercury app on this phone: gets the account and the home password through its managed configuration, and signs in by itself. Device owner only. */
object MercuryApp {
    const val PACKAGE = "run.otium.mercury"

    // Mercury's managed-config keys
    private const val URL = "matrix_url"
    private const val USER = "matrix_user"
    private const val PASSWORD = "matrix_password"
    private const val TOKEN = "matrix_token"

    private const val PREFS = "mercury"
    private const val BEFORE = "before"
    private const val DEVICE = "device"

    enum class State { TRYING, SIGNED_IN, REFUSED }

    /** Null while it isn't Mercury's turn. */
    var state by mutableStateOf<State?>(null)
        private set

    /** The owner's chat with Mercury, once Mercury is signed in. */
    var chat by mutableStateOf<String?>(null)
        private set

    private val working = AtomicBoolean()

    /** Signs Mercury in, in the background, if that's due, and keeps trying. Safe to call every time setup comes to the front. */
    fun start(context: Context) {
        if (!working.compareAndSet(false, true)) return
        thread(name = "mercury") {
            try {
                while (!tried(context)) Thread.sleep(RETRY_MS)
                if (state == State.SIGNED_IN) settle(context)
            } finally {
                working.set(false)
            }
        }
    }

    /** Whether Mercury can say hello: that takes Element, ntfy and the home. */
    fun canGreet(context: Context, owner: OwnerConfig) = listOf(Push.NTFY, LoginApp.ELEMENT.packageName).all { Phone.installed(context, it) } && Phone.answers(owner.signUp)

    /** Waits up to `timeoutMs` for Mercury's first words. Blocking. False if they aren't there by then. */
    fun waitForHello(context: Context, timeoutMs: Long): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            try {
                val login = load(context)
                val chat = chat
                if (login != null && chat != null && Mercury(device(context), Phone::ask).hasWritten(login, chat)) return true
            } catch (later: IOException) {
                Log.i(TAG, "can't look for the hello now: ${later.message}")
            }
            Thread.sleep(HELLO_POLL_MS)
        }
        return false
    }

    /** Shows the owner's chat with Mercury in Element: that ends the first boot, even if he took too long to say hello. */
    fun openChat(context: Context) {
        OwnerConfig.load(context)?.let { OwnerConfig.save(context, it.copy(greeted = true)) }
        val uri = Uri.parse("element://room/${chat ?: return}")
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(LoginApp.ELEMENT.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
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

    /** Takes the password back as soon as Mercury's app is in, or gives up for now. Blocking, for minutes. */
    fun settle(context: Context) {
        for (left in SETTLE_TRIES - 1 downTo 0) {
            if (isIn(context, patient = left > 0)) return
            if (left > 0) Thread.sleep(SETTLE_MS)
        }
    }

    private fun isIn(context: Context, patient: Boolean): Boolean = try {
        takeBack(context, patient)
    } catch (later: IOException) {
        Log.i(TAG, "can't look for Mercury's app now: ${later.message}")
        false
    }

    /** Blocking. Null if it isn't Mercury's turn: he isn't installed, or Element isn't signed in. False if the home refuses the password. */
    fun signIn(context: Context): Boolean? {
        Phone.installedVersion(context, PACKAGE) ?: return null
        // Reason: Mercury greets the owner as soon as any device is signed in, and that has to be Element
        if (LoginApp.ELEMENT !in Logins.signedIn(context)) return null
        val owner = Logins.load(context).firstOrNull { it.app == LoginApp.ELEMENT } ?: return null
        val current = load(context)
        if (current == null) Grants.grant(context, listOf(PACKAGE))
        val mercury = Mercury(device(context), Phone::ask)
        val login = mercury.signIn(owner, current) ?: return false
        val before = prefs(context).getStringSet(BEFORE, null)
        if (login != current || before == null) {
            val apps = mercury.apps(login).keys
            // Reason: with only setup signed out, Mercury's app is still in. It would never use the password, and [takeBack] would wait for it forever
            val stillIn = before != null && login == current?.copy(token = login.token) && (apps - before).isNotEmpty()
            if (stillIn) configure(context) { putString(TOKEN, login.token) } else handOver(context, login, owner.secret, apps)
        }
        chat = mercury.chat(login)
        return true
    }

    /** Hands Mercury what he's still missing, on a phone nobody opens setup on, as after an update. True if [settle] is next. Blocking. */
    fun look(context: Context): Boolean = tried(context) && state == State.SIGNED_IN

    /** Takes the home password back from Mercury's app once it's in. False while it isn't. Not `patient`: also if the password couldn't open the chats, as with a key the owner made themself. Blocking. */
    fun takeBack(context: Context, patient: Boolean = true): Boolean {
        if (!config(context).containsKey(PASSWORD)) return true
        val login = load(context) ?: return true
        val before = prefs(context).getStringSet(BEFORE, null).orEmpty()
        val confirmed = (Mercury(device(context), Phone::ask).apps(login) - before).values
        if (confirmed.none { it || !patient }) return false
        configure(context) { remove(PASSWORD) }
        return true
    }

    private fun load(context: Context): MercuryLogin? {
        val config = config(context)
        return MercuryLogin(config.getString(URL) ?: return null, config.getString(USER) ?: return null, config.getString(TOKEN) ?: return null)
    }

    /** Gives Mercury's app what it needs to sign in by itself. `before` are the devices it had: the next one is this phone's. */
    private fun handOver(context: Context, login: MercuryLogin, password: String, before: Set<String>) {
        configure(context) {
            putString(URL, login.url)
            putString(USER, login.user)
            // Reason: setup's own; a Mercury from before he signed in by himself still talks with it
            putString(TOKEN, login.token)
            putString(PASSWORD, password)
        }
        // Reason: last, as a handover that was cut short has to happen again
        check(prefs(context).edit().putStringSet(BEFORE, before).commit()) { "couldn't save Mercury's devices" }
    }

    private fun config(context: Context): Bundle = dpm(context).getApplicationRestrictions(admin(context), PACKAGE)

    // Reason: the thread that takes the password back isn't the one that hands things over
    @Synchronized
    private fun configure(context: Context, change: Bundle.() -> Unit) = dpm(context).setApplicationRestrictions(admin(context), PACKAGE, Bundle(config(context)).apply(change))

    /** Setup's own Matrix device on this phone, made on first use. */
    private fun device(context: Context): String {
        val prefs = prefs(context)
        prefs.getString(DEVICE, null)?.let { return it }
        val device = "SETUP-${UUID.randomUUID()}"
        check(prefs.edit().putString(DEVICE, device).commit()) { "couldn't save setup's device" }
        return device
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun dpm(context: Context) = context.getSystemService(DevicePolicyManager::class.java)

    private fun admin(context: Context) = ComponentName(context, AdminReceiver::class.java)
}
