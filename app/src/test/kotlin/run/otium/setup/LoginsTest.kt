package run.otium.setup

import org.assertj.core.api.Assertions.assertThat
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LoginsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val chat = Login(LoginApp.ELEMENT, "https://matrix.example.org", "ada", "chat-secret")
    private val documents = Login(LoginApp.PAPERLESS, "https://paperless.example.org", null, "t0k")

    @Test
    fun `a later run of the same sign-up adds to the logins`() {
        // act
        Logins.save(context, "code-1", listOf(chat))
        Logins.save(context, "code-1", listOf(documents))
        Logins.save(context, "code-1", emptyList())
        // assert
        assertThat(Logins.load(context)).containsExactly(chat, documents)
    }

    @Test
    fun `a new code drops the old logins, which no longer work`() {
        // arrange
        Logins.save(context, "code-1", listOf(chat))
        // act
        Logins.save(context, "code-2", listOf(documents))
        // assert
        assertThat(Logins.load(context)).containsExactly(documents)
    }

    /** wger's address comes with a key for our own devices long before its app can sign in with a password. */
    @Test
    fun `an app the home sends no secret for isn't in the way of the others`() {
        // arrange
        val reply = JSONObject("""{"matrix_url": "https://matrix.example.org", "paperless_url": "https://paperless.example.org", "paperless_token": "t0k"}""")
        // act
        val logins = Logins.read(reply)
        // assert
        assertThat(logins).containsExactly(documents)
    }

    @Test
    fun `one app with a password is enough to show the home's login`() {
        // act
        val login = homeLogin(listOf(chat, documents))
        // assert
        assertThat(login).isEqualTo(chat)
    }

    @Test
    fun `the home's one login doesn't show while its apps have different passwords`() {
        // arrange
        val calendar = Login(LoginApp.DAVX5, "https://radicale.example.org", "ada", "other-secret")
        // act
        val own = homeLogin(listOf(chat, calendar, documents))
        val shared = homeLogin(listOf(chat, calendar.copy(secret = "chat-secret"), documents))
        // assert
        assertThat(own).isNull()
        assertThat(shared).isEqualTo(chat)
    }

    @Test
    fun `an app stays signed in until a new code changes the passwords`() {
        // arrange
        Logins.save(context, "code-1", listOf(chat, documents))
        Logins.addSignedIn(context, setOf(LoginApp.ELEMENT))
        Logins.addSignedIn(context, setOf(LoginApp.PAPERLESS))
        Logins.save(context, "code-1", emptyList())
        assertThat(Logins.signedIn(context)).containsExactlyInAnyOrder(LoginApp.ELEMENT, LoginApp.PAPERLESS)
        // act
        Logins.save(context, "code-2", listOf(chat))
        // assert
        assertThat(Logins.signedIn(context)).isEmpty()
    }

    /** After a restart setup goes on with an app's own account, but only if this code's login made it. */
    @Test
    fun `a new code forgets which apps the old login was started in`() {
        // arrange
        Logins.save(context, "code-1", listOf(chat))
        Logins.addStarted(context, LoginApp.DAVX5)
        Logins.save(context, "code-1", listOf(documents))
        assertThat(Logins.started(context, LoginApp.DAVX5)).isTrue()
        // act
        Logins.save(context, "code-2", listOf(chat))
        // assert
        assertThat(Logins.started(context, LoginApp.DAVX5)).isFalse()
    }
}
