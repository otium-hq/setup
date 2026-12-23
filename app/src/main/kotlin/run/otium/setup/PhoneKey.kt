package run.otium.setup

import android.content.Context
import java.security.SecureRandom

/**
 * This phone's lasting secret: what the home knows it by, now and for services added later.
 * One per sign-up code: a phone the home signed out gets in again only with a new code and a new key.
 */
object PhoneKey {
    private const val PREFS = "phone"
    private const val KEY = "phoneKey"
    private const val CODE = "phoneKeyCode"
    private const val BYTES = 32

    /** The key for `code`, made on first use. */
    fun get(context: Context, code: String): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(KEY, null)?.takeIf { prefs.getString(CODE, null) == code }?.let { return it }
        val key = ByteArray(BYTES).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
        // Reason: commit, not apply: the home may know the key before an apply reaches the disk, and a lost key locks this phone out
        check(prefs.edit().putString(KEY, key).putString(CODE, code).commit()) { "couldn't save the phone key" }
        return key
    }
}
