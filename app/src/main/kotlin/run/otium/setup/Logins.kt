package run.otium.setup

import android.content.Context
import org.json.JSONObject

/** An app the owner signs in by hand. The home sends `<service>_url`, `<service>_user` if there is one, and `<service>_<secret>`. */
enum class LoginApp(val label: String, val packageName: String, val service: String, val secret: String) {
    ELEMENT("Element X", "io.element.android.x", "matrix", "password"),
    DAVX5("DAVx5", "at.bitfire.davdroid", "radicale", "password"),
    PAPERLESS("Paperless", "de.astubenbord.paperless_mobile", "paperless", "token"),
}

/** What the owner enters in `app`. secret is a password or token. */
data class Login(val app: LoginApp, val url: String, val user: String?, val secret: String)

/** Keeps the logins on the phone, because the home forgets them once sign-up is done. */
object Logins {
    private const val PREFS = "logins"
    private const val CODE = "code"
    private const val LOGINS = "logins"

    /** The logins in the home's reply, which `save` stores in the same shape. */
    fun read(reply: JSONObject): List<Login> = LoginApp.entries.filter { reply.has("${it.service}_url") }.map { app ->
        val user = "${app.service}_user"
        Login(
            app,
            reply.getString("${app.service}_url"),
            if (reply.has(user)) reply.getString(user) else null,
            reply.getString("${app.service}_${app.secret}"),
        )
    }

    fun load(context: Context): List<Login> = read(stored(context))

    /** Adds `logins` to what this sign-up `code` brought before. A new code starts over: the home changed every password. */
    fun save(context: Context, code: String, logins: List<Login>) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val all = if (prefs.getString(CODE, null) == code) stored(context) else JSONObject()
        logins.forEach { (app, url, user, secret) ->
            all.put("${app.service}_url", url).putOpt("${app.service}_user", user).put("${app.service}_${app.secret}", secret)
        }
        // Reason: commit, not apply: the home forgets the logins right after this
        check(prefs.edit().putString(CODE, code).putString(LOGINS, all.toString()).commit()) { "couldn't save the logins" }
    }

    private fun stored(context: Context) = JSONObject(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(LOGINS, null) ?: "{}")
}
