package run.otium.setup

/** What an app's row on the progress page says. */
sealed interface AppStep {
    data object Waiting : AppStep

    data class Downloading(val progress: Float) : AppStep

    data object Installing : AppStep

    data object SigningIn : AppStep

    data object Done : AppStep

    /** `words` is a string resource. The Ready page says more. */
    data class Problem(val words: Int) : AppStep

    /** Whether something goes on right now. */
    val busy get() = this is Downloading || this == Installing || this == SigningIn
}

/** What only connects the phone to the home. People don't know these by name, and one is no use without the others: they share a row. */
private val CONNECTION = setOf(Push.NTFY, Accessibility.OPENCLAW_PACKAGE, LoginApp.DAVX5.packageName, MercuryApp.PACKAGE)

/** `name` is a string resource. */
data class AppRow(val name: Int, val step: AppStep)

/** The rows, from the first download to the last sign-in. What connects the phone comes last, as it's done last. `toSignIn`, `signingIn` and `failed` are package names. Without the gallery, which the home screen doesn't have either. */
fun appRows(apps: List<Outcome>, toSignIn: Set<String>, signingIn: String?, failed: Set<String>): List<AppRow> = apps
    .filter { it.packageName != Grants.GALLERY }
    .groupBy({ if (it.packageName in CONNECTION) R.string.name_connection else appName(it.packageName) }) { step(it, toSignIn, signingIn, failed) }
    .map { (name, steps) ->
        val step = together(steps)
        // Reason: the others' sign-ins come in between, and "waiting" again would look like one of its own had failed
        AppRow(name, if (name == R.string.name_connection && step == AppStep.Waiting && apps.none { it.state == Outcome.State.WAITING }) AppStep.SigningIn else step)
    }
    .sortedBy { it.name == R.string.name_connection }

/** What goes on right now, else what went wrong. Done only once they all are. */
private fun together(steps: List<AppStep>): AppStep = steps.firstOrNull { it.busy } ?: steps.firstOrNull { it is AppStep.Problem } ?: steps.firstOrNull { it != AppStep.Done } ?: AppStep.Done

private fun step(app: Outcome, toSignIn: Set<String>, signingIn: String?, failed: Set<String>): AppStep = when (app.state) {
    Outcome.State.WAITING -> when (app.progress) {
        null -> AppStep.Waiting
        1f -> AppStep.Installing
        else -> AppStep.Downloading(app.progress)
    }

    Outcome.State.INSTALLED, Outcome.State.CURRENT -> when (app.packageName) {
        signingIn -> AppStep.SigningIn

        in failed -> AppStep.Problem(R.string.row_not_signed_in)

        // Reason: a checkmark is final, and "installed" next to checkmarks looks stuck
        in toSignIn -> AppStep.Waiting

        else -> AppStep.Done
    }

    Outcome.State.NOT_IN_REPO -> AppStep.Problem(R.string.row_not_in_store)

    Outcome.State.BAD_HASH -> AppStep.Problem(R.string.row_bad_download)

    Outcome.State.FAILED -> AppStep.Problem(R.string.row_failed)

    Outcome.State.NEEDS_NEWER_ANDROID -> AppStep.Problem(R.string.row_newer_android)
}
