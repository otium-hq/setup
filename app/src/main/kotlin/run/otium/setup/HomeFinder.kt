package run.otium.setup

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection

private const val LOOK_AGAIN_MS = 2_000L

/** What the home shows a new phone after a press of its power button. `code` is a secret; it's the token for [SignUp]. */
data class Invite(val code: String, val domain: String, val signsOutPhone: Boolean)

/** Looks for the home on the Wi-Fi. `get` reads its code page and throws IOException when nobody answers. Blocking. */
class HomeFinder(private val get: () -> HttpReply, private val wait: (Long) -> Unit) {
    /** Gives `show` the home's invite, or null while there is none, over and over until `keepLooking` says no. */
    fun watch(keepLooking: () -> Boolean, show: (Invite?) -> Unit) {
        while (keepLooking()) {
            val reply = try {
                get()
            } catch (_: IOException) {
                // Reason: the page is up for only 10 minutes after a press, so silence is normal
                null
            }
            val invite = reply?.takeIf { it.status == HttpURLConnection.HTTP_OK }?.let { invite(JSONObject(it.body)) }
            if (!keepLooking()) return
            show(invite)
            wait(LOOK_AGAIN_MS)
        }
    }

    private fun invite(body: JSONObject) = Invite(body.getString("code"), body.getString("domain"), body.getBoolean("signs_out_phone"))
}
