package run.otium.setup

import android.util.Log
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection

private const val TAG = "SignUp"
private const val RETRY_MS = 10_000L
private val KNOWN_SERVICES = setOf("ntfy") + LoginApp.entries.map { it.service }
private const val TOO_MANY_REQUESTS = 429

data class HttpReply(val status: Int, val body: String)

/** The phone's login on the home's ntfy server. password is a secret. */
data class NtfySignIn(val url: String, val user: String, val password: String)

/** The sign-ins the home has waiting for this phone: ntfy, which setup signs in (null if none waits), and the logins the owner enters. */
data class SignIns(val ntfy: NtfySignIn? = null, val logins: List<Login> = emptyList())

sealed interface SignUpResult {
    data object SignedUp : SignUpResult

    /** A sign-in didn't reach its app; the home keeps it for the next run. */
    data object Unfinished : SignUpResult

    /** The home said no; `sentence` is the home's own, for the owner. Null if it couldn't read the request. */
    data class Refused(val status: Int, val sentence: String?) : SignUpResult
}

/** The home said no to `code`, for `reason`. */
data class Refusal(val code: String, val reason: Note)

/**
 * Joins the home: POST enrol for the sign-ins, hand them to the apps, POST done to close them. Safe to run again.
 * `post(path, json)` throws IOException when the home can't be reached. Blocking, and waits as long as the home needs; `busy` gets its sentence meanwhile.
 */
class SignUp(
    private val token: String,
    private val phoneKey: String,
    private val post: (String, String) -> HttpReply,
    private val wait: (Long) -> Unit,
    private val busy: (String) -> Unit,
) {
    /** `apply` puts the sign-ins into the apps and returns whether every one got there. */
    fun run(apply: (SignIns) -> Boolean): SignUpResult {
        val reply = ask("enrol", JSONObject().put("token", token).put("phone_key", phoneKey))
        if (reply.status != HttpURLConnection.HTTP_OK) return SignUpResult.Refused(reply.status, sentence(reply))
        val body = JSONObject(reply.body)
        val signIns = signIns(body)
        if (!apply(signIns)) return SignUpResult.Unfinished
        // Reason: done closes everything in the reply, so a service this version doesn't know would be lost for a newer one. Nothing the owner could do about it
        if (!body.keys().asSequence().all { it.substringBefore("_") in KNOWN_SERVICES }) return SignUpResult.SignedUp
        if (signIns == SignIns()) return SignUpResult.SignedUp
        // Reason: the home forgets what it handed over once we say done, so only after the apps have it
        val done = ask("done", JSONObject().put("phone_key", phoneKey))
        return if (done.status == HttpURLConnection.HTTP_NO_CONTENT) SignUpResult.SignedUp else SignUpResult.Unfinished
    }

    /** Asks until the home gives a real answer: on first boot it may still be getting its certificate. */
    private fun ask(path: String, body: JSONObject): HttpReply {
        while (true) {
            val reply = try {
                post(path, body.toString())
            } catch (unreachable: IOException) {
                Log.i(TAG, "$path: can't reach the home yet: ${unreachable.message}")
                null
            }
            if (reply != null && reply.status < HttpURLConnection.HTTP_INTERNAL_ERROR && reply.status != TOO_MANY_REQUESTS) return reply
            if (reply?.status == HttpURLConnection.HTTP_UNAVAILABLE) reason(reply)?.let(busy)
            wait(RETRY_MS)
        }
    }

    /** Null if it's the home's front door that's busy: that has no sentence. */
    private fun reason(reply: HttpReply): String? = try {
        JSONObject(reply.body).getString("detail")
    } catch (_: JSONException) {
        null
    }

    private fun signIns(reply: JSONObject): SignIns {
        val ntfy = if (reply.has("ntfy_url")) {
            NtfySignIn(reply.getString("ntfy_url"), reply.getString("ntfy_user"), reply.getString("ntfy_password"))
        } else {
            null
        }
        return SignIns(ntfy, Logins.read(reply))
    }

    /** 403 and 409 carry a sentence for the owner; anything else is a bug between us and the home. */
    private fun sentence(reply: HttpReply): String? = when (reply.status) {
        HttpURLConnection.HTTP_FORBIDDEN, HttpURLConnection.HTTP_CONFLICT -> JSONObject(reply.body).getString("detail")
        else -> null
    }
}
