package run.otium.setup

import org.assertj.core.api.Assertions.assertThat
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class SignUpTest {
    private val ntfy = """{"ntfy_url": "https://ntfy.example.org", "ntfy_user": "phone", "ntfy_password": "secret"}"""
    private val ntfySignIn = NtfySignIn("https://ntfy.example.org", "phone", "secret")
    private val calls = mutableListOf<Pair<String, String>>()
    private val waits = mutableListOf<Long>()
    private val sentences = mutableListOf<String>()

    /** A home that gives each answer once, in order. */
    private fun signUp(vararg answers: () -> HttpReply): SignUp {
        val left = answers.toMutableList()
        return SignUp(
            token = "t0k3n",
            phoneKey = "k3y",
            post = { path, body ->
                calls += path to body
                left.removeAt(0)()
            },
            wait = { waits += it },
            busy = { sentences += it },
        )
    }

    private fun fields(json: String): Map<String, String> = JSONObject(json).let { body -> body.keys().asSequence().associateWith(body::getString) }

    private fun reply(status: Int, body: String = ""): () -> HttpReply = { HttpReply(status, body) }

    @Test
    fun `sign-ins reach the apps, then sign-up is closed`() {
        // arrange
        val applied = mutableListOf<SignIns>()
        // act
        val result = signUp(reply(200, ntfy), reply(204)).run { signIns -> applied.add(signIns) }
        // assert
        assertThat(result).isEqualTo(SignUpResult.SignedUp)
        assertThat(applied).containsExactly(SignIns(ntfySignIn))
        assertThat(calls.map { it.first }).containsExactly("enrol", "done")
        assertThat(fields(calls[0].second)).isEqualTo(mapOf("token" to "t0k3n", "phone_key" to "k3y"))
        assertThat(fields(calls[1].second)).isEqualTo(mapOf("phone_key" to "k3y"))
    }

    @Test
    fun `logins the owner enters by hand are handed over too`() {
        // arrange
        val body = JSONObject()
            .put("matrix_url", "https://matrix.example.org").put("matrix_user", "ada").put("matrix_password", "chat-secret")
            .put("paperless_url", "https://paperless.example.org").put("paperless_token", "t0k")
            .put("vaultwarden_url", "https://vault.example.org").put("vaultwarden_user", "ada@example.org").put("vaultwarden_password", "chat-secret")
            .put("immich_url", "https://immich.example.org").put("immich_user", "ada@example.org").put("immich_password", "chat-secret")
        val applied = mutableListOf<SignIns>()
        // act
        val result = signUp(reply(200, body.toString()), reply(204)).run { signIns -> applied.add(signIns) }
        // assert
        assertThat(result).isEqualTo(SignUpResult.SignedUp)
        assertThat(applied.single().logins).containsExactly(
            Login(LoginApp.ELEMENT, "https://matrix.example.org", "ada", "chat-secret"),
            Login(LoginApp.PAPERLESS, "https://paperless.example.org", null, "t0k"),
            Login(LoginApp.BITWARDEN, "https://vault.example.org", "ada@example.org", "chat-secret"),
            Login(LoginApp.IMMICH, "https://immich.example.org", "ada@example.org", "chat-secret"),
        )
    }

    @Test
    fun `an unreachable or busy home is asked again with the same key`() {
        // act
        val result = signUp({ throw IOException("no certificate yet") }, reply(502), reply(429), reply(200, ntfy), reply(503), reply(204)).run { true }
        // assert
        assertThat(result).isEqualTo(SignUpResult.SignedUp)
        assertThat(calls.take(4).toSet()).hasSize(1)
        assertThat(waits).hasSize(4)
    }

    @Test
    fun `sign-up stays open while an app is missing its sign-in`() {
        // act
        val result = signUp(reply(200, ntfy)).run { false }
        // assert
        assertThat(result).isEqualTo(SignUpResult.Unfinished)
        assertThat(calls.map { it.first }).containsExactly("enrol")
    }

    @Test
    fun `a sign-in this version doesn't know stays open for a newer one, and the owner is done`() {
        // arrange
        val withChat = JSONObject(ntfy).put("chat_url", "https://chat.example.org").toString()
        // act
        val result = signUp(reply(200, withChat)).run { true }
        // assert
        assertThat(result).isEqualTo(SignUpResult.SignedUp)
        assertThat(calls.map { it.first }).containsExactly("enrol")
    }

    @Test
    fun `a refused code stops with the home's sentence`() {
        // act
        val result = signUp(reply(403, """{"detail": "That code isn't right."}""")).run { error("nothing to apply") }
        // assert
        assertThat(result).isEqualTo(SignUpResult.Refused(403, "That code isn't right."))
        assertThat(waits).isEmpty()
    }

    @Test
    fun `a busy home says what it's busy with`() {
        // act
        signUp(reply(503, """{"detail": "Still setting up documents."}"""), reply(503, "<html>"), reply(200, "{}")).run { true }
        // assert
        assertThat(sentences).containsExactly("Still setting up documents.")
    }

    @Test
    fun `a malformed request stops without showing the server's list`() {
        // act
        val result = signUp(reply(422, """{"detail": [{"loc": ["body", "token"]}]}""")).run { error("nothing to apply") }
        // assert
        assertThat(result).isEqualTo(SignUpResult.Refused(422, null))
    }

    @Test
    fun `nothing waiting closes nothing`() {
        // act
        val result = signUp(reply(200, "{}")).run { signIns -> signIns == SignIns() }
        // assert
        assertThat(result).isEqualTo(SignUpResult.SignedUp)
        assertThat(calls.map { it.first }).containsExactly("enrol")
    }
}
