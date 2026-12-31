package run.otium.setup

/** What an app's row on the progress page says. */
sealed interface AppStep {
    data object Waiting : AppStep

    data class Downloading(val progress: Float) : AppStep

    data object Installing : AppStep

    /** In, but still to be signed in. */
    data object Installed : AppStep

    data object SigningIn : AppStep

    data object Done : AppStep

    /** `words` is a string resource. The Ready page says more. */
    data class Problem(val words: Int) : AppStep
}

/** `name` is a string resource. */
data class AppRow(val name: Int, val step: AppStep)

/** One row per app, from its download to its sign-in. `toSignIn`, `signingIn` and `failed` are package names. */
fun appRows(apps: List<Outcome>, toSignIn: Set<String>, signingIn: String?, failed: Set<String>): List<AppRow> = apps.map { app ->
    val step = when (app.state) {
        Outcome.State.WAITING -> when (app.progress) {
            null -> AppStep.Waiting
            1f -> AppStep.Installing
            else -> AppStep.Downloading(app.progress)
        }

        Outcome.State.INSTALLED, Outcome.State.CURRENT -> when (app.packageName) {
            signingIn -> AppStep.SigningIn
            in failed -> AppStep.Problem(R.string.row_not_signed_in)
            in toSignIn -> AppStep.Installed
            else -> AppStep.Done
        }

        Outcome.State.NOT_IN_REPO -> AppStep.Problem(R.string.row_not_in_store)

        Outcome.State.BAD_HASH -> AppStep.Problem(R.string.row_bad_download)

        Outcome.State.FAILED -> AppStep.Problem(R.string.row_failed)

        Outcome.State.NEEDS_NEWER_ANDROID -> AppStep.Problem(R.string.row_newer_android)
    }
    AppRow(appName(app.packageName), step)
}
