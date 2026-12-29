package run.otium.setup

import org.assertj.core.api.Assertions.assertThat
import org.junit.Test

class AppRowTest {
    private val chat = LoginApp.ELEMENT.packageName

    private fun step(state: Outcome.State, progress: Float? = null, toSignIn: Set<String> = emptySet(), signingIn: String? = null, failed: Set<String> = emptySet()) = appRows(listOf(Outcome(chat, state, "Element X", progress)), toSignIn, signingIn, failed).single().step

    @Test
    fun anAppGoesFromWaitingToItsCheckmarkInOneRow() {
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
        assertThat(steps).containsExactly(AppStep.Waiting, AppStep.Downloading(0.4f), AppStep.Installing, AppStep.Installed, AppStep.SigningIn, AppStep.Done)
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
}
