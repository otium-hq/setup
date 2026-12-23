package run.otium.setup

import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class HomeFinderTest {
    private val invite = """{"code": "c0de", "domain": "example.org", "signs_out_phone": true}"""

    @Test
    fun `keeps looking until the home shows a code`() {
        // arrange
        val answers = mutableListOf({ throw IOException("nobody at otium.local") }, { HttpReply(403, "") }, { HttpReply(200, invite) })
        // act
        val found = HomeFinder(get = { answers.removeAt(0)() }, wait = {}).find { true }
        // assert
        assertThat(found).isEqualTo(Invite(code = "c0de", domain = "example.org", signsOutPhone = true))
        assertThat(answers).isEmpty()
    }

    @Test
    fun `stops looking when nobody waits for the answer`() {
        // act
        val found = HomeFinder(get = { HttpReply(200, invite) }, wait = {}).find { false }
        // assert
        assertThat(found).isNull()
    }
}
