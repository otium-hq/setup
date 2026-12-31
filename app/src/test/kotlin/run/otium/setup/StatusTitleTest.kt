package run.otium.setup

import org.assertj.core.api.Assertions.assertThat
import org.junit.Test

class StatusTitleTest {
    private val login = Login(LoginApp.PAPERLESS, "https://paperless.example.org", null, "t")

    private fun app(state: Outcome.State) = Outcome("app.comaps.fdroid", state)

    @Test
    fun `ready only once no app and no sign-in is missing`() {
        assertThat(statusTitle(listOf(login), setOf(LoginApp.PAPERLESS), listOf(app(Outcome.State.INSTALLED)))).isEqualTo(R.string.ready)
        assertThat(statusTitle(listOf(login), emptySet(), listOf(app(Outcome.State.INSTALLED)))).isEqualTo(R.string.almost_ready)
        listOf(Outcome.State.WAITING, Outcome.State.BAD_HASH, Outcome.State.FAILED).forEach {
            assertThat(statusTitle(listOf(login), setOf(LoginApp.PAPERLESS), listOf(app(it)))).describedAs("$it").isEqualTo(R.string.almost_ready)
        }
    }
}
