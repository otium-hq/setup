package run.otium.setup

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

private const val LOGIN = "https://matrix.example.org/_matrix/client/v3/login"
private const val WHO_AM_I = "https://matrix.example.org/_matrix/client/v3/account/whoami"

@RunWith(RobolectricTestRunner::class)
class MercuryTest {
    private val owner = Login(LoginApp.ELEMENT, "https://matrix.example.org", "ada", "chat-secret")
    private val old = MercuryLogin("https://matrix.example.org", "@ada:example.org", "old")
    private val new = old.copy(token = "new")
    private val calls = mutableListOf<Triple<String, String?, String?>>()

    private fun mercury(vararg replies: HttpReply): Mercury {
        val left = replies.toMutableList()
        return Mercury("PHONE1") { url, json, token ->
            calls += Triple(url, json, token)
            left.removeAt(0)
        }
    }

    private val welcome = HttpReply(200, """{"user_id": "@ada:example.org", "access_token": "new", "device_id": "PHONE1"}""")

    @Test
    fun `the first time, Mercury signs in on this phone's own device`() {
        // act
        val login = mercury(welcome).signIn(owner, null)
        // assert
        assertThat(login).isEqualTo(new)
        val (url, json, token) = calls.single()
        assertThat(url).isEqualTo(LOGIN)
        assertThat(token).isNull()
        val body = JSONObject(requireNotNull(json))
        assertThat(body.getString("device_id")).isEqualTo("PHONE1")
        assertThat(body.getString("initial_device_display_name")).isEqualTo("Mercury")
        assertThat(body.getString("password")).isEqualTo("chat-secret")
        assertThat(body.getJSONObject("identifier").getString("user")).isEqualTo("ada")
    }

    @Test
    fun `a sign-in that still works is kept`() {
        // act
        val login = mercury(HttpReply(200, "{}")).signIn(owner, old)
        // assert
        assertThat(login).isEqualTo(old)
        assertThat(calls).containsExactly(Triple(WHO_AM_I, null, "old"))
    }

    @Test
    fun `a signed-out Mercury gets a new sign-in`() {
        // act
        val login = mercury(HttpReply(401, "{}"), welcome).signIn(owner, old)
        // assert
        assertThat(login).isEqualTo(new)
        assertThat(calls.map { it.first }).containsExactly(WHO_AM_I, LOGIN)
    }

    @Test
    fun `a password the home no longer takes gives no sign-in`() {
        // act
        val login = mercury(HttpReply(403, "{}")).signIn(owner, null)
        // assert
        assertThat(login).isNull()
    }

    @Test
    fun `a home in trouble is no answer`() {
        assertThatThrownBy { mercury(HttpReply(429, "{}")).signIn(owner, null) }.isInstanceOf(IOException::class.java)
        assertThatThrownBy { mercury(HttpReply(502, "")).signIn(owner, old) }.isInstanceOf(IOException::class.java)
    }

    @Test
    fun `his hello is there once Mercury himself wrote in the owner's chat`() {
        // arrange
        val chats = HttpReply(200, """{"@bob:example.org": ["!b"], "@mercury:example.org": ["!m"]}""")
        val joined = """{"type": "m.room.member", "sender": "@mercury:example.org"}"""
        val hello = """{"type": "m.room.message", "sender": "@mercury:example.org"}"""
        // act
        val chat = mercury(chats).chat(old)
        val before = mercury(HttpReply(200, """{"chunk": [$joined]}""")).hasWritten(old, "!m")
        val after = mercury(HttpReply(200, """{"chunk": [$hello, $joined]}""")).hasWritten(old, "!m")
        // assert
        assertThat(chat).isEqualTo("!m")
        assertThat(listOf(before, after)).containsExactly(false, true)
    }

    /** The home can't tell what he wrote, only that he did. */
    @Test
    fun `his hello counts in an encrypted chat too`() {
        val hello = """{"type": "m.room.encrypted", "sender": "@mercury:example.org"}"""
        assertThat(mercury(HttpReply(200, """{"chunk": [$hello]}""")).hasWritten(old, "!m")).isTrue()
    }
}
