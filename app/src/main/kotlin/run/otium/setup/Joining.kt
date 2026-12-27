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

/** Joins the home and installs the apps. One run per process, and what it has brought so far, shown by whichever screen is open. */
object Joining {
    var running by mutableStateOf(false)
        private set
    val outcomes = mutableStateListOf<Note>()
    var apps by mutableStateOf(emptyList<Outcome>())
        private set
    var logins by mutableStateOf(emptyList<Login>())

    /** Why the home said no to this phone. Setup then looks for a home again. */
    var refusal by mutableStateOf<Note?>(null)
        private set

    /** Whether the owner still has to pick a PIN, or skip it. The home already lets the phone in meanwhile. */
    var lockDue by mutableStateOf(false)
        private set
    private var lockSettled = CountDownLatch(0)

    /** Starts a run; without an `owner` it only installs the apps. Call from the main thread, with the application's context. */
    fun start(context: Context, owner: OwnerConfig?, askForLock: Boolean = false) {
        // Reason: a run outlives the screen, so closing and reopening setup must not start a second one beside it
        if (running) return
        running = true
        refusal = null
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
        outcomes += Note(R.string.done)
    }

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

            is SignUpResult.Refused -> refusal = result.sentence?.let { Note(null, it) } ?: Note(R.string.home_misread, "${result.status}")
        }
        return result !is SignUpResult.Refused
    }

    /** Installs every app. `afterPass` runs each time some are in, even while others can't be downloaded. */
    private fun installApps(context: Context, afterPass: () -> Unit = {}) {
        outcomes += Note(R.string.installing)
        Phone.provisioner(context).run { soFar ->
            Grants.grant(context, soFar.map { it.packageName })
            apps = soFar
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
