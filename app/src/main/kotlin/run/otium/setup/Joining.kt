package run.otium.setup

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

/** How long the owner waits for Mercury's hello at the end: his first words take the home a minute or two. */
private const val HELLO_WAIT_MS = 180_000L

/** The home said no to `code`, for `reason`. */
data class Refusal(val code: String, val reason: Note)

/** Joins the home and installs the apps. One run per process, and what it has brought so far, shown by whichever screen is open. */
object Joining {
    var running by mutableStateOf(false)
        private set
    val outcomes = mutableStateListOf<Note>()
    var apps by mutableStateOf(emptyList<Outcome>())
        private set
    var logins by mutableStateOf(emptyList<Login>())

    /** The home's last no to this phone. Setup then looks for a home again. */
    var refusal by mutableStateOf<Refusal?>(null)
        private set

    /** Whether the owner still has to pick a PIN, or skip it. The home already lets the phone in meanwhile. */
    var lockDue by mutableStateOf(false)
        private set
    private var lockSettled = CountDownLatch(0)

    /** Whether the owner does this alone, on the phone: setup then signs them in by itself and ends in Mercury's chat. */
    var guided by mutableStateOf(false)
        private set

    /** Starts a run; without an `owner` it only installs the apps. Call from the main thread, with the application's context. */
    fun start(context: Context, owner: OwnerConfig?, guided: Boolean, askForLock: Boolean = false) {
        // Reason: a run outlives the screen, so closing and reopening setup must not start a second one beside it
        if (running) return
        running = true
        refusal = null
        this.guided = guided
        lockDue = askForLock
        lockSettled = CountDownLatch(if (askForLock) 1 else 0)
        outcomes.clear()
        apps = emptyList()
        thread(name = "provision") {
            try {
                provision(context, owner)
            } finally {
                lockDue = false
                running = false
            }
        }
    }

    /** The owner has a PIN now, or doesn't want one. */
    fun settleLock() {
        lockDue = false
        lockSettled.countDown()
    }

    private fun provision(context: Context, owner: OwnerConfig?) {
        if (owner == null) {
            installApps(context)
        } else if (!joinHome(context, owner)) {
            OwnerConfig.clear(context)
            return
        }
        outcomes += Note(Accessibility.enableOpenClaw(context))
        owner?.pairingToken?.let { handOffPairing(context, it) }
        if (guided) signIn(context) else outcomes += Note(R.string.done)
    }

    /** Signs the owner in to their apps. If nothing is left to do, ends where Mercury says hello. */
    private fun signIn(context: Context) {
        outcomes += Note(R.string.signing_in)
        // Reason: setup comes back from ntfy by itself, and would cover the first app
        Thread.sleep(NTFY_OPEN_MS + 1_000)
        SignIn.run(context, SignIn.possible(context, Logins.load(context)))
        if (SignIn.left || Logins.load(context).any { it.app !in Logins.signedIn(context) }) return
        MercuryApp.start(context)
        outcomes += Note(R.string.waiting_for_mercury)
        if (allInstalled() && Push.configured(context) && MercuryApp.waitForHello(context, HELLO_WAIT_MS)) MercuryApp.openChat(context)
    }

    private fun allInstalled() = apps.all { it.state == Outcome.State.INSTALLED || it.state == Outcome.State.CURRENT }

    /** Signs up, installs the apps and signs them in. False if the home refused this phone. */
    private fun joinHome(context: Context, owner: OwnerConfig): Boolean {
        outcomes += Note(R.string.waiting_for_home, owner.domain)
        val result = Phone.signUp(context, "https://signup.${owner.domain}", owner.enrolToken).run { signIns ->
            outcomes += Note(R.string.home_let_in)
            Logins.save(context, owner.enrolToken, signIns.logins)
            nameOwner(context, Logins.load(context))
            // Reason: the installs open other apps, which would cover Android's own PIN screens
            lockSettled.await()
            var pushReady = signIns.ntfy == null
            installApps(context) {
                if (!pushReady) pushReady = signIns.ntfy?.let { setUpPush(context, it) } ?: true
                logins = Logins.load(context).filter { context.packageManager.getLaunchIntentForPackage(it.app.packageName) != null }
            }
            pushReady
        }
        when (result) {
            SignUpResult.SignedUp -> {
                OwnerConfig.save(context, owner.copy(signedUp = true))
                outcomes += Note(R.string.signed_up)
            }

            SignUpResult.Unfinished -> outcomes += Note(R.string.unfinished)

            is SignUpResult.Refused -> refusal = Refusal(owner.enrolToken, result.sentence?.let { Note(null, it) } ?: Note(R.string.home_misread, "${result.status}"))
        }
        return result !is SignUpResult.Refused
    }

    /** Installs every app. `afterPass` runs each time some are in, even while others can't be downloaded. */
    private fun installApps(context: Context, afterPass: () -> Unit = {}) {
        outcomes += Note(R.string.installing)
        Phone.provisioner(context).run(show = { apps = it.map { app -> app.copy(name = appName(context, app.packageName) ?: app.name) } }) { soFar ->
            Grants.grant(context, soFar.map { it.packageName })
            afterPass()
        }
    }

    /** Signs ntfy in, then opens it for a moment. False if ntfy isn't installed. */
    private fun setUpPush(context: Context, signIn: NtfySignIn): Boolean {
        context.packageManager.getLaunchIntentForPackage(Push.NTFY) ?: return false
        Push.configure(context, signIn)
        Push.wake(context)
        outcomes += Note(R.string.push_uses, signIn.url)
        return true
    }

    /** OpenClaw pairs only from its own UI: put the code on the clipboard and open OpenClaw. */
    private fun handOffPairing(context: Context, setupCode: String) {
        val openClaw = context.packageManager.getLaunchIntentForPackage(Accessibility.OPENCLAW_PACKAGE) ?: return
        SecretClipboard.copy(context, "OpenClaw setup code", setupCode)
        outcomes += Note(R.string.openclaw_code)
        // Reason: after setup comes back from ntfy, or it would cover OpenClaw
        Handler(Looper.getMainLooper()).postDelayed({ context.startActivity(openClaw) }, NTFY_OPEN_MS)
    }
}
