package run.otium.setup

import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class HomeFinderTest {
    private fun reply(code: String) = HttpReply(200, """{"code": "$code", "domain": "example.org", "signs_out_phone": true}""")

    private fun invite(code: String) = Invite(code, domain = "example.org", signsOutPhone = true)

    @Test
    fun `shows the home's current code, and nothing while it shows none`() {
        // arrange
        val answers = mutableListOf({ throw IOException("nobody at otium.local") }, { HttpReply(403, "") }, { reply("old") }, { reply("new") }, { throw IOException("the page closed") })
        val shown = mutableListOf<Invite?>()
        // act
        HomeFinder(get = { answers.removeAt(0)() }, wait = {}).watch({ shown.size < 5 }) { shown += it }
        // assert
        assertThat(shown).containsExactly(null, null, invite("old"), invite("new"), null)
    }

    @Test
    fun `an answer that comes after the owner said yes is dropped`() {
        // arrange
        var watching = true
        val shown = mutableListOf<Invite?>()
        // act
        HomeFinder(get = { reply("late").also { watching = false } }, wait = {}).watch({ watching }) { shown += it }
        // assert
        assertThat(shown).isEmpty()
    }
}
