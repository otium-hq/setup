package run.otium.setup

import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.edit
import org.json.JSONObject

/** An app the owner signs in by hand. The home sends `<service>_url`, `<service>_user` if there is one, and `<service>_<secret>`. */
enum class LoginApp(val label: String, val packageName: String, val service: String, val secret: String) {
    ELEMENT("Element X", "io.element.android.x", "matrix", "password"),
    DAVX5("DAVx5", "at.bitfire.davdroid", "radicale", "password"),
    PAPERLESS("Paperless", "de.astubenbord.paperless_mobile", "paperless", "token"),
    BITWARDEN("Bitwarden", "com.x8bit.bitwarden", "vaultwarden", "password"),
}

/** What setup calls an app: the name under its icon, or our own shorter one. Null if it isn't installed. */
fun appName(context: Context, packageName: String): String? = LoginApp.entries.firstOrNull { it.packageName == packageName }?.label ?: try {
    context.packageManager.run { getApplicationLabel(getApplicationInfo(packageName, 0)).toString() }
} catch (_: PackageManager.NameNotFoundException) {
    null
}

/** What the owner enters in `app`. secret is a password or token. */
data class Login(val app: LoginApp, val url: String, val user: String?, val secret: String)

/** The one login that opens everything in the home: every password it gives a new phone is the same one. Null on a phone that joined while each app still had its own. */
fun homeLogin(logins: List<Login>): Login? = logins.filter { it.app.secret == "password" }.takeIf { own -> own.distinctBy { it.secret }.size == 1 }?.first()

/** Keeps the logins on the phone, because the home forgets them once sign-up is done. */
object Logins {
    private const val PREFS = "logins"
    private const val CODE = "code"
    private const val LOGINS = "logins"
    private const val SIGNED_IN = "signed_in"
    private const val STARTED = "started"
    private const val ANNOUNCED = "announced"
    private const val TOUCH = "touch"

    /** The logins in the home's reply, which `save` stores in the same shape. An app without its secret has none yet. */
    fun read(reply: JSONObject): List<Login> = LoginApp.entries.filter { reply.has("${it.service}_url") && reply.has("${it.service}_${it.secret}") }.map { app ->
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
        val prefs = prefs(context)
        val sameCode = prefs.getString(CODE, null) == code
        val all = if (sameCode) stored(context) else JSONObject()
        logins.forEach { (app, url, user, secret) ->
            all.put("${app.service}_url", url).putOpt("${app.service}_user", user).put("${app.service}_${app.secret}", secret)
        }
        // Reason: commit, not apply: the home forgets the logins right after this
        val edit = prefs.edit()
        if (!sameCode) edit.remove(SIGNED_IN).remove(STARTED).remove(ANNOUNCED).remove(TOUCH)
        check(edit.putString(CODE, code).putString(LOGINS, all.toString()).commit()) { "couldn't save the logins" }
    }

    /** The apps this sign-up's logins got in to. */
    fun signedIn(context: Context): Set<LoginApp> {
        val names = prefs(context).getStringSet(SIGNED_IN, null).orEmpty()
        return LoginApp.entries.filter { it.name in names }.toSet()
    }

    /** The apps on this phone that nobody has signed in yet. */
    fun left(context: Context): List<Login> = load(context).filter { it.app !in signedIn(context) && Phone.installed(context, it.app.packageName) }

    fun addSignedIn(context: Context, apps: Set<LoginApp>) {
        prefs(context).edit().putStringSet(SIGNED_IN, (signedIn(context) + apps).map { it.name }.toSet()).apply()
    }

    /** Whether setup began to sign `app` in with this sign-up's login: an account it has is then the right one. */
    fun started(context: Context, app: LoginApp): Boolean = app.name in prefs(context).getStringSet(STARTED, null).orEmpty()

    fun addStarted(context: Context, app: LoginApp) {
        val started = prefs(context).getStringSet(STARTED, null).orEmpty() + app.name
        // Reason: commit, not apply: it's for after a restart
        prefs(context).edit().putStringSet(STARTED, started).commit()
    }

    /** The apps a notification has told the owner about. */
    fun announced(context: Context): Set<LoginApp> {
        val names = prefs(context).getStringSet(ANNOUNCED, null).orEmpty()
        return LoginApp.entries.filter { it.name in names }.toSet()
    }

    fun addAnnounced(context: Context, apps: List<LoginApp>) {
        prefs(context).edit().putStringSet(ANNOUNCED, (announced(context) + apps).map { it.name }.toSet()).commit()
    }

    /** Whether setup got the owner's finger to open Bitwarden. */
    fun touch(context: Context): Boolean = prefs(context).getBoolean(TOUCH, false)

    fun setTouch(context: Context) = prefs(context).edit { putBoolean(TOUCH, true) }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun stored(context: Context) = JSONObject(prefs(context).getString(LOGINS, null) ?: "{}")
}
