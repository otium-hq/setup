package run.otium.setup

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import java.io.IOException

private const val TAG = "Greeting"

/** How long the owner waits for Mercury's hello at the end: his first words take the home a minute or two. */
private const val HELLO_WAIT_MS = 180_000L
private const val HELLO_POLL_MS = 3_000L

/** Signs the owner in to their apps. If nothing is left to do, ends where Mercury says hello. */
fun signInAndGreet(context: Context, scripts: Map<LoginApp, SignInScript> = SignIn.possible(context, Logins.load(context)), letGo: Boolean = false) {
    // Reason: the owner may have gone to a call while ntfy was open
    if (SignIn.left) return
    if (scripts.isNotEmpty()) {
        Joining.outcomes += Note(R.string.signing_in)
        SignIn.run(context, scripts, letGo)
    }
    if (SignIn.left) return
    // Reason: Mercury needs only Element
    if (Logins.left(context).isNotEmpty()) return MercuryApp.start(context)
    val owner = OwnerConfig.load(context) ?: return
    if (!owner.greeted && Phone.installed(context, MercuryApp.PACKAGE)) {
        MercuryApp.start(context)
        Joining.outcomes += Note(R.string.waiting_for_mercury)
        if (!Push.configured(context)) return
        if (!Hello.comes(context, HELLO_WAIT_MS)) {
            // Reason: the owner won't wait here any longer; then his words come as a notification
            MercuryApp.speakFirst(context)
            return
        }
        Hello.show(context)
    }
    OwnerConfig.save(context, owner.copy(greeted = true))
    Unfinished.refresh(context)
}

/** The end of the first boot: Mercury speaks first. */
object Hello {
    /** Whether Mercury can say hello: that takes Element, ntfy and the home. */
    fun possible(context: Context, owner: OwnerConfig) = listOf(Push.NTFY, LoginApp.ELEMENT.packageName).all { Phone.installed(context, it) } && Phone.answers(owner.signUp)

    /** Waits up to `timeoutMs` for Mercury's first words. Blocking. False if they aren't there by then. */
    fun comes(context: Context, timeoutMs: Long): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            try {
                if (MercuryApp.hasWritten(context)) return true
            } catch (later: IOException) {
                Log.i(TAG, "can't look for the hello now: ${later.message}")
            }
            Thread.sleep(HELLO_POLL_MS)
        }
        return false
    }

    /** Leaves the owner at the home screen, where Mercury's app opens his sheet. */
    fun show(context: Context) {
        finished(context)
        // Reason: he has spoken already, or will as a notification; now it would only throw the owner out of setup
        if (MercuryApp.speaksFirst(context)) return
        context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        MercuryApp.speakFirst(context)
    }

    /** The owner goes to Mercury by themselves, even if he took too long to say hello. */
    fun open(activity: Activity) {
        finished(activity)
        MercuryApp.speakFirst(activity)
        // Reason: false if Mercury isn't the phone's assistant
        if (!activity.showAssist(null)) openElement(activity)
    }

    private fun openElement(context: Context) {
        val uri = Uri.parse("element://room/${MercuryApp.chat ?: return}")
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(LoginApp.ELEMENT.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** "Your phone isn't finished yet" ends here. */
    private fun finished(context: Context) {
        OwnerConfig.load(context)?.let { OwnerConfig.save(context, it.copy(greeted = true)) }
    }
}
