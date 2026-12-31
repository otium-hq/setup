package run.otium.setup

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException
import java.net.HttpURLConnection

private const val LOOK_MS = 4_000L

/** What [SignIn] does with an app that a first try didn't get in to, or that an earlier one left halfway. */
object SecondTry {
    /** The apps that show setup no login form while somebody is signed in, and nothing to tell it by either. */
    val MUTE = setOf(LoginApp.PAPERLESS, LoginApp.BITWARDEN)

    /** Whether the home didn't answer when setup last tried. */
    var homeAway by mutableStateOf(false)

    /** Whether the owner's chats are locked with a key they made themself, which the home password doesn't open. */
    var ownKey by mutableStateOf(false)

    /** Empties the [MUTE] ones among `logins`' apps: signed in with an older code's passwords they'd never show their form. Only when the phone joins with a new code. */
    fun forgetOldHome(context: Context, logins: List<Login>) = logins.map { it.app }.filter { it in MUTE && Phone.installed(context, it.packageName) }.forEach { Grants.startOver(context, it.packageName) }

    /** What's still to do for `app`: only the rest, if an earlier try with this login got as far as DAVx5's account. */
    fun due(context: Context, app: LoginApp, script: SignInScript): SignInScript {
        if (halfway(context, app)) return finishDav(script)
        // Reason: an account that's there now is from an older login, and must never pass for this one
        if (app != LoginApp.DAVX5 || !DavAccount.exists(context)) Logins.addStarted(context, app)
        return script
    }

    private fun halfway(context: Context, app: LoginApp) = app == LoginApp.DAVX5 && Logins.started(context, app) && DavAccount.exists(context)

    /** Not after the owner stopped setup or went elsewhere: then the app isn't stuck. */
    fun run(context: Context, service: SignInService, app: LoginApp, script: SignInScript): Boolean = when {
        service.left || service.stopped -> false

        app == LoginApp.ELEMENT -> finishElement(context, service, script)

        halfway(context, app) -> {
            Grants.endProcess(context, script.packageName)
            service.signIn(finishDav(script))
        }

        // Reason: past the first page of its login form nobody is signed in, and emptying it loses nothing. Without the form the owner may have signed in themself, and only they can say
        app in MUTE -> {
            if (service.reached > 1) Grants.startOver(context, script.packageName) else Grants.endProcess(context, script.packageName)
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

        // Reason: opened without CLEAR_TASK, or its answer to the home password would be gone. Trying again or resetting the keys is for the owner
        fun refused() = context.packageManager.getLaunchIntentForPackage(script.packageName)?.let { service.signIn(SignInScript(script.packageName, it, listOf(Step.See("Incorrect recovery key"))), LOOK_MS) } == true
        if (refused()) return false.also { ownKey = true }
        fun unlock(): Boolean {
            Grants.endProcess(context, script.packageName)
            // Reason: it locked up before it saved the sign-in, and is back at its welcome page
            if (goesThrough(Step.See("Sign in manually"))) return service.signIn(script)
            return service.signIn(SignInScript(script.packageName, open, listOf(Step.Tap("Not now"), Step.See("Chats"))))
        }
        if (goesThrough(Step.See("Chats")) || goesThrough(Step.Tap("Not now"), Step.See("Chats"))) return true
        // Reason: it was signed in before the home had chat keys, or the owner left at this page
        if (goesThrough(Step.See("Confirm your digital identity"))) {
            val keys = script.steps.filterIsInstance<Step.IfAsked>().flatMap { it.steps }
            return service.signIn(SignInScript(script.packageName, open, keys + Step.IfAsked(listOf(Step.Tap("Not now"))) + Step.See("Chats"))).also { ownKey = !it && refused() }
        }
        if (!goesThrough(Step.See("Device removed"))) return unlock()
        Grants.startOver(context, script.packageName)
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
}
