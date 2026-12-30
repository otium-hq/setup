package run.otium.setup

import android.content.Context

/** How long the owner waits for Mercury's hello at the end: his first words take the home a minute or two. */
private const val HELLO_WAIT_MS = 180_000L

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
        if (!Push.configured(context) || !MercuryApp.waitForHello(context, HELLO_WAIT_MS)) return
        MercuryApp.openChat(context)
    }
    OwnerConfig.save(context, owner.copy(greeted = true))
    Unfinished.refresh(context)
}
