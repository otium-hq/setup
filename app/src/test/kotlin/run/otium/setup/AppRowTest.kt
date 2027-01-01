package run.otium.setup

import org.assertj.core.api.Assertions.assertThat
import org.junit.Test

class AppRowTest {
    private val chat = LoginApp.ELEMENT.packageName
    private val dav = LoginApp.DAVX5.packageName

    private fun step(state: Outcome.State, progress: Float? = null, toSignIn: Set<String> = emptySet(), signingIn: String? = null, failed: Set<String> = emptySet()) = appRows(listOf(Outcome(chat, state, progress)), toSignIn, signingIn, failed).single().step

    /** "installed" next to checkmarks looks like it's stuck, and a checkmark before the sign-in would be taken back. */
    @Test
    fun anAppWaitsAgainForItsSignInAndHasOneFinishedState() {
        // act
        val steps = listOf(
            step(Outcome.State.WAITING, toSignIn = setOf(chat)),
            step(Outcome.State.WAITING, progress = 0.4f, toSignIn = setOf(chat)),
            step(Outcome.State.WAITING, progress = 1f, toSignIn = setOf(chat)),
            step(Outcome.State.INSTALLED, toSignIn = setOf(chat)),
            step(Outcome.State.INSTALLED, toSignIn = setOf(chat), signingIn = chat),
            step(Outcome.State.INSTALLED),
        )
        // assert
        assertThat(steps).containsExactly(AppStep.Waiting, AppStep.Downloading(0.4f), AppStep.Installing, AppStep.Waiting, AppStep.SigningIn, AppStep.Done)
    }

    @Test
    fun aRowSaysWhatWentWrong() {
        // act
        val steps = listOf(
            step(Outcome.State.NOT_IN_REPO),
            step(Outcome.State.INSTALLED, toSignIn = setOf(chat), failed = setOf(chat)),
            // a second try
            step(Outcome.State.INSTALLED, toSignIn = setOf(chat), signingIn = chat, failed = setOf(chat)),
        )
        // assert
        assertThat(steps).containsExactly(AppStep.Problem(R.string.row_not_in_store), AppStep.Problem(R.string.row_not_signed_in), AppStep.SigningIn)
    }

    /** Nobody knows ntfy or DAVx5, and they're of no use one by one. The row is done last, so it's the last one: at the top, "waiting" would look like there's no home. */
    @Test
    fun whatConnectsThePhoneToTheHomeIsOneRow() {
        // arrange
        fun rows(vararg states: Outcome.State, toSignIn: Set<String> = emptySet(), signingIn: String? = null) = appRows(listOf(Push.NTFY, Accessibility.OPENCLAW_PACKAGE, chat, dav, MercuryApp.PACKAGE).zip(states.toList(), ::Outcome), toSignIn, signingIn, emptySet())
        val (waiting, there, broken) = listOf(Outcome.State.WAITING, Outcome.State.INSTALLED, Outcome.State.FAILED)
        // act
        val all = listOf(
            rows(there, waiting, waiting, waiting, there),
            rows(there, there, there, there, there, toSignIn = setOf(dav, MercuryApp.PACKAGE), signingIn = dav),
            // the others sign in before Mercury does: "waiting" again would look like a sign-in had failed
            rows(there, there, there, there, there, toSignIn = setOf(chat, MercuryApp.PACKAGE), signingIn = chat),
            rows(there, broken, there, waiting, there),
            rows(there, there, there, there, there),
        )
        // assert
        assertThat(all.map { it.size }).containsOnly(2)
        assertThat(all.map { it.last() }).containsExactly(
            AppRow(R.string.name_connection, AppStep.Waiting),
            AppRow(R.string.name_connection, AppStep.SigningIn),
            AppRow(R.string.name_connection, AppStep.SigningIn),
            AppRow(R.string.name_connection, AppStep.Problem(R.string.row_failed)),
            AppRow(R.string.name_connection, AppStep.Done),
        )
    }

    /** The home screen doesn't have it, as Photos is there. */
    @Test
    fun `nobody has to look for the gallery`() {
        // act
        val rows = appRows(listOf(Outcome(chat, Outcome.State.INSTALLED), Outcome(Grants.GALLERY, Outcome.State.INSTALLED)), emptySet(), null, emptySet())
        // assert
        assertThat(rows.map { it.name }).containsExactly(R.string.name_chat)
    }
}
