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
        Missing.load(context)
        // Reason: with only the big apps left, there's nothing to show the owner and nothing to ask the home
        val settled = guided && owner != null && Phone.settled(context, owner)
        running = !settled
        refusal = null
        SignIn.back()
        this.guided = guided
        lockDue = askForLock
        lockSettled = CountDownLatch(if (askForLock) 1 else 0)
        outcomes.clear()
        // Reason: from the first second, or the page would be empty while setup looks for the home and reads the stores' lists
        apps = if (settled) emptyList() else sources(context).flatMap { it.apps }.map { Outcome(it, Outcome.State.WAITING) }
        oneRun.start(owner?.enrolToken) {
            try {
                if (!settled) provision(context, owner)
                lockDue = false
                running = false
                if (guided && refusal == null && !SignIn.left) finish(context)
            } finally {
                lockDue = false
                running = false
                Unfinished.hideOnceDone(context)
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
            outcomes += Note(R.string.installing)
            installApps(context, sources(context))
        } else if (!joinHome(context, owner)) {
            OwnerConfig.clear(context)
            return
        }
        owner?.pairingToken?.let { if (Accessibility.handOffPairing(context, it)) outcomes += Note(R.string.openclaw_code) }
        if (guided) signInAndGreet(context) else outcomes += Note(R.string.done)
    }

    // Reason: the browser comes once the owner is in Mercury's chat
    private fun sources(context: Context) = if (guided) Phone.firstSources(context) else Phone.sources(context)

    /** Installs the big apps and those that couldn't be had, while the owner already uses the phone. */
    private fun finish(context: Context) {
        val left = Missing.apps + BuildConfig.OTIUM_APPS_LAST.filter { !Phone.installed(context, it) }
        if (left.isNotEmpty()) installApps(context, Phone.sourcesOf(context, left))
        val owner = OwnerConfig.load(context) ?: return
        if (owner.greeted && Logins.left(context).isEmpty()) OwnerConfig.save(context, owner.copy(finished = true))
    }

    /** Another round for `apps`, by default those that are missing. Ends when nothing more comes, or with [stop]; `after` runs either way. Call from the main thread. */
    fun tryAgain(context: Context, apps: () -> Set<String> = { Missing.apps }, after: () -> Unit = {}) {
        if (going) return
        oneRun.start(OwnerConfig.load(context)?.enrolToken) {
            try {
                installApps(context, Phone.sourcesOf(context, apps()), { true })
            } finally {
                after()
            }
        }
    }

    /** Ends what's going, wherever it is. Call from the main thread. */
    fun stop() = oneRun.stop()

    /** Signs in to what's left, once the owner asks for it. A first boot that isn't done then ends like the first run does. Call from the main thread. */
    fun signMeIn(context: Context, scripts: Map<LoginApp, SignInScript>, letGo: Boolean = false) {
        val owner = OwnerConfig.load(context)
        if (owner == null || !owner.guided || owner.greeted) return SignIn.start(context, scripts, letGo)
        if (running || SignIn.running) return
        running = true
        thread(name = "second-try") {
            signInAndGreet(context, scripts, letGo)
            running = false
            Handler(Looper.getMainLooper()).post {
                // Reason: a first run that still downloads does this itself, at its end
                if (SignIn.left || !oneRun.free(owner.enrolToken) {}) return@post
                oneRun.start(owner.enrolToken) {
                    finish(context)
                    Unfinished.hideOnceDone(context)
                }
            }
        }
    }

    /** Signs up and installs the apps. False if the home refused this phone. */
    private fun joinHome(context: Context, owner: OwnerConfig): Boolean {
        outcomes += Note(R.string.waiting_for_home, owner.domain)
        val result = Phone.signUp(context, owner.signUp, owner.enrolToken) { outcomes += Note(null, it) }.run { signIns ->
            outcomes += Note(R.string.home_let_in)
            Logins.save(context, owner.enrolToken, signIns.logins)
            nameOwner(context, Logins.load(context))
            // Reason: the installs open other apps, which would cover Android's own PIN screens
            lockSettled.await()
            var pushReady = signIns.ntfy == null
            outcomes += Note(R.string.installing)
            // Reason: Mercury's hello doesn't wait for the big apps, nor for one that can't be had
            installApps(context, sources(context), { guided && MercuryApp.canGreet(context, owner) }) {
                if (!pushReady) pushReady = signIns.ntfy?.let { Push.setUp(context, it, guided) } ?: true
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

    /** Installs every app of `sources`, or as many as can be had once `enough` says so. `afterPass` runs each time some are in, even while others can't be downloaded. */
    private fun installApps(context: Context, sources: List<Source>, enough: () -> Boolean = { false }, afterPass: () -> Unit = {}) {
        Phone.provisioner(context, sources).run(show = {
            // Reason: a download doesn't notice the interrupt by itself
            if (Thread.interrupted()) throw InterruptedException()
            if (it.any { app -> app.progress != null }) stalled = false
            // Reason: a later round has only what was left, and the list on the screen keeps the rest
            apps = apps.filter { old -> it.none { new -> new.packageName == old.packageName } } + it
            Missing.update(context, apps)
        }, enough = { enough() }) { soFar ->
            stalled = soFar.any { it.state == Outcome.State.WAITING }
            Grants.grantOnce(context, soFar.map { it.packageName })
            Vault.preset(context)
            afterPass()
            logins = Logins.load(context).filter { context.packageManager.getLaunchIntentForPackage(it.app.packageName) != null }
        }
        stalled = false
        Phone.tidyUp(context, Missing.apps)
    }
}
