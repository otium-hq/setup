package run.otium.setup

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process

/**
 * The owner's home, found on the Wi-Fi or handed over by a laptop. enrolToken signs the phone up and is a secret; so is
 * pairingToken, OpenClaw's setup code, which only a laptop hands over. guided: the owner found the home on this phone, without a laptop.
 * How far a guided first boot got: signedUp at the home, greeted by Mercury, finished with every app in and signed in.
 */
data class OwnerConfig(
    val domain: String,
    val enrolToken: String,
    val pairingToken: String?,
    val signedUp: Boolean = false,
    val guided: Boolean = false,
    val greeted: Boolean = false,
    val finished: Boolean = false,
) {
    /** The home's sign-up service. */
    val signUp get() = "https://signup.$domain"

    companion object {
        private const val PREFS = "owner"

        fun load(context: Context): OwnerConfig? {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return OwnerConfig(
                prefs.getString("domain", null) ?: return null,
                prefs.getString("enrolToken", null) ?: return null,
                prefs.getString("pairingToken", null),
                prefs.getBoolean("signedUp", false),
                prefs.getBoolean("guided", false),
                prefs.getBoolean("greeted", false),
                prefs.getBoolean("finished", false),
            )
        }

        fun save(context: Context, config: OwnerConfig) {
            // Reason: commit, not apply: adb may kill the app right after the call returns
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("domain", config.domain)
                .putString("enrolToken", config.enrolToken)
                .putString("pairingToken", config.pairingToken)
                .putBoolean("signedUp", config.signedUp)
                .putBoolean("guided", config.guided)
                .putBoolean("greeted", config.greeted)
                .putBoolean("finished", config.finished)
                .commit()
        }

        /** Forgets a home that said no, so the next code starts clean. */
        fun clear(context: Context) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }
}

/**
 * `adb shell content call --uri content://run.otium.setup.owner --method configure --extra domain:s:… …`.
 * Reason: unlike `am start` extras, call() arguments aren't logged by ActivityManager or kept in dumpsys.
 */
class OwnerConfigProvider : ContentProvider() {
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? = when (method) {
        "configure" -> configure(extras)
        else -> throw IllegalArgumentException("unknown method $method")
    }

    private fun configure(extras: Bundle?): Bundle {
        if (Binder.getCallingUid() != Process.SHELL_UID) throw SecurityException("only adb shell may configure setup")
        val args = requireNotNull(extras) { "configure needs extras" }
        OwnerConfig.save(requireContext(), OwnerConfig(args.need("domain"), args.need("enrolToken"), args.getString("pairingToken")))
        return Bundle.EMPTY
    }

    private fun Bundle.need(key: String): String = requireNotNull(getString(key)) { "missing extra $key" }

    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
}
