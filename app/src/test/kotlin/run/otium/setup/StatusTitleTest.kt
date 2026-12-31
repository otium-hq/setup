package run.otium.setup

import org.assertj.core.api.Assertions.assertThat
import org.junit.Test

class StatusTitleTest {
    private val login = Login(LoginApp.PAPERLESS, "https://paperless.example.org", null, "t")

    @Test
    fun `ready only once no app and no sign-in is missing`() {
        assertThat(statusTitle(listOf(login), setOf(LoginApp.PAPERLESS), emptyMap())).isEqualTo(R.string.ready)
        assertThat(statusTitle(listOf(login), emptySet(), emptyMap())).isEqualTo(R.string.almost_ready)
        assertThat(statusTitle(listOf(login), setOf(LoginApp.PAPERLESS), mapOf("app.comaps.fdroid" to "CoMaps"))).isEqualTo(R.string.almost_ready)
    }
}
