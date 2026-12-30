package run.otium.setup

import android.content.Context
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

    /** Whether the last round of downloads left some apps out. The page would look stuck without a word about it. */
    var stalled by mutableStateOf(false)
        private set

    /** Whether the home hasn't answered this run yet. It may be gone for good. */
    val unanswered get() = running && outcomes.any { it.id == R.string.waiting_for_home } && outcomes.none { it.id == R.string.home_let_in }

    /** The home's last no to this phone. Setup then looks for a home again. */
    var refusal by mutableStateOf<Refusal?>(null)
        private set

    /** Whether the owner still has to pick a PIN. The home already lets the phone in meanwhile. */
    var lockDue by mutableStateOf(false)
        private set
    private var lockSettled = CountDownLatch(0)

    /** Whether the owner does this alone, on the phone: setup then signs them in by itself and ends in Mercury's chat. */
    var guided by mutableStateOf(false)
        private set

    /** Whether this process ran already. After a run it keeps trying the apps that couldn't be had. */
    private var ran = false
    private val oneRun = OneRun()
    val going get() = oneRun.going

    /**
     * Goes on with a first boot that isn't finished: after a restart, or once the owner is back from a call. Every step skips what's already done.
     * Not after a run that got to its end: what's left then is on the Ready page. Call from the main thread, whenever setup comes to the front.
     */
    fun goOn(context: Context, owner: OwnerConfig, askForLock: Boolean) {
        if (!owner.guided || owner.finished || (ran && !SignIn.left)) return
        start(context, owner, guided = true, askForLock = askForLock && !owner.greeted)
    }

    /** Starts a run; without an `owner` it only installs the apps. Call from the main thread, with the application's context. */
    fun start(context: Context, owner: OwnerConfig?, guided: Boolean, askForLock: Boolean = false) {
        // Reason: saved again, as the old run may have cleared or changed it on its way out
        val free = oneRun.free(owner?.enrolToken) {
            owner?.let { OwnerConfig.save(context, it) }
            start(context, owner, guided, askForLock)
        }
        if (!free) return
        ran = true
        running = true
        refusal = null
        SignIn.back()
        this.guided = guided
        lockDue = askForLock
        lockSettled = CountDownLatch(if (askForLock) 1 else 0)
        outcomes.clear()
        apps = emptyList()
        oneRun.start(owner?.enrolToken) {
            try {
                provision(context, owner)
                lockDue = false
                running = false
                if (guided && refusal == null && !SignIn.left) finish(context)
            } finally {
                lockDue = false
                running = false
                if (!Unfinished.due(OwnerConfig.load(context), going = false)) Unfinished.hide(context)
            }
        }
    }

    /** The owner has a PIN now. */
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
        owner?.pairingToken?.let { if (Accessibility.handOffPairing(context, it)) outcomes += Note(R.string.openclaw_code) }
        if (guided) signIn(context) else outcomes += Note(R.string.done)
    }

    /** Keeps trying the apps that couldn't be had, while the owner already uses the phone. */
    private fun finish(context: Context) {
        if (apps.any { it.state == Outcome.State.WAITING }) installApps(context)
        val owner = OwnerConfig.load(context) ?: return
        if (owner.greeted && toSignIn(context).isEmpty()) OwnerConfig.save(context, owner.copy(finished = true))
    }

    /** Signs in to what's left, once the owner asks for it. A first boot that isn't done then ends like the first run does. Call from the main thread. */
    fun signMeIn(context: Context, scripts: Map<LoginApp, SignInScript>, letGo: Boolean = false) {
        val owner = OwnerConfig.load(context)
        if (owner == null || !owner.guided || owner.greeted) return SignIn.start(context, scripts, letGo)
        if (running || SignIn.running) return
        running = true
        thread(name = "second-try") {
            signIn(context, scripts, letGo)
            running = false
            // Reason: a first run that still waits for a download does this itself, at its end
            if (!SignIn.left && apps.none { it.state == Outcome.State.WAITING }) finish(context)
            if (!Unfinished.due(OwnerConfig.load(context), going)) Unfinished.hide(context)
        }
    }

    private fun toSignIn(context: Context) = Logins.load(context).filter { it.app !in Logins.signedIn(context) && Phone.installed(context, it.app.packageName) }

    /** Signs the owner in to their apps. If nothing is left to do, ends where Mercury says hello. */
    private fun signIn(context: Context, scripts: Map<LoginApp, SignInScript> = SignIn.possible(context, Logins.load(context)), letGo: Boolean = false) {
        // Reason: the owner may have gone to a call while ntfy was open
        if (SignIn.left) return
        if (scripts.isNotEmpty()) {
            outcomes += Note(R.string.signing_in)
            SignIn.run(context, scripts, letGo)
        }
        if (SignIn.left) return
        // Reason: Mercury needs only Element
        if (toSignIn(context).isNotEmpty()) return MercuryApp.start(context)
        val owner = OwnerConfig.load(context) ?: return
        if (!owner.greeted && Phone.installed(context, MercuryApp.PACKAGE)) {
            MercuryApp.start(context)
            outcomes += Note(R.string.waiting_for_mercury)
            if (!Push.configured(context) || !MercuryApp.waitForHello(context, HELLO_WAIT_MS)) return
            MercuryApp.openChat(context)
        }
        OwnerConfig.save(context, owner.copy(greeted = true))
    }

    /** Whether the first boot can go on without the apps that can't be had: Mercury's chat takes Element and ntfy, and the sign-ins take the home. */
    private fun enough(context: Context, owner: OwnerConfig) = guided && listOf(Push.NTFY, LoginApp.ELEMENT.packageName).all { Phone.installed(context, it) } && Phone.answers(owner.signUp)

    /** Signs up, installs the apps and signs them in. False if the home refused this phone. */
    private fun joinHome(context: Context, owner: OwnerConfig): Boolean {
        outcomes += Note(R.string.waiting_for_home, owner.domain)
        val result = Phone.signUp(context, owner.signUp, owner.enrolToken) { outcomes += Note(null, it) }.run { signIns ->
            outcomes += Note(R.string.home_let_in)
            Logins.save(context, owner.enrolToken, signIns.logins)
            nameOwner(context, Logins.load(context))
            // Reason: the installs open other apps, which would cover Android's own PIN screens
            lockSettled.await()
            var pushReady = signIns.ntfy == null
            installApps(context, { enough(context, owner) }) {
                if (!pushReady) pushReady = signIns.ntfy?.let { Push.setUp(context, it, guided) } ?: true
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

    /** Installs every app, or as many as can be had once `enough` says so. `afterPass` runs each time some are in, even while others can't be downloaded. */
    private fun installApps(context: Context, enough: () -> Boolean = { false }, afterPass: () -> Unit = {}) {
        outcomes += Note(R.string.installing)
        Phone.provisioner(context).run(show = {
            // Reason: a download doesn't notice the interrupt by itself
            if (Thread.interrupted()) throw InterruptedException()
            if (it.any { app -> app.progress != null }) stalled = false
            apps = it.map { app -> app.copy(name = appName(context, app.packageName) ?: app.name) }
        }, enough = { enough() }) { soFar ->
            stalled = soFar.any { it.state == Outcome.State.WAITING }
            Grants.grant(context, soFar.map { it.packageName })
            afterPass()
        }
        stalled = false
    }
}
