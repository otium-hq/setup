package run.otium.setup

import android.accounts.Account
import android.content.Context
import android.content.Intent
import android.net.Uri

/** The extra DAVx5 reads the user name from. */
private const val DAV_USER = "username"
private const val DAV_SWITCH = "synchronize this collection"

/** On Element X's first page, where nobody is signed in. */
const val ELEMENT_WELCOME = "Sign in manually"

/** One move on an app's login screen, tried until it works or time runs out. */
sealed interface Step {
    /** Fills text field number `field`, on the screen that has `of` of them: that tells one login page from the next. */
    data class Type(val field: Int, val of: Int, val text: String) : Step

    /** Presses the button whose label starts with `label`; with `again`, over and over until the next step works. Only where a second press does no harm. */
    data class Tap(val label: String, val again: Boolean = false) : Step

    /** Turns on the switch called `label`. */
    data class TurnOn(val label: String) : Step

    /** Waits for `label`, which the app shows only once the login went through, or for `or`. With `with`, the text has to have that in it too. */
    data class See(val label: String, val or: String? = null, val with: String = "") : Step

    /** `steps` for a page the app may not show: skipped once a step after this one works instead. */
    data class IfAsked(val steps: List<Step>) : Step
}

/** Does the steps in order. `work` waits until one of those it's given works, and says which; null once time is up. Returns how many worked before one didn't, null if all did. */
fun List<Step>.follow(work: (List<Step>) -> Step?): Int? {
    val left = toMutableList()
    var done = 0
    while (left.isNotEmpty()) {
        // Reason: the app may skip any page up to the first one it must show
        val pages = left.takeWhile { it is Step.IfAsked } + left.first { it !is Step.IfAsked }
        val firsts = pages.map { if (it is Step.IfAsked) it.steps.first() else it }
        val page = pages[firsts.indexOf(work(firsts) ?: return done)]
        while (left.removeAt(0) !== page) Unit
        if (page is Step.IfAsked) left.addAll(0, page.steps.drop(1))
        done++
    }
    return null
}

/** How setup signs an app in: the screen to open, then the steps. */
data class SignInScript(val packageName: String, val open: Intent, val steps: List<Step>)

/** The first steps of DAVx5's script: they make its account, and don't work once it has one. */
private const val DAV_ACCOUNT_STEPS = 2

/** DAVx5's button that asks the home for its address books and calendars again. */
private val DAV_LOOK_AGAIN = Step.Tap("Refresh list", again = true)

/** Finishes a DAVx5 that made its account and then got stuck, sometimes on an empty page or without the contacts: opened anew, it's told to look for what the home has. */
fun finishDav(script: SignInScript): SignInScript {
    // Reason: DAVx5 names the account after the user
    val account = Account(requireNotNull(script.open.getStringExtra(DAV_USER)), DavAccount.TYPE)
    // Reason: CLEAR_TASK, or the page it got stuck on just comes back
    val open = Intent().setClassName(script.packageName, "at.bitfire.davdroid.ui.account.AccountActivity").putExtra("account", account).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
    // Reason: it looks for contacts and calendars at the same time, and one search can break the other, which then finds nothing and never tries again. So can a new one, hence `again`
    val steps = script.steps.drop(DAV_ACCOUNT_STEPS).flatMap { if (it is Step.TurnOn) listOf(DAV_LOOK_AGAIN, it) else listOf(it) }
    return script.copy(open = open, steps = steps)
}

/** Goes on in an Element X started anew, from whichever page it shows. Ends in the chats, or at [ELEMENT_WELCOME] if it locked up before it saved the sign-in. */
fun resumeElement(script: SignInScript, open: Intent): SignInScript = script.copy(open = open, steps = script.steps.filterIsInstance<Step.IfAsked>() + Step.IfAsked(listOf(Step.Tap("Not now"))) + Step.See("Chats", or = ELEMENT_WELCOME))

/** Null for an app setup can't sign in, or one that isn't installed. */
fun signInScript(context: Context, login: Login): SignInScript? {
    val app = login.app.packageName
    val open = context.packageManager.getLaunchIntentForPackage(app) ?: return null
    return when (login.app) {
        // Reason: the link fills in the server; Element X ignores a user name in it
        LoginApp.ELEMENT -> SignInScript(
            app,
            Intent(Intent.ACTION_VIEW, Uri.parse("https://mobile.element.io/element/?account_provider=${Uri.encode(login.url)}")).setPackage(app),
            listOf(
                Step.Tap("Sign in to"),
                Step.Type(0, 2, login.user.orEmpty()),
                Step.Type(1, 2, login.secret),
                Step.Tap("Continue"),
                // Reason: the home password opens the chat keys, in a home that has them. Nothing else on these pages is setup's to press: resetting the keys deletes the old chats
                Step.IfAsked(listOf(Step.Tap("Use recovery key"), Step.Type(0, 1, login.secret), Step.Tap("Continue"), Step.See("Device verified"), Step.Tap("Done"))),
                // Reason: Element X asks for usage data, and gets no notifications until that's answered
                Step.Tap("Not now"),
                Step.See("Chats"),
            ),
        )

        // Reason: user name, password, API key; the key alone is enough. Continue again, as Paperless calls the home only once per press, and it may be busy
        LoginApp.PAPERLESS ->
            SignInScript(app, open, listOf(Step.Type(0, 1, login.url), Step.Tap(context.getString(R.string.paperless_continue), again = true), Step.Type(2, 3, login.secret), Step.Tap(context.getString(R.string.paperless_sign_in)), Step.See(context.getString(R.string.paperless_changelog))))

        // Reason: both its login pages have one text field. Only the second names the server, and the password must go to no other one: the address comes from [Vault.preset], which an update may stop taking
        LoginApp.BITWARDEN -> SignInScript(
            app,
            open,
            listOf(
                Step.Tap(context.getString(R.string.bitwarden_log_in)),
                Step.Type(0, 1, login.user.orEmpty()),
                Step.See(context.getString(R.string.bitwarden_own_server)),
                Step.Tap(context.getString(R.string.bitwarden_continue)),
                Step.See(context.getString(R.string.bitwarden_server, login.user, Uri.parse(login.url).host)),
                Step.Type(0, 1, login.secret),
                Step.Tap(context.getString(R.string.bitwarden_master)),
                Step.See(context.getString(R.string.bitwarden_vault)),
            ),
        )

        LoginApp.IMMICH ->
            SignInScript(app, open, listOf(Step.Type(0, 1, login.url), Step.Tap("Next"), Step.Type(0, 2, login.user.orEmpty()), Step.Type(1, 2, login.secret), Step.Tap("Login")) + Photos.PICK)

        // Reason: DAVx5 syncs nothing until told what; the home has one address book and one calendar
        LoginApp.DAVX5 -> SignInScript(
            app,
            Intent().setClassName(app, "at.bitfire.davdroid.ui.setup.LoginActivity").setData(Uri.parse(login.url)).putExtra(DAV_USER, login.user).putExtra("password", login.secret),
            listOf(Step.Tap("Login"), Step.Tap("Finish"), Step.Tap("CardDAV"), Step.TurnOn(DAV_SWITCH), Step.Tap("CalDAV"), Step.TurnOn(DAV_SWITCH)),
        )
    }
}
