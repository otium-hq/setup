package run.otium.setup

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URLEncoder

private const val API = "_matrix/client/v3"
private const val LATEST = 20

/** What Mercury's app calls its device. */
private const val APP = "Mercury"

/** What a message is to the home: in an encrypted chat it only sees that there is one. */
private val MESSAGES = setOf("m.room.message", "m.room.encrypted")

/** Setup's own way into the owner's chat, to look for Mercury there. `user` is the full id, `@ada:example.org`; `token` is a secret. */
data class MercuryLogin(val url: String, val user: String, val token: String)

/**
 * What setup needs to know about Mercury from the owner's Matrix account. `device` is setup's own there, and stays the same for this phone.
 * `ask(url, json, token)` POSTs `json`, or GETs without it. It throws IOException when the home can't be reached, and so does this. Blocking.
 */
class Mercury(private val device: String, private val ask: (String, String?, String?) -> HttpReply) {
    /** `current` while the home still takes it, otherwise a new one. Null if the home refuses the owner's password. */
    fun signIn(owner: Login, current: MercuryLogin?): MercuryLogin? {
        if (current != null && current.url == owner.url && stillGood(current)) return current
        val body = JSONObject()
            .put("type", "m.login.password")
            .put("identifier", JSONObject().put("type", "m.id.user").put("user", owner.user))
            .put("password", owner.secret)
            // Reason: the same device again replaces its old token instead of adding one more to the owner's list
            .put("device_id", device)
            .put("initial_device_display_name", "OTIUM Setup")
        val reply = ask("${owner.url}/$API/login", body.toString(), null)
        return when (reply.status) {
            HttpURLConnection.HTTP_OK -> JSONObject(reply.body).let { MercuryLogin(owner.url, it.getString("user_id"), it.getString("access_token")) }
            HttpURLConnection.HTTP_FORBIDDEN -> null
            else -> throw IOException("sign-in: the home answered ${reply.status}")
        }
    }

    /** The owner's chat with Mercury, which the home made. Null if there is none yet. */
    fun chat(login: MercuryLogin): String? {
        val reply = ask("${login.url}/$API/user/${encode(login.user)}/account_data/m.direct", null, login.token)
        if (reply.status == HttpURLConnection.HTTP_NOT_FOUND) return null
        val chats = JSONObject(read(reply))
        return chats.keys().asSequence().firstOrNull(::isMercury)?.let { chats.getJSONArray(it).optString(0) }?.ifEmpty { null }
    }

    /** Whether Mercury has said something in `chat`. */
    fun hasWritten(login: MercuryLogin, chat: String): Boolean {
        val events = JSONObject(read(ask("${login.url}/$API/rooms/${encode(chat)}/messages?dir=b&limit=$LATEST", null, login.token))).getJSONArray("chunk")
        return (0 until events.length()).map(events::getJSONObject).any { it.getString("type") in MESSAGES && isMercury(it.getString("sender")) }
    }

    /** The devices on which Mercury's app is signed in as the owner, and whether each can open their chats: the owner's identity signed it, or the home has no chat keys. */
    fun apps(login: MercuryLogin): Map<String, Boolean> {
        // Reason: a device that can't open the chats yet has no keys at the home, and only this list has it
        val devices = JSONObject(read(ask("${login.url}/$API/devices", null, login.token))).getJSONArray("devices")
        val ours = (0 until devices.length()).map(devices::getJSONObject).filter { it.optString("display_name") == APP }.map { it.getString("device_id") }
        val body = JSONObject().put("device_keys", JSONObject().put(login.user, JSONArray()))
        val keys = JSONObject(read(ask("${login.url}/$API/keys/query", body.toString(), login.token)))
        val identity = keys.optJSONObject("self_signing_keys")?.optJSONObject(login.user)?.getJSONObject("keys")?.keys()?.next() ?: return ours.associateWith { true }
        val signed = keys.getJSONObject("device_keys").optJSONObject(login.user)
        return ours.associateWith { signed?.optJSONObject(it)?.getJSONObject("signatures")?.getJSONObject(login.user)?.has(identity) == true }
    }

    private fun isMercury(user: String) = user.startsWith("@mercury:")

    private fun read(reply: HttpReply): String = if (reply.status == HttpURLConnection.HTTP_OK) reply.body else throw IOException("the home answered ${reply.status}")

    private fun encode(text: String): String = URLEncoder.encode(text, "UTF-8")

    private fun stillGood(login: MercuryLogin): Boolean {
        val reply = ask("${login.url}/$API/account/whoami", null, login.token)
        return when (reply.status) {
            HttpURLConnection.HTTP_OK -> true
            HttpURLConnection.HTTP_UNAUTHORIZED -> false
            else -> throw IOException("whoami: the home answered ${reply.status}")
        }
    }
}
